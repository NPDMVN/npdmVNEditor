package com.dmedit.feature.backups

import com.dmedit.core.model.BackupArchiveInfo
import com.dmedit.core.shell.SoulKnightQuickPatchEngine
import com.dmedit.core.shell.bi
import kotlinx.serialization.json.*
import java.io.File
import java.security.MessageDigest

internal fun File.archiveFingerprint(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().buffered().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

internal data class ArchiveCheck(val fingerprint: String, val status: BackupVerificationStatus) {
    fun stillMatches(file: File) = file.isFile && runCatching { file.archiveFingerprint() == fingerprint }.getOrDefault(false)
}

// The native writer or createNewFile must claim the destination exclusively.
// If another writer wins the same name, retry with a suffix, never truncate it.
internal fun createUniqueBackup(dir: File, base: String, create: (File) -> Unit): File {
    var sequence = 0
    while (true) {
        val suffix = if (sequence == 0) "" else " ($sequence)"
        val file = File(dir, "$base$suffix.skdb")
        if (!file.exists()) {
            try {
                create(file)
                return file
            } catch (error: Exception) {
                if (!file.exists()) throw error
            }
        }
        sequence++
    }
}

internal fun copyNewBackup(source: File, dir: File, base: String): File =
    createUniqueBackup(dir, base) { dest ->
        check(dest.createNewFile())
        try {
            source.inputStream().use { input -> dest.outputStream().use { output -> input.copyTo(output) } }
            check(dest.archiveFingerprint() == source.archiveFingerprint())
        } catch (e: Exception) {
            dest.delete()
            throw e
        }
    }

private val guestShard = Regex("""^([a-z0-9_]+?)(?:_LOCAL)?(\.data(?:\.(?:new|rij))?)$""", RegexOption.IGNORE_CASE)
private val sharedShard = Regex("""^([a-z0-9_]+)_SHARED_(\.data(?:\.(?:new|rij))?)$""", RegexOption.IGNORE_CASE)
private val allowedBases = setOf("item_data", "weapon_evolution_data", "season_data", "escape_season_data",
    "statistic", "monsrise_data", "setting", "bp_data", "task", "pvp_data", "misc_data", "mall_reload_data",
    "escape_run_save", "game")

internal fun BackupArchiveInfo.hasSharedEntries() = entryNames.any {
    sharedShard.matches(it.substringAfterLast('/'))
}

internal fun BackupArchiveInfo.privacyLabel(): String = when {
    hasSharedEntries() -> bi("Bản chia sẻ", "Share copy")
    manifest?.sanitized == true && manifest?.entries?.any { it.isSharedPrefs } == true ->
        bi("Bản cá nhân · Đã lọc XML", "Personal · XML filtered")
    else -> bi("Bản cá nhân", "Personal")
}

internal fun sourceUids(names: List<String>) = names.mapNotNull {
    SoulKnightQuickPatchEngine.matchUidShardFile(it.substringAfterLast('/'))?.second
}.distinctBy { it.lowercase() }

internal fun anonymizeSharedShardName(fileName: String): String {
    val match = SoulKnightQuickPatchEngine.matchUidShardFile(fileName) ?: return fileName
    return "${match.first}_SHARED_${match.third}"
}

/** Only admit known JSON saves from one namespace. Unscoped files are ambiguous in a mixed archive. */
internal fun sharePlan(names: List<String>, selectedUid: String?): Map<String, String> {
    val uids = sourceUids(names)
    require(if (uids.isEmpty()) selectedUid == null else selectedUid in uids) {
        bi("Chọn một UID trước khi xuất.", "Select one UID before exporting.")
    }
    val result = linkedMapOf<String, String>()
    for (name in names) {
        val shard = SoulKnightQuickPatchEngine.matchUidShardFile(name)
        val shared = sharedShard.matchEntire(name)
        val guest = guestShard.matchEntire(name)
        val dest = when {
            shard != null && shard.first.lowercase() in allowedBases &&
                shard.second.equals(selectedUid, true) -> anonymizeSharedShardName(name)
            name == "game.data" && uids.size <= 1 -> name
            uids.isNotEmpty() -> continue
            shared != null && shared.groupValues[1].lowercase() in allowedBases -> name
            guest != null && guest.groupValues[1].lowercase() in allowedBases ->
                "${guest.groupValues[1]}_SHARED_${guest.groupValues[2]}"
            else -> continue
        }
        check(result.values.none { it.equals(dest, true) }) {
            bi("Có hai tệp cùng tên sau lọc. Chọn một định dạng.", "Duplicate filtered name. Choose one format.")
        }
        result[name] = dest
    }
    return result
}

private val privateKeys = setOf("ChillyUid", "LocalSaveMigratedPid", "LocalSaveMigrationTransactionId",
    "cloudSaveId", "account", "accountLoginRecords", "last_account_id", "last_chilly_uid",
    "uid", "userId", "playerId", "accountId", "accessToken", "refreshToken", "sessionToken", "email")

internal fun filteredJson(raw: String, strip: List<String>, uids: List<String>): String {
    val blocked = (privateKeys + strip).map { it.lowercase() }.toHashSet()
    val knownIds = uids.toMutableSet()
    fun clean(value: JsonElement): JsonElement = when (value) {
        is JsonObject -> buildJsonObject {
            for ((key, child) in value) {
                val k = key.lowercase()
                if (k in blocked || k.startsWith("account2") || k.startsWith("sdkusercache") || k.startsWith("sdkstatecache")) {
                    if (k in setOf("chillyuid", "userid", "playerid", "uid", "localsavemigratedpid"))
                        (child as? JsonPrimitive)?.contentOrNull?.takeIf { it.length >= 6 }?.let { knownIds += it }
                } else put(key, clean(child))
            }
        }
        is JsonArray -> JsonArray(value.map { clean(it) })
        else -> value
    }
    val root = Json.parseToJsonElement(raw)
    require(root is JsonObject || root is JsonArray)
    val output = clean(root).toString()
    check(knownIds.none { id ->
        val numeric = id.substringAfterLast('_')
        output.contains(id, true) || (numeric.length >= 6 && output.contains(numeric))
    }) { bi("Vẫn còn UID trong dữ liệu. Đã dừng xuất.", "An account ID remains. Export stopped.") }
    return output
}
