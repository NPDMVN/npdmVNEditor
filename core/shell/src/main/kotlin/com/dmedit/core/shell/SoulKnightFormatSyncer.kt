package com.dmedit.core.shell

import com.dmedit.core.model.GameProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.ByteArrayInputStream
import java.io.File
import java.io.StringReader
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import javax.xml.parsers.DocumentBuilderFactory

data class NewFormatDiagnostic(
    val newFormatFiles: List<String> = emptyList(),
    val activeRijFlags: List<String> = emptyList(),
    val siblingGameDataFiles: List<String> = emptyList(),
    val isEditingLegacyWithModernPresent: Boolean = false,
    val movedBackupDir: String? = null,
    val movedBackupCount: Int = 0
) {
    val hasRijConflict: Boolean get() = isEditingLegacyWithModernPresent && (newFormatFiles.isNotEmpty() || activeRijFlags.isNotEmpty())
    val hasMovedBackupToRestore: Boolean get() = movedBackupDir != null && movedBackupCount > 0 && newFormatFiles.isEmpty()
    val hasBannerToShow: Boolean
        get() = hasRijConflict || siblingGameDataFiles.isNotEmpty() || hasMovedBackupToRestore
}

data class ClassicFormatRepairResult(
    val movedFilesCount: Int,
    val backupFolder: String,
    val clearedFlagsCount: Int
)

data class PlayerPrefsSyncResult(
    val updatedKeysCount: Int,
    val syncedAccounts: List<String>,
    val prefsPath: String,
    val rollbackPath: String? = null
)

data class RestoreNewFormatResult(
    val restoredFilesCount: Int,
    val enabledFlagsCount: Int
)

data class PrefsAccountSummary(
    val prefsPath: String?,
    val activeUidHint: String?,
    val observedUids: List<String>,
    val isModernRijEnabled: Boolean,
    val modernRijEnabledUids: Set<String> = emptySet(),
    val modernRijDisabledUids: Set<String> = emptySet()
) {
    fun isModernEnabledForUid(uid: String): Boolean {
        if (uid.isNotBlank()) {
            if (modernRijEnabledUids.any { it.equals(uid, ignoreCase = true) }) return true
            if (modernRijDisabledUids.any { it.equals(uid, ignoreCase = true) }) return false
        }
        return isModernRijEnabled
    }
}

/**
 * Soul Knight 6.x–8.x save synchronizer:
 * 1. Surgically mirrors `game.data` edits (heroUnlock, skinLock, heroLevel, heroSkillUnlock,
 *    petUnlock, gems, lastGems) into `com.ChillyRoom.DungeonShooter.v2.playerprefs.xml`
 *    while preserving untouched XML bytes verbatim.
 * 2. Detects legacy `.data` vs modern `.data.new` conflicts and supports safe 1-tap switching
 *    or restoring previously backed-up `.data.new` files.
 */
@Singleton
class SoulKnightFormatSyncer @Inject constructor(
    private val rootProber: AdaptiveRootProber,
    private val rootBackend: AndroidRootBackend,
    private val storagePaths: AppStoragePaths
) {
    private val json = Json { ignoreUnknownKeys = true }
    // Captures exact raw prefix including trailing '_' if present (e.g. "", "77614388_", "pid_main_284477231_", "LOCAL_", "LOCAL")
    private val roleKeyRegex = Regex("^((?:pid_[A-Za-z0-9]+_[0-9]+_|[A-Za-z0-9-]+_|LOCAL)?)c(\\d+)_unlock$", RegexOption.IGNORE_CASE)
    private val skinKeyRegex = Regex("^((?:pid_[A-Za-z0-9]+_[0-9]+_|[A-Za-z0-9-]+_|LOCAL)?)c(\\d+)_skin(\\d+)$", RegexOption.IGNORE_CASE)

    suspend fun inspectNewFormatConflict(
        profile: GameProfile,
        packageName: String,
        currentFilePath: String? = null
    ): NewFormatDiagnostic = withContext(Dispatchers.IO) {
        val resolvedPkg = extractPackageFromPath(currentFilePath) ?: packageName
        if (resolvedPkg.isBlank()) return@withContext NewFormatDiagnostic()
        val rootInfo = rootProber.probe()
        if (!rootInfo.hasRoot) return@withContext NewFormatDiagnostic()

        val filesDir = if (!currentFilePath.isNullOrBlank() && currentFilePath.contains("/files/")) {
            File(currentFilePath).parent ?: rootBackend.resolveGameFilesDir(rootInfo.activeUserId, resolvedPkg, profile)
        } else {
            rootBackend.resolveGameFilesDir(rootInfo.activeUserId, resolvedPkg, profile)
        }
        val entries = rootBackend.listDirectory(filesDir, profile).getOrDefault(emptyList())
        val newFiles = entries.filter { e ->
            !e.stat.isDirectory &&
                (e.name.endsWith(".data.new", ignoreCase = true) || e.name.endsWith(".data.rij", ignoreCase = true))
        }.map { it.fullPath }

        val currentName = currentFilePath?.let { File(it).name }.orEmpty()
        val isEditingLegacyShard = currentName.endsWith(".data", ignoreCase = true) &&
            !currentName.equals("game.data", ignoreCase = true) &&
            newFiles.any { File(it).name.startsWith("$currentName.", ignoreCase = true) }

        val siblingGameFiles = if (currentName.equals("game.data", ignoreCase = true)) {
            entries.filter { e ->
                !e.stat.isDirectory &&
                    e.name.startsWith("game_", ignoreCase = true) &&
                    e.name.endsWith(".data", ignoreCase = true)
            }.map { it.name }
        } else {
            emptyList()
        }

        val activeFlags = mutableListOf<String>()
        val prefsPath = resolveActualPrefsPath(rootInfo.activeUserId, resolvedPkg, profile)
        if (prefsPath != null) {
            rootBackend.readBytes(prefsPath).onSuccess { bytes ->
                runCatching {
                    val nodes = parsePrefsNodes(bytes)
                    nodes.forEach { (name, el) ->
                        if ((name.startsWith("OpenRijTest") || name.startsWith("OpenNewtonJsonTest")) &&
                            el.getAttribute("value") == "1"
                        ) {
                            activeFlags += name
                        }
                    }
                }
            }
        }

        val latestMovedDir = findLatestMovedBackupDir(resolvedPkg)
        val movedCount = latestMovedDir?.listFiles { f ->
            f.isFile && (f.name.endsWith(".data.new", ignoreCase = true) || f.name.endsWith(".data.rij", ignoreCase = true))
        }?.size ?: 0

        NewFormatDiagnostic(
            newFormatFiles = newFiles,
            activeRijFlags = activeFlags,
            siblingGameDataFiles = siblingGameFiles,
            isEditingLegacyWithModernPresent = isEditingLegacyShard,
            movedBackupDir = latestMovedDir?.absolutePath,
            movedBackupCount = movedCount
        )
    }

    /**
     * Automatically mirrors edited `game.data` fields into `com.ChillyRoom.DungeonShooter.v2.playerprefs.xml`:
     * - `heroUnlock` -> `<prefix>c<idx>_unlock`
     * - `skinLock` -> `<prefix>c<idx>_skin<skinKey>`
     * - `heroLevel` -> `<prefix>c<idx>_level`
     * - `heroSkillUnlock` -> `<prefix>c_<HeroName>_skill_<skillKey>_unlock`
     * - `petUnlock` -> `<prefix>p<petIdx>_unlock`
     * - `gems` & `lastGems` -> `<prefix>gems` & `<prefix>last_gems`
     */
    internal suspend fun syncGameDataToPlayerPrefs(
        gameJsonText: String,
        profile: GameProfile,
        packageName: String,
        currentFilePath: String? = null,
        forcedAccountUid: String? = null,
        scope: GamePrefsScope,
        readPrefs: (suspend (String) -> ByteArray)? = null,
        writePrefs: (suspend (String, ByteArray) -> Unit)? = null
    ): Result<PlayerPrefsSyncResult> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedPkg = extractPackageFromPath(currentFilePath) ?: packageName
            val rootInfo = rootProber.probe()
            check(rootInfo.hasRoot) { bi("Cần quyền Root để đồng bộ playerprefs.xml", "Root access is required to sync playerprefs.xml") }

            val prefsPath = resolveActualPrefsPath(rootInfo.activeUserId, resolvedPkg, profile)
                ?: error(bi("Không tìm thấy tệp playerprefs.xml trong shared_prefs của '$resolvedPkg'", "playerprefs.xml not found in shared_prefs for '$resolvedPkg'"))

            val gameRoot = json.parseToJsonElement(gameJsonText) as? JsonObject
                ?: error(bi("Nội dung game.data không phải JSON object", "game.data content is not a JSON object"))

            val origPrefsBytes = readPrefs?.invoke(prefsPath) ?: rootBackend.readBytes(prefsPath).getOrThrow()
            val origXmlText = origPrefsBytes.toString(Charsets.UTF_8)
            val nodes = parsePrefsNodes(origPrefsBytes)

            val targetPrefixes = if (forcedAccountUid != null) {
                resolvePrefixesForForcedUid(nodes, forcedAccountUid)
            } else {
                resolveTargetPrefixes(nodes)
            }
            val updates = collectGameUpdates(gameRoot, targetPrefixes, nodes, scope)

            if (updates.isEmpty()) {
                return@runCatching PlayerPrefsSyncResult(
                    updatedKeysCount = 0,
                    syncedAccounts = targetPrefixes.map { it.trimEnd('_').ifEmpty { "default" } },
                    prefsPath = prefsPath
                )
            }

            val patchedXml = applySurgicalXmlPatches(origXmlText, updates)
            val patchedBytes = patchedXml.toByteArray(Charsets.UTF_8)
            // Validate well-formed XML before writing to disk!
            parsePrefsNodes(patchedBytes)

            val rbFile = if (writePrefs != null) {
                writePrefs(prefsPath, patchedBytes)
                null
            } else rootBackend.writeBytesTransactional(
                path = prefsPath,
                bytes = patchedBytes,
                packageNameToStop = resolvedPkg,
                createRollback = true
            ).getOrThrow()

            PlayerPrefsSyncResult(
                updatedKeysCount = updates.size,
                syncedAccounts = targetPrefixes.map { it.trimEnd('_').ifEmpty { "default" } },
                prefsPath = prefsPath,
                rollbackPath = rbFile?.absolutePath
            )
        }
    }

    /**
     * Safely backs up and moves `*.data.new` / `*.data.rij` out of game `/files/`
     * and sets `OpenRijTest_*` & `OpenNewtonJsonTest_*` = `0` surgically in `playerprefs.xml`.
     */
    internal suspend fun switchToClassicFormat(
        draft: SaveDraft,
        profile: GameProfile,
        packageName: String,
        currentFilePath: String? = null
    ): Result<ClassicFormatRepairResult> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedPkg = extractPackageFromPath(currentFilePath) ?: packageName
            val rootInfo = rootProber.probe()
            check(rootInfo.hasRoot) { bi("Cần quyền Root để đồng bộ định dạng Classic Save", "Root access is required to switch to Classic Save format") }

            val uid = draft.scan.selectedUid
            check(resolvedPkg == draft.scan.packageName) { staleSaveMessage() }

            val diag = inspectNewFormatConflict(profile, resolvedPkg, currentFilePath)
            val ts = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val backupDir = File(storagePaths.getBackupsDir(), "rij_moved_${ts}_$resolvedPkg").apply { check(mkdirs()) }

            var moved = 0
            for (remotePath in diag.newFormatFiles) {
                val fileName = File(remotePath).name
                if (!belongsToUid(fileName, uid)) continue
                val bytes = draft.read(remotePath)
                val backup = File(backupDir, fileName)
                backup.outputStream().use { it.write(bytes); it.fd.sync() }
                check(backup.readBytes().contentEquals(bytes))
                draft.put(remotePath, null)
                moved++
            }

            var clearedFlags = 0
            val prefsPath = resolveActualPrefsPath(rootInfo.activeUserId, resolvedPkg, profile)
            if (prefsPath != null) {
                val origBytes = draft.read(prefsPath)
                val origText = origBytes.toString(Charsets.UTF_8)
                val nodes = parsePrefsNodes(origBytes)
                val updates = linkedMapOf<String, XmlPatchOp>()
                val seenUids = mutableSetOf<String>()

                nodes.forEach { (name, el) ->
                    if (isFormatFlag(name, uid)) {
                        if (nodeValue(el) != "0") {
                            updates[name] = XmlPatchOp(el.tagName, "0", el)
                            clearedFlags++
                        }
                        val suffix = name.substringAfter('_', "")
                        if (suffix.isNotBlank()) seenUids += suffix
                    }
                }

                for (uid in seenUids) {
                    val firstActiveKey = "${uid}_first_active"
                    if (firstActiveKey !in nodes) {
                        updates[firstActiveKey] = XmlPatchOp("int", "1", null)
                    }
                }

                if (updates.isNotEmpty()) {
                    val patchedBytes = applySurgicalXmlPatches(origText, updates).toByteArray(Charsets.UTF_8)
                    parsePrefsNodes(patchedBytes)
                    draft.put(prefsPath, patchedBytes)
                }
            }

            ClassicFormatRepairResult(
                movedFilesCount = moved,
                backupFolder = backupDir.absolutePath,
                clearedFlagsCount = clearedFlags
            )
        }
    }

    /**
     * Restores previously moved `.data.new` / `.data.rij` files from the latest `rij_moved_*`
     * backup folder and re-enables `OpenRijTest*` / `OpenNewtonJsonTest*` = `1`.
     */
    internal suspend fun restoreLatestMovedNewFormat(
        draft: SaveDraft,
        profile: GameProfile,
        packageName: String,
        currentFilePath: String? = null
    ): Result<RestoreNewFormatResult> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedPkg = extractPackageFromPath(currentFilePath) ?: packageName
            val rootInfo = rootProber.probe()
            check(rootInfo.hasRoot) { bi("Cần quyền Root để khôi phục tệp .data.new", "Root access is required to restore .data.new files") }

            val uid = draft.scan.selectedUid
            check(resolvedPkg == draft.scan.packageName) { staleSaveMessage() }
            val backupDir = findLatestMovedBackupDir(resolvedPkg, uid)
                ?: error(bi("Không tìm thấy thư mục sao lưu rij_moved_* nào để khôi phục", "No rij_moved_* backup folder found to restore"))
            val backupFiles = backupDir.listFiles { f ->
                f.isFile && belongsToUid(f.name, uid) && (f.name.endsWith(".data.new", ignoreCase = true) || f.name.endsWith(".data.rij", ignoreCase = true))
            }?.sortedBy { it.name }.orEmpty()
            check(backupFiles.isNotEmpty()) { bi("Thư mục sao lưu '${backupDir.name}' không có tệp .data.new nào", "Backup folder '${backupDir.name}' contains no .data.new files") }


            val filesDir = if (!currentFilePath.isNullOrBlank() && currentFilePath.contains("/files/")) {
                File(currentFilePath).parent ?: rootBackend.resolveGameFilesDir(rootInfo.activeUserId, resolvedPkg, profile)
            } else {
                rootBackend.resolveGameFilesDir(rootInfo.activeUserId, resolvedPkg, profile)
            }

            var restored = 0
            for (localFile in backupFiles) {
                val targetPath = "$filesDir/${localFile.name}"
                draft.put(targetPath, localFile.readBytes())
                restored++
            }

            var enabledFlags = 0
            val prefsPath = resolveActualPrefsPath(rootInfo.activeUserId, resolvedPkg, profile)
            if (prefsPath != null) {
                val origBytes = draft.read(prefsPath)
                val origText = origBytes.toString(Charsets.UTF_8)
                val nodes = parsePrefsNodes(origBytes)
                val updates = linkedMapOf<String, XmlPatchOp>()

                nodes.forEach { (name, el) ->
                    if (isFormatFlag(name, uid) &&
                        nodeValue(el) != "1"
                    ) {
                        updates[name] = XmlPatchOp(el.tagName, "1", el)
                        enabledFlags++
                    }
                }

                if (updates.isNotEmpty()) {
                    val patchedBytes = applySurgicalXmlPatches(origText, updates).toByteArray(Charsets.UTF_8)
                    parsePrefsNodes(patchedBytes)
                    draft.put(prefsPath, patchedBytes)
                }
            }

            RestoreNewFormatResult(restoredFilesCount = restored, enabledFlagsCount = enabledFlags)
        }
    }

    suspend fun readPrefsSnapshot(
        profile: GameProfile,
        packageName: String
    ): Pair<String, Map<String, String>>? = withContext(Dispatchers.IO) {
        val rootInfo = rootProber.probe()
        if (!rootInfo.hasRoot || packageName.isBlank()) return@withContext null
        val prefsPath = resolveActualPrefsPath(rootInfo.activeUserId, packageName, profile) ?: return@withContext null
        val bytes = rootBackend.readBytes(prefsPath).getOrNull() ?: return@withContext null
        val nodes = runCatching { parsePrefsNodes(bytes) }.getOrNull() ?: return@withContext null
        prefsPath to nodes.mapValues { (_, el) -> nodeValue(el) }
    }

    suspend fun setPrefsIntFlags(
        profile: GameProfile,
        packageName: String,
        flags: Map<String, Int>,
        readPrefs: (suspend (String) -> ByteArray)? = null,
        writePrefs: (suspend (String, ByteArray) -> Unit)? = null
    ): Result<PlayerPrefsSyncResult> = withContext(Dispatchers.IO) {
        runCatching {
            val rootInfo = rootProber.probe()
            check(rootInfo.hasRoot) { bi("Cần quyền Root để cập nhật playerprefs.xml", "Root access is required to update playerprefs.xml") }
            val prefsPath = resolveActualPrefsPath(rootInfo.activeUserId, packageName, profile)
                ?: error(bi("Không tìm thấy tệp playerprefs.xml", "playerprefs.xml not found"))
            val origBytes = readPrefs?.invoke(prefsPath) ?: rootBackend.readBytes(prefsPath).getOrThrow()
            val origXml = origBytes.toString(Charsets.UTF_8)
            val nodes = parsePrefsNodes(origBytes)
            val updates = linkedMapOf<String, XmlPatchOp>()

            flags.forEach { (key, value) ->
                val strVal = value.toString()
                val existing = nodes[key]
                if (existing != null) {
                    if (nodeValue(existing) != strVal) {
                        updates[key] = XmlPatchOp(existing.tagName, strVal, existing)
                    }
                } else {
                    updates[key] = XmlPatchOp("int", strVal, null)
                }
            }

            if (updates.isEmpty()) {
                return@runCatching PlayerPrefsSyncResult(0, emptyList(), prefsPath)
            }

            val patchedBytes = applySurgicalXmlPatches(origXml, updates).toByteArray(Charsets.UTF_8)
            parsePrefsNodes(patchedBytes)
            val rb = if (writePrefs != null) {
                writePrefs(prefsPath, patchedBytes)
                null
            } else rootBackend.writeBytesTransactional(
                path = prefsPath,
                bytes = patchedBytes,
                packageNameToStop = packageName,
                createRollback = true
            ).getOrThrow()

            PlayerPrefsSyncResult(
                updatedKeysCount = updates.size,
                syncedAccounts = emptyList(),
                prefsPath = prefsPath,
                rollbackPath = rb?.absolutePath
            )
        }
    }

    /**
     * Clones gameplay-only `<sourceUid>_*` keys into `<targetUid>_*` inside live `playerprefs.xml`
     * (either from live XML or from an external `.skdb` backup XML), strictly excluding all
     * account/session/cloud-id/IAP-receipt keys!
     */
    suspend fun clonePrefsBetweenUids(
        profile: GameProfile,
        packageName: String,
        sourceUid: String,
        targetUid: String,
        preferModern: Boolean,
        sourcePrefsBytesOverride: ByteArray? = null,
        readPrefs: (suspend (String) -> ByteArray)? = null,
        writePrefs: (suspend (String, ByteArray) -> Unit)? = null
    ): Result<PlayerPrefsSyncResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(targetUid.isNotBlank()) { bi("Target UID không được để trống", "Target UID cannot be blank") }
            val rootInfo = rootProber.probe()
            check(rootInfo.hasRoot) { bi("Cần quyền Root để chuyển UID trong playerprefs.xml", "Root access is required to clone UID in playerprefs.xml") }

            val prefsPath = resolveActualPrefsPath(rootInfo.activeUserId, packageName, profile)
                ?: error(bi("Không tìm thấy tệp playerprefs.xml trong shared_prefs", "playerprefs.xml not found in shared_prefs"))

            val liveBytes = readPrefs?.invoke(prefsPath) ?: rootBackend.readBytes(prefsPath).getOrThrow()
            val liveXml = liveBytes.toString(Charsets.UTF_8)
            val liveNodes = parsePrefsNodes(liveBytes)

            val srcNodes = if (sourcePrefsBytesOverride != null) {
                parsePrefsNodes(sourcePrefsBytesOverride)
            } else {
                liveNodes
            }

            val srcPrefix = if (sourceUid.isBlank()) "" else "${sourceUid}_"
            val dstPrefix = "${targetUid}_"
            val updates = linkedMapOf<String, XmlPatchOp>()

            val forbiddenFragments = listOf(
                "cloudsaveid", "sdkusercache", "sdksessioncache", "sdkstatecache",
                "legacyorders", "usedaccounts", "active_shop_task_cache",
                "upload_save_count", "download_save_count", "bp_unclaimed_skin_fix",
                "last_account_id", "last_chilly_uid", "hasmoveddata", "returnplayerdistro",
                "account_enter_game_count", "receipt", "order", "token", "login", "session"
            )

            srcNodes.forEach { (key, srcEl) ->
                val suffix = when {
                    srcPrefix.isNotEmpty() && key.startsWith(srcPrefix, ignoreCase = true) ->
                        key.substring(srcPrefix.length)
                    srcPrefix.isEmpty() && isPlainGameplayKey(key) -> key
                    else -> return@forEach
                }
                val lowerSuffix = suffix.lowercase()
                if (forbiddenFragments.any { lowerSuffix.contains(it) }) return@forEach

                val dstKey = "$dstPrefix$suffix"
                val srcVal = nodeValue(srcEl)
                val existingDst = liveNodes[dstKey]
                if (existingDst != null) {
                    if (nodeValue(existingDst) != srcVal) {
                        updates[dstKey] = XmlPatchOp(existingDst.tagName, srcVal, existingDst)
                    }
                } else {
                    updates[dstKey] = XmlPatchOp(srcEl.tagName, srcVal, null)
                }
            }

            if (preferModern) {
                for (flagKey in listOf("OpenRijTest_$targetUid", "OpenNewtonJsonTest_$targetUid")) {
                    val ex = liveNodes[flagKey]
                    if (ex == null) {
                        updates[flagKey] = XmlPatchOp("int", "1", null)
                    } else if (nodeValue(ex) != "1") {
                        updates[flagKey] = XmlPatchOp(ex.tagName, "1", ex)
                    }
                }
            }

            if (updates.isEmpty()) {
                return@runCatching PlayerPrefsSyncResult(0, listOf(targetUid), prefsPath)
            }

            val patchedBytes = applySurgicalXmlPatches(liveXml, updates).toByteArray(Charsets.UTF_8)
            parsePrefsNodes(patchedBytes)
            val rb = if (writePrefs != null) {
                writePrefs(prefsPath, patchedBytes)
                null
            } else rootBackend.writeBytesTransactional(
                path = prefsPath,
                bytes = patchedBytes,
                packageNameToStop = packageName,
                createRollback = true
            ).getOrThrow()

            PlayerPrefsSyncResult(
                updatedKeysCount = updates.size,
                syncedAccounts = listOf(targetUid),
                prefsPath = prefsPath,
                rollbackPath = rb?.absolutePath
            )
        }
    }

    private fun isPlainGameplayKey(key: String): Boolean =
        key.matches(Regex("^c\\d+_(?:unlock|level|skin\\d+)$")) ||
            key.matches(Regex("^p\\d+_unlock$")) ||
            key.matches(Regex("^c_[A-Za-z0-9]+_skill_\\d+_unlock$")) ||
            key in setOf(
                "gems", "last_gems", "var_gems", "cumulative_gems", "reborn_card",
                "furniture_chest", "furniture_safe_level", "furniture_book_level",
                "furniture_plant_level", "furniture_pet_food_level",
                "has_tutorial", "first_play", "first_in_room", "game_times"
            )

    internal data class XmlPatchOp(
        val tagName: String,
        val newValue: String,
        val existingNode: Element?
    )

    internal suspend fun accountSnapshot(
        profile: GameProfile,
        packageName: String
    ): AccountSnapshot = withContext(Dispatchers.IO) {
        val rootInfo = rootProber.probe()
        check(rootInfo.hasRoot && packageName in profile.packages) { staleSaveMessage() }
        val prefsDir = "${rootBackend.resolveGameDataRoot(rootInfo.activeUserId, packageName)}/shared_prefs"
        val primary = rootBackend.resolveSharedPrefsPath(rootInfo.activeUserId, packageName, profile)
        val entries = rootBackend.listDirectory(prefsDir, profile).getOrElse {
            if (rootBackend.exists(prefsDir)) throw it else emptyList()
        }.filter { !it.stat.isDirectory && it.name.endsWith(".xml", true) }
        val prefsPath = playerPrefsPath(primary, entries)
        val bytes = prefsPath?.let { rootBackend.readBytes(it).getOrThrow() }
        val nodes = bytes?.let { parsePrefsNodes(it) } ?: linkedMapOf()
        val thinkingLoginId = entries.firstOrNull { it.name.startsWith("com.thinkingdata.analyse_", true) }?.let {
            val ta = parsePrefsNodes(rootBackend.readBytes(it.fullPath).getOrThrow())
            ta["loginID"]?.let { node -> normalizeUidValue(nodeValue(node)) }
        }
        val activeHint = detectActiveAccountHint(nodes, thinkingLoginId)
        val observed = collectObservedUids(nodes, activeHint, thinkingLoginId)
        val enabledUids = linkedSetOf<String>()
        val disabledUids = linkedSetOf<String>()
        var globalRijEnabled = false
        nodes.forEach { (k, el) ->
            if (k.startsWith("OpenRijTest") || k.startsWith("OpenNewtonJsonTest")) {
                val isOne = nodeValue(el) == "1"
                val suffix = normalizeUidValue(k.substringAfter('_', ""))
                if (suffix != null) {
                    if (isOne) enabledUids += suffix else disabledUids += suffix
                }
                if (isOne) globalRijEnabled = true
            }
        }
        AccountSnapshot(PrefsAccountSummary(
            prefsPath = prefsPath,
            activeUidHint = activeHint,
            observedUids = observed,
            isModernRijEnabled = globalRijEnabled,
            modernRijEnabledUids = enabledUids,
            modernRijDisabledUids = disabledUids - enabledUids
        ), bytes?.toString(Charsets.UTF_8))
    }

    suspend fun resolveActualPrefsPath(
        userId: Int,
        packageName: String,
        profile: GameProfile
    ): String? {
        val primary = rootBackend.resolveSharedPrefsPath(userId, packageName, profile)
        if (rootBackend.exists(primary)) return primary

        val prefsDir = "${rootBackend.resolveGameDataRoot(userId, packageName)}/shared_prefs"
        val entries = rootBackend.listDirectory(prefsDir, profile).getOrDefault(emptyList())
        return playerPrefsPath(primary, entries)
    }

    private fun resolvePrefixesForForcedUid(nodes: Map<String, Element>, uid: String): List<String> {
        if (uid.isBlank()) return listOf("")
        val exactMatch = nodes.keys.firstNotNullOfOrNull { key ->
            val m = roleKeyRegex.matchEntire(key) ?: skinKeyRegex.matchEntire(key)
            val rawPrefix = m?.groupValues?.get(1)
            if (rawPrefix != null && rawPrefix.trimEnd('_').equals(uid, ignoreCase = true)) rawPrefix else null
        }
        return listOf(exactMatch ?: "${uid}_")
    }

    private fun resolveTargetPrefixes(nodes: Map<String, Element>): List<String> {
        val observed = linkedSetOf<String>()
        nodes.keys.forEach { key ->
            val m = roleKeyRegex.matchEntire(key) ?: skinKeyRegex.matchEntire(key)
            if (m != null) {
                observed += m.groupValues[1] // exact raw prefix: "", "77614388_", "LOCAL_", "LOCAL"
            }
        }

        val activeHint = detectActiveAccountHint(nodes)
        if (observed.size == 1) {
            return observed.toList()
        }
        if (observed.size > 1) {
            if (!activeHint.isNullOrBlank()) {
                val matching = observed.filter { it.trimEnd('_').equals(activeHint, ignoreCase = true) }
                if (matching.isNotEmpty()) return matching
            }
            val realUids = observed.filter {
                val trimmed = it.trimEnd('_')
                trimmed.isNotEmpty() && !trimmed.equals("LOCAL", ignoreCase = true)
            }
            if (realUids.isNotEmpty()) return realUids
            return observed.toList()
        }
        if (!activeHint.isNullOrBlank()) {
            return listOf("${activeHint}_")
        }
        if (nodes.keys.any { it.startsWith("LOCAL_") }) {
            return listOf("LOCAL_")
        }
        if (nodes.keys.any { it.startsWith("LOCAL") && !it.startsWith("LOCAL_") }) {
            return listOf("LOCAL")
        }
        return listOf("")
    }

    private fun isFormatFlag(name: String, uid: String): Boolean {
        val suffix = if (uid.isBlank()) "" else "_$uid"
        return name == "OpenRijTest$suffix" || name == "OpenNewtonJsonTest$suffix"
    }

    private fun belongsToUid(name: String, uid: String) =
        SoulKnightQuickPatchEngine.matchUidShardFile(name)?.second.orEmpty().equals(uid, true)

    private fun findLatestMovedBackupDir(pkg: String, uid: String? = null): File? {
        val backupsDir = storagePaths.getBackupsDir()
        return backupsDir.listFiles { dir ->
            dir.isDirectory && dir.name.startsWith("rij_moved_") &&
                (dir.name.endsWith("_$pkg") || dir.name.matches(Regex("rij_moved_[0-9]{8}_[0-9]{6}"))) &&
                dir.listFiles().orEmpty().any { file ->
                    file.isFile && (uid == null || belongsToUid(file.name, uid)) &&
                        (file.name.endsWith(".data.new", true) || file.name.endsWith(".data.rij", true))
                }
        }?.maxByOrNull { it.name }
    }

    private fun extractPackageFromPath(path: String?): String? {
        if (path.isNullOrBlank()) return null
        return Regex("^/data/(?:user/\\d+|data)/([^/]+)/").find(path)?.groupValues?.getOrNull(1)
    }

    companion object {
        internal fun collectGameUpdates(
            source: JsonObject,
            targetPrefixes: List<String>,
            nodes: Map<String, Element>,
            scope: GamePrefsScope
        ): Map<String, XmlPatchOp> {
            // Select the values to write, but always derive XML indices from the complete account.
            val gameRoot = scope.select(source)
            val updates = linkedMapOf<String, XmlPatchOp>()

            // Build exact 0-based hero & pet index tables from game.data key insertion order
            val heroUnlockObj = gameRoot["heroUnlock"] as? JsonObject
            val heroIndexMap = linkedMapOf<String, Int>()
            (source["heroUnlock"] as? JsonObject)?.keys?.forEachIndexed { idx, heroName -> heroIndexMap[heroName] = idx }

            val petUnlockObj = gameRoot["petUnlock"] as? JsonObject
            val petIndexMap = linkedMapOf<String, Int>()
            (source["petUnlock"] as? JsonObject)?.keys?.forEachIndexed { idx, petName -> petIndexMap[petName] = idx }

            val skinLockObj = gameRoot["skinLock"] as? JsonObject
            val heroLevelObj = gameRoot["heroLevel"] as? JsonObject
            val heroSkillObj = gameRoot["heroSkillUnlock"] as? JsonObject
            val roomObjectLevelObj = gameRoot["roomObjectLevel"] as? JsonObject
            val rebornCardVal = (gameRoot["rebornCard"] as? JsonPrimitive)?.booleanOrNull
            val hasTutorialVal = (gameRoot["hasTutorial"] as? JsonPrimitive)?.intOrNull
            val firstInRoomVal = (gameRoot["firstInRoom"] as? JsonPrimitive)?.intOrNull
            val totalIndexVal = (gameRoot["totalIndex"] as? JsonPrimitive)?.intOrNull
            val normalCertsArr = gameRoot["normalModePassCertificates"] as? JsonArray

            for (prefix in targetPrefixes) {

                // 1. Hero Unlocks: <prefix>c<idx>_unlock
                heroUnlockObj?.forEach { (heroName, el) ->
                    val unlocked = (el as? JsonPrimitive)?.booleanOrNull ?: return@forEach
                    val cidx = heroIndexMap[heroName] ?: return@forEach
                    val key = "${prefix}c${cidx}_unlock"
                    val existing = nodes[key]
                    if (existing != null) {
                        val newVal = formatBoolForExistingNode(existing, unlocked)
                        if (nodeValue(existing) != newVal) {
                            updates[key] = XmlPatchOp(existing.tagName, newVal, existing)
                        }
                    } else if (unlocked) {
                        updates[key] = XmlPatchOp("string", "True", null)
                    }
                }

                // 2. Skin Unlocks: <prefix>c<idx>_skin<skinKey>
                skinLockObj?.forEach { (heroName, el) ->
                    val cidx = heroIndexMap[heroName] ?: return@forEach
                    val arr = el as? JsonArray ?: return@forEach
                    for (entryEl in arr) {
                        val obj = entryEl as? JsonObject ?: continue
                        val skinKey = (obj["Key"] as? JsonPrimitive)?.intOrNull ?: continue
                        val skinVal = (obj["Value"] as? JsonPrimitive)?.intOrNull ?: continue
                        val key = "${prefix}c${cidx}_skin$skinKey"
                        val strVal = skinVal.toString()
                        val existing = nodes[key]
                        if (existing != null) {
                            if (nodeValue(existing) != strVal) {
                                updates[key] = XmlPatchOp(existing.tagName, strVal, existing)
                            }
                        } else if (skinVal == 1) {
                            updates[key] = XmlPatchOp("int", "1", null)
                        }
                    }
                }

                // 3. Hero Levels: <prefix>c<idx>_level
                heroLevelObj?.forEach { (heroName, el) ->
                    val level = (el as? JsonPrimitive)?.intOrNull ?: return@forEach
                    val cidx = heroIndexMap[heroName] ?: return@forEach
                    val key = "${prefix}c${cidx}_level"
                    val strVal = level.toString()
                    val existing = nodes[key]
                    if (existing != null) {
                        if (nodeValue(existing) != strVal) {
                            updates[key] = XmlPatchOp(existing.tagName, strVal, existing)
                        }
                    } else if (level > 0) {
                        updates[key] = XmlPatchOp("int", strVal, null)
                    }
                }

                // 4. Hero Skills: <prefix>c_<HeroName>_skill_<skillKey>_unlock
                heroSkillObj?.forEach { (heroName, el) ->
                    val arr = el as? JsonArray ?: return@forEach
                    for (entryEl in arr) {
                        val obj = entryEl as? JsonObject ?: continue
                        val skillKey = (obj["Key"] as? JsonPrimitive)?.intOrNull ?: continue
                        val unlocked = (obj["Value"] as? JsonPrimitive)?.booleanOrNull ?: continue
                        val key = "${prefix}c_${heroName}_skill_${skillKey}_unlock"
                        val strVal = if (unlocked) "1" else "0"
                        val existing = nodes[key]
                        if (existing != null) {
                            if (nodeValue(existing) != strVal) {
                                updates[key] = XmlPatchOp(existing.tagName, strVal, existing)
                            }
                        } else if (unlocked) {
                            updates[key] = XmlPatchOp("int", "1", null)
                        }
                    }
                }

                // 5. Pet Unlocks: <prefix>p<petIdx>_unlock
                petUnlockObj?.forEach { (petName, el) ->
                    val unlocked = (el as? JsonPrimitive)?.booleanOrNull ?: return@forEach
                    val pidx = petIndexMap[petName] ?: return@forEach
                    val key = "${prefix}p${pidx}_unlock"
                    val existing = nodes[key]
                    if (existing != null) {
                        val newVal = formatBoolForExistingNode(existing, unlocked)
                        if (nodeValue(existing) != newVal) {
                            updates[key] = XmlPatchOp(existing.tagName, newVal, existing)
                        }
                    } else if (unlocked) {
                        updates[key] = XmlPatchOp("string", "True", null)
                    }
                }

                // 6–7. The scoped object contains only the intended currency keys.
                collectCurrencyUpdates(gameRoot, prefix, nodes, updates, changedOnly = scope is GamePrefsScope.Changed)

                // 8. Reborn Card: <prefix>reborn_card (1/0)
                if (rebornCardVal != null) {
                    val rcKey = "${prefix}reborn_card"
                    val rcStr = if (rebornCardVal) "1" else "0"
                    val existingRc = nodes[rcKey]
                    if (existingRc != null) {
                        if (nodeValue(existingRc) != rcStr) {
                            updates[rcKey] = XmlPatchOp(existingRc.tagName, rcStr, existingRc)
                        }
                    } else if (rebornCardVal) {
                        updates[rcKey] = XmlPatchOp("int", "1", null)
                    }
                }

                // 9. Room Object Levels: Chest, Safe, Book, Planet, CatFood -> furniture_*
                if (roomObjectLevelObj != null) {
                    val roomKeyMap = mapOf(
                        "Chest" to "furniture_chest",
                        "Safe" to "furniture_safe_level",
                        "Book" to "furniture_book_level",
                        "Planet" to "furniture_plant_level",
                        "CatFood" to "furniture_pet_food_level"
                    )
                    roomKeyMap.forEach { (jsonKey, xmlSuffix) ->
                        val lvl = (roomObjectLevelObj[jsonKey] as? JsonPrimitive)?.intOrNull ?: return@forEach
                        val fullKey = "$prefix$xmlSuffix"
                        val lvlStr = lvl.toString()
                        val existingRoom = nodes[fullKey]
                        if (existingRoom != null) {
                            if (nodeValue(existingRoom) != lvlStr) {
                                updates[fullKey] = XmlPatchOp(existingRoom.tagName, lvlStr, existingRoom)
                            }
                        } else if (lvl > 0) {
                            updates[fullKey] = XmlPatchOp("int", lvlStr, null)
                        }
                    }
                }

                // 10. Mode & Lobby Progression: has_tutorial, first_play, first_in_room, game_times, normal_certificate_0
                if (hasTutorialVal != null && hasTutorialVal >= 1) {
                    val tutKey = "${prefix}has_tutorial"
                    val existingTut = nodes[tutKey]
                    if (existingTut != null) {
                        if ((nodeValue(existingTut).toIntOrNull() ?: 0) < hasTutorialVal) {
                            updates[tutKey] = XmlPatchOp(existingTut.tagName, hasTutorialVal.toString(), existingTut)
                        }
                    } else {
                        updates[tutKey] = XmlPatchOp("int", hasTutorialVal.toString(), null)
                    }

                    val fpKey = "${prefix}first_play"
                    val existingFp = nodes[fpKey]
                    if (existingFp == null) {
                        updates[fpKey] = XmlPatchOp("int", "1", null)
                    } else if ((nodeValue(existingFp).toIntOrNull() ?: 0) < 1) {
                        updates[fpKey] = XmlPatchOp(existingFp.tagName, "1", existingFp)
                    }
                }
                if (firstInRoomVal != null && firstInRoomVal > 0) {
                    val firKey = "${prefix}first_in_room"
                    val existingFir = nodes[firKey]
                    val curFir = existingFir?.let { nodeValue(it).toIntOrNull() } ?: 0
                    if (firstInRoomVal > curFir) {
                        updates[firKey] = XmlPatchOp(existingFir?.tagName ?: "int", firstInRoomVal.toString(), existingFir)
                    }
                }
                if (totalIndexVal != null && totalIndexVal > 0) {
                    val gtKey = "${prefix}game_times"
                    val existingGt = nodes[gtKey]
                    val curGt = existingGt?.let { nodeValue(it).toIntOrNull() } ?: 0
                    if (totalIndexVal > curGt) {
                        updates[gtKey] = XmlPatchOp(existingGt?.tagName ?: "int", totalIndexVal.toString(), existingGt)
                    }
                }
                val first = normalCertsArr?.firstOrNull() as? JsonObject
                first?.let(::normalCertificateForPrefs)?.let { certificate ->
                    val key = "${prefix}normal_certificate_0"
                    val existing = nodes[key]
                    val previous = existing?.let { runCatching {
                        Json.parseToJsonElement(safeUrlDecode(nodeValue(it)))
                    }.getOrNull() }
                    if (previous != certificate) {
                        val encoded = URLEncoder.encode(certificate.toString(), "UTF-8").replace("+", "%20")
                        updates[key] = XmlPatchOp("string", encoded, existing)
                    }
                }
            }
            return updates
        }

        private fun collectCurrencyUpdates(
            game: JsonObject,
            prefix: String,
            nodes: Map<String, Element>,
            updates: MutableMap<String, XmlPatchOp>,
            changedOnly: Boolean
        ) {
            fun amount(field: String) = (game[field] as? JsonPrimitive)?.longOrNull
            fun update(name: String, value: Long?, create: Boolean = true) {
                if (value == null) return
                val key = prefix + name
                val existing = nodes[key]
                if (existing == null && !create) return
                val text = value.toString()
                if (existing == null || nodeValue(existing) != text) {
                    updates[key] = XmlPatchOp(existing?.tagName ?: "int", text, existing)
                }
            }

            update("furniture_fish_chips", amount("fishChip"))
            val gems = amount("gems")
            update("gems", gems)
            if (changedOnly) {
                update("last_gems", amount("lastGems"))
                update("var_gems", amount("varGems"))
                update("cumulative_gems", amount("cumulativeGems"))
            } else {
                update("last_gems", gems ?: amount("lastGems"), create = prefix + "gems" in nodes)
                if (gems != null) {
                    update("var_gems", 0L, create = false)
                    val previous = nodes[prefix + "cumulative_gems"]?.let { nodeValue(it).toLongOrNull() } ?: 0L
                    val total = maxOf(previous, amount("cumulativeGems") ?: 0L, gems)
                    update("cumulative_gems", total, create = total > 0L)
                }
            }
        }

        private val companionJson = Json { ignoreUnknownKeys = true }
        private val providerPrefixRegex = Regex(
            "^(?:VNM|GPV2|GP|TapTap|Apple|ChillyRoom|Chilly|Google|Facebook|FB|Huawei|Bilibili|Steam|KTPlay|Guest|Oppo|Vivo|Xiaomi)_(.+)$",
            RegexOption.IGNORE_CASE
        )
        private val uidPrefixedKeyRegex = Regex(
            "^(pid_[A-Za-z0-9]+_[0-9]+|[A-Za-z0-9-]+)_(?:c\\d+_(?:unlock|level|skin\\d+)|gems|last_gems|cloudSaveId|last_play_time|last_play_version|first_active|has_item_data)$",
            RegexOption.IGNORE_CASE
        )
        private val uidFlagSuffixRegex = Regex(
            "^(?:OpenRijTest|OpenNewtonJsonTest|HasMovedData)_(pid_[A-Za-z0-9]+_[0-9]+|[A-Za-z0-9-]+)$",
            RegexOption.IGNORE_CASE
        )
        private val pidCloudSaveIdKeyRegex = Regex(
            "^(pid_[A-Za-z0-9]+_[0-9]+)_cloudSaveId$",
            RegexOption.IGNORE_CASE
        )

        internal fun normalizeUidValue(raw: String?): String? {
            var v = raw?.trim().orEmpty().trimEnd('_')
            if (v.isEmpty() || v == "0" || v.equals("null", ignoreCase = true) || v.equals("LOCAL", ignoreCase = true)) {
                return null
            }
            providerPrefixRegex.matchEntire(v)?.groupValues?.getOrNull(1)?.let { stripped ->
                v = stripped.trim().trimEnd('_')
            }
            if (v.isEmpty() || v == "0" || v.equals("null", ignoreCase = true) || v.equals("LOCAL", ignoreCase = true)) {
                return null
            }
            if (v.any { it.isWhitespace() || it == '/' || it == '\\' }) return null
            return v
        }

        private fun safeUrlDecode(raw: String): String =
            if ('%' in raw) runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw) else raw

        private fun extractUidFromSdkJson(rawValue: String): String? {
            val decoded = safeUrlDecode(rawValue.trim())
            if (!decoded.startsWith("{")) return null
            val obj = runCatching { companionJson.parseToJsonElement(decoded) as? JsonObject }.getOrNull() ?: return null
            val direct = listOf("Id", "id", "Uid", "uid", "AccountId", "accountId")
                .firstNotNullOfOrNull { k -> (obj[k] as? JsonPrimitive)?.content?.let { normalizeUidValue(it) } }
            if (direct != null) return direct
            val userObj = (obj["User"] as? JsonObject) ?: (obj["user"] as? JsonObject)
            return userObj?.let { u ->
                listOf("Id", "id", "Uid", "uid")
                    .firstNotNullOfOrNull { k -> (u[k] as? JsonPrimitive)?.content?.let { normalizeUidValue(it) } }
            }
        }

        private fun extractPlayerIdFromSdkJson(rawValue: String): String? {
            val decoded = safeUrlDecode(rawValue.trim())
            if (!decoded.startsWith("{")) return null
            val obj = runCatching { companionJson.parseToJsonElement(decoded) as? JsonObject }.getOrNull() ?: return null
            val direct = listOf("PlayerId", "playerId", "Pid", "pid")
                .firstNotNullOfOrNull { k -> (obj[k] as? JsonPrimitive)?.content?.let { normalizeUidValue(it) } }
            if (direct != null) return direct
            val userObj = (obj["User"] as? JsonObject) ?: (obj["user"] as? JsonObject)
            return userObj?.let { u ->
                listOf("PlayerId", "playerId", "Pid", "pid")
                    .firstNotNullOfOrNull { k -> (u[k] as? JsonPrimitive)?.content?.let { normalizeUidValue(it) } }
            }
        }

        /**
         * Soul Knight 8.9.0 Global (`AndroidLocalSaveMigration`) migrates live local saves and
         * `playerprefs.xml` prefixes from `<Id>` to `pid_<scope>_<PlayerId>` (e.g. `pid_main_284477231`),
         * while `last_account_id`, `cloudSaveId` and `SdkUserCacheV2.Id` still carry the legacy numeric UID.
         * Only resolves to the migrated PID account when matching `pid_*` keys actually exist in `playerprefs.xml`,
         * preserving unmigrated accounts (e.g. CH Play VN) on their numeric UID.
         */
        private fun resolveMigratedPidAccount(
            nodes: Map<String, Element>,
            legacyUid: String?,
            playerId: String?
        ): String? {
            if (!playerId.isNullOrBlank()) {
                val pidPrefixRegex = Regex("^(pid_[A-Za-z0-9]+_${Regex.escape(playerId)})_", RegexOption.IGNORE_CASE)
                val matched = nodes.keys.firstNotNullOfOrNull { key ->
                    pidPrefixRegex.find(key)?.groupValues?.getOrNull(1)
                }
                if (matched != null) return matched
            }
            if (!legacyUid.isNullOrBlank()) {
                for ((key, el) in nodes) {
                    val pidAccount = pidCloudSaveIdKeyRegex.matchEntire(key)?.groupValues?.getOrNull(1) ?: continue
                    val cloudUid = normalizeUidValue(safeUrlDecode(nodeValue(el)))
                    if (cloudUid != null && cloudUid.equals(legacyUid, ignoreCase = true)) {
                        return pidAccount
                    }
                }
            }
            return null
        }

        private fun hasClearedSdkSession(nodes: Map<String, Element>): Boolean {
            val sessionEntries = nodes.entries.filter { it.key.contains("SdkSessionCache", ignoreCase = true) }
            if (sessionEntries.isEmpty()) return false
            // If every SdkSessionCache entry exists but has empty/null Token, user signed out of ChillyRoom SDK.
            return sessionEntries.all { (_, el) ->
                val dec = safeUrlDecode(nodeValue(el).trim())
                if (dec.isEmpty() || dec == "{}" || dec.equals("null", ignoreCase = true)) {
                    true
                } else {
                    val obj = runCatching { companionJson.parseToJsonElement(dec) as? JsonObject }.getOrNull()
                    val token = (obj?.get("Token") as? JsonPrimitive)?.content?.trim()
                    token.isNullOrEmpty() || token.equals("null", ignoreCase = true)
                }
            }
        }

        /**
         * Determines the currently logged-in Soul Knight account UID from `playerprefs.xml` (and optional
         * ThinkingData `loginID`), prioritizing live SDK session caches before legacy `last_*` keys.
         */
        internal fun detectActiveAccountHint(
            nodes: Map<String, Element>,
            thinkingDataLoginId: String? = null
        ): String? {
            fun preferMigratedPid(legacyUid: String?, playerId: String? = null): String? {
                resolveMigratedPidAccount(nodes, legacyUid, playerId)?.let { return it }
                return legacyUid
            }

            // 1. Live ChillyRoom SDK user/state caches (V2 prioritized over legacy V1; iterate ALL entries)
            if (!hasClearedSdkSession(nodes)) {
                val sdkV2Entries = nodes.entries
                    .filter { it.key.contains("SdkUserCacheV2", ignoreCase = true) }
                    .sortedByDescending { it.key }
                for ((_, el) in sdkV2Entries) {
                    val raw = nodeValue(el)
                    val uid = extractUidFromSdkJson(raw)
                    val pid = extractPlayerIdFromSdkJson(raw)
                    preferMigratedPid(uid, pid)?.let { return it }
                }

                val sdkV1Entries = nodes.entries
                    .filter {
                        it.key.contains("SdkUserCache", ignoreCase = true) &&
                            !it.key.contains("SdkUserCacheV2", ignoreCase = true)
                    }
                    .sortedByDescending { it.key }
                for ((_, el) in sdkV1Entries) {
                    val raw = nodeValue(el)
                    val uid = extractUidFromSdkJson(raw)
                    val pid = extractPlayerIdFromSdkJson(raw)
                    preferMigratedPid(uid, pid)?.let { return it }
                }

                val stateEntries = nodes.entries
                    .filter { it.key.contains("SdkStateCache", ignoreCase = true) }
                    .sortedByDescending { it.key }
                for ((_, el) in stateEntries) {
                    val raw = nodeValue(el)
                    val uid = extractUidFromSdkJson(raw)
                    val pid = extractPlayerIdFromSdkJson(raw)
                    preferMigratedPid(uid, pid)?.let { return it }
                }
            }

            // 2. Active cloudSaveId (e.g. GPV2_237148110, GP_a269e9edd6f057cd, TapTap_..., raw UID)
            nodes["cloudSaveId"]?.let { el ->
                preferMigratedPid(normalizeUidValue(safeUrlDecode(nodeValue(el))))?.let { return it }
            }

            // 3. last_account_id (normalized to strip any provider prefix)
            nodes["last_account_id"]?.let { el ->
                preferMigratedPid(normalizeUidValue(safeUrlDecode(nodeValue(el))))?.let { return it }
            }

            // 4. ThinkingData live loginID (updated on account sign-in)
            preferMigratedPid(normalizeUidValue(thinkingDataLoginId))?.let { return it }

            // 5. last_chilly_uid (fallback for ChillyRoom accounts)
            nodes["last_chilly_uid"]?.let { el ->
                preferMigratedPid(normalizeUidValue(safeUrlDecode(nodeValue(el))))?.let { return it }
            }

            // 6. UsedAccountsHistory (last entry in `_list`)
            nodes["UsedAccountsHistory"]?.let { el ->
                val raw = safeUrlDecode(nodeValue(el).trim())
                runCatching {
                    val obj = companionJson.parseToJsonElement(raw) as? JsonObject
                    val arr = obj?.get("_list") as? JsonArray
                    arr?.asReversed()?.firstNotNullOfOrNull { item ->
                        (item as? JsonPrimitive)?.content?.let { preferMigratedPid(normalizeUidValue(it)) }
                    }
                }.getOrNull()?.let { return it }
            }

            return null
        }

        /**
         * Collects all known authenticated account UIDs present anywhere in `playerprefs.xml`,
         * including fresh accounts that have not written `c0_unlock` yet.
         */
        internal fun collectObservedUids(
            nodes: Map<String, Element>,
            activeHint: String? = detectActiveAccountHint(nodes),
            thinkingDataLoginId: String? = null
        ): List<String> {
            val observed = linkedSetOf<String>()
            normalizeUidValue(activeHint)?.let { observed += it }

            nodes.keys.forEach { key ->
                // Guest keys like LOCALlast_gems must not create a fake account named LOCALlast.
                when (key.removePrefix("LOCAL")) {
                    "last_gems", "var_gems", "cumulative_gems" -> return@forEach
                }
                uidPrefixedKeyRegex.matchEntire(key)?.groupValues?.getOrNull(1)?.let { candidate ->
                    normalizeUidValue(candidate)?.let { observed += it }
                }
                uidFlagSuffixRegex.matchEntire(key)?.groupValues?.getOrNull(1)?.let { candidate ->
                    normalizeUidValue(candidate)?.let { observed += it }
                }
            }

            // AccountSaveSettingsIds = {"234612704":"234612704", ...}
            nodes["AccountSaveSettingsIds"]?.let { el ->
                val raw = safeUrlDecode(nodeValue(el).trim())
                runCatching {
                    val obj = companionJson.parseToJsonElement(raw) as? JsonObject
                    obj?.forEach { (k, v) ->
                        normalizeUidValue(k)?.let { observed += it }
                        (v as? JsonPrimitive)?.content?.let { normalizeUidValue(it) }?.let { observed += it }
                    }
                }
            }

            // UsedAccountsHistory = {"MaxCapacity":10,"_list":["UID1","UID2"]}
            nodes["UsedAccountsHistory"]?.let { el ->
                val raw = safeUrlDecode(nodeValue(el).trim())
                runCatching {
                    val obj = companionJson.parseToJsonElement(raw) as? JsonObject
                    (obj?.get("_list") as? JsonArray)?.asReversed()?.forEach { item ->
                        (item as? JsonPrimitive)?.content?.let { normalizeUidValue(it) }?.let { observed += it }
                    }
                }
            }

            // _movedLocalDataIds_ = GPV2_234612704,GPV2_237148110,
            nodes["_movedLocalDataIds_"]?.let { el ->
                safeUrlDecode(nodeValue(el)).split(',').forEach { token ->
                    normalizeUidValue(token)?.let { observed += it }
                }
            }

            // Also include any UIDs cached inside SDK / last_* / cloudSaveId / ThinkingData
            nodes["cloudSaveId"]?.let { normalizeUidValue(safeUrlDecode(nodeValue(it))) }?.let { observed += it }
            nodes["last_account_id"]?.let { normalizeUidValue(safeUrlDecode(nodeValue(it))) }?.let { observed += it }
            nodes["last_chilly_uid"]?.let { normalizeUidValue(safeUrlDecode(nodeValue(it))) }?.let { observed += it }
            normalizeUidValue(thinkingDataLoginId)?.let { observed += it }

            return observed.toList()
        }

        internal fun parsePrefsNodes(bytes: ByteArray): LinkedHashMap<String, Element> {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                isExpandEntityReferences = false
            }
            val builder = factory.newDocumentBuilder().apply {
                setEntityResolver { _, _ -> InputSource(StringReader("")) }
            }
            val doc = builder.parse(ByteArrayInputStream(bytes))
            val map = linkedMapOf<String, Element>()
            val children = doc.documentElement.childNodes
            for (i in 0 until children.length) {
                val el = children.item(i) as? Element ?: continue
                val name = el.getAttribute("name")
                if (name.isNotEmpty()) {
                    map[name] = el
                }
            }
            return map
        }

        internal fun nodeValue(el: Element): String =
            if (el.hasAttribute("value")) el.getAttribute("value") else el.textContent

        private fun formatBoolForExistingNode(el: Element, value: Boolean): String = when (el.tagName) {
            "int" -> if (value) "1" else "0"
            "boolean" -> if (value) "true" else "false"
            else -> {
                val cur = nodeValue(el).trim()
                if (cur == "true" || cur == "false") {
                    if (value) "true" else "false"
                } else {
                    if (value) "True" else "False"
                }
            }
        }

        /**
         * Surgically updates existing XML entries in-place without disturbing formatting, quotes,
         * or URL-encoded values of untouched tags, and appends new entries cleanly before `</map>`.
         */
        internal fun applySurgicalXmlPatches(
            originalXml: String,
            updates: Map<String, XmlPatchOp>
        ): String {
            var text = originalXml
            val toAppend = StringBuilder()

            for ((key, op) in updates) {
                val existing = op.existingNode
                if (existing != null) {
                    val tag = existing.tagName
                    val escapedName = Regex.escape(key)
                    val pattern = Regex("(?s)<$tag\\b[^>]*\\bname\\s*=\\s*[\"']$escapedName[\"'][^>]*(?:/>|>.*?</$tag\\s*>)")
                    val match = pattern.find(text)
                    if (match != null) {
                        val token = match.value
                        val updatedToken = if (existing.hasAttribute("value")) {
                            val attrMatch = Regex("\\bvalue\\s*=\\s*([\"'])(.*?)\\1").find(token)
                            if (attrMatch != null) {
                                token.replaceRange(attrMatch.groups[2]!!.range, escapeXmlAttr(op.newValue))
                            } else {
                                token
                            }
                        } else {
                            token.substringBefore('>') + ">" + escapeXmlText(op.newValue) + "</$tag>"
                        }
                        text = text.replaceRange(match.range, updatedToken)
                        continue
                    }
                }

                if (op.tagName == "string") {
                    toAppend.append("    <string name=\"${escapeXmlAttr(key)}\">${escapeXmlText(op.newValue)}</string>\n")
                } else {
                    toAppend.append("    <${op.tagName} name=\"${escapeXmlAttr(key)}\" value=\"${escapeXmlAttr(op.newValue)}\" />\n")
                }
            }

            if (toAppend.isNotEmpty()) {
                val closingIdx = text.lastIndexOf("</map>")
                text = if (closingIdx >= 0) {
                    text.substring(0, closingIdx) + toAppend.toString() + text.substring(closingIdx)
                } else {
                    text + "\n" + toAppend.toString()
                }
            }
            return text
        }

        private fun escapeXmlText(s: String): String = s
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

        private fun escapeXmlAttr(s: String): String = escapeXmlText(s).replace("\"", "&quot;")
    }
}
