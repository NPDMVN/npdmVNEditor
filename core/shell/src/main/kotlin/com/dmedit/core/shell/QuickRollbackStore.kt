package com.dmedit.core.shell

import kotlinx.serialization.json.*
import java.io.File
import java.util.UUID

fun List<QuickRollbackSession>.latestFor(scan: QuickModScanResult) = firstOrNull { it.matches(scan) }

internal fun newSessionId() = "rb_" + UUID.randomUUID().toString()

internal suspend fun restoreOriginals(
    entries: List<RollbackEntry>,
    readTarget: suspend (String) -> ByteArray,
    restore: suspend (String, ByteArray?) -> Unit
) {
    check(entries.isNotEmpty() && entries.distinctBy { it.targetPath }.size == entries.size)
    // Read every original before touching the game, including before deleting newly created files.
    val originals = entries.map { entry ->
        if (entry.createdNew) null else {
            val bytes = runCatching { File(entry.snapshotPath).readBytes() }.getOrNull()
            check(bytes != null && (entry.originalHash == null || bytes.sha256() == entry.originalHash)) {
                val name = File(entry.targetPath).name
                bi("Thiếu hoặc hỏng bản gốc $name. Hãy tìm bản .skdb trong Sao lưu.",
                    "Missing or damaged original for $name. Look for a .skdb in Backups.")
            }
            bytes
        }
    }
    for (entry in entries) {
        val current = readTarget(entry.targetPath)
        check(entry.appliedHash == null || current.sha256() == entry.appliedHash) {
            bi("Dữ liệu đã thay đổi từ lần sửa. Hãy kiểm tra lại trước khi khôi phục.",
                "Data has changed since this edit. Review your save before restoring.")
        }
    }
    entries.forEachIndexed { index, entry -> restore(entry.targetPath, originals[index]) }
}

/** Each session owns its originals. Only retire them after the new index is durable. */
internal class QuickRollbackStore(
    private val dir: File,
    private val legacyDir: File,
    private val availableBytes: () -> Long = { dir.usableSpace }
) {
    private val history = File(dir, "history.json")
    private val previous = File(dir, "history.bak")

    private fun sessionDir(id: String): File {
        require(id.matches(Regex("rb_[a-zA-Z0-9_-]+")))
        return File(dir, id)
    }

    fun discardEmpty(id: String) {
        sessionDir(id).delete()
    }

    fun checkWriteSpace(size: Long) {
        // Both the staging copy and the replacement can coexist with the old history.
        check(availableBytes() >= 2L * size + history.length()) {
            bi("Không đủ dung lượng để ghi. Hãy giải phóng bộ nhớ rồi thử lại.",
                "Insufficient storage. Free up space and try again.")
        }
    }

    fun stage(id: String, path: String, bytes: ByteArray): RollbackEntry {
        val folder = sessionDir(id)
        check(folder.isDirectory || folder.mkdirs())
        val file = File.createTempFile("original_", ".bin", folder)
        val hash = bytes.sha256()
        try {
            file.outputStream().use { it.write(bytes); it.fd.sync() }
            check(file.readBytes().sha256() == hash)
            return RollbackEntry(path, file.absolutePath, originalHash = hash)
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }

    private fun decode(): List<QuickRollbackSession> {
        if (!history.exists() && previous.exists()) check(previous.renameTo(history))
        if (!history.exists()) return emptyList()
        return decodeSessions(history.readText())
    }

    internal fun decodeSessions(text: String): List<QuickRollbackSession> =
        Json.parseToJsonElement(text).jsonArray.map { element ->
            val obj = element.jsonObject
            val entries = obj.getValue("entries").jsonArray.map {
                val e = it.jsonObject
                RollbackEntry(
                    e.getValue("targetPath").jsonPrimitive.content,
                    e["snapshotPath"]?.jsonPrimitive?.content.orEmpty(),
                    e["createdNew"]?.jsonPrimitive?.booleanOrNull ?: false,
                    e["originalHash"]?.jsonPrimitive?.content,
                    e["appliedHash"]?.jsonPrimitive?.content
                )
            }
            QuickRollbackSession(
                obj.getValue("id").jsonPrimitive.content, obj.getValue("timestampMs").jsonPrimitive.long,
                obj.getValue("packageName").jsonPrimitive.content, obj.getValue("uid").jsonPrimitive.content,
                obj.getValue("summary").jsonPrimitive.content, entries
            )
        }

    private data class DigestKey(val path: String, val size: Long, val modified: Long)
    private val displayDigests = mutableMapOf<DigestKey, String>()

    @Synchronized fun load(forDisplay: Boolean = false): List<QuickRollbackSession> {
        val stored = decode()
        val keep = mutableSetOf<DigestKey>()
        val migrated = stored.map { session ->
            val folder = sessionDir(session.id)
            var missing = 0
            val entries = session.entries.map { e ->
                val src = File(e.snapshotPath)
                when {
                    e.createdNew -> e
                    !src.isFile || !src.canRead() -> { missing++; e }
                    src.parentFile == folder && e.originalHash != null -> {
                        val key = DigestKey(src.path, src.length(), src.lastModified())
                        val digest = runCatching {
                            if (!forDisplay) src.readBytes().sha256() else {
                                keep += key
                                displayDigests.getOrPut(key) { src.readBytes().sha256() }
                            }
                        }.getOrNull()
                        if (digest != e.originalHash) missing++
                        e
                    }
                    src.parentFile == legacyDir -> {
                        // Older versions used second-resolution names. A shared path is ambiguous.
                        if (stored.sumOf { s -> s.entries.count { it.snapshotPath == e.snapshotPath } } > 1) {
                            missing++
                            e
                        } else runCatching {
                            stage(session.id, e.targetPath, src.readBytes()).copy(appliedHash = e.appliedHash)
                        }.getOrElse { missing++; e }
                    }
                    else -> { missing++; e }
                }
            }
            session.copy(entries = entries, missingCount = missing)
        }
        if (migrated.map { it.entries } != stored.map { it.entries }) persist(migrated)
        displayDigests.keys.retainAll(keep)
        return migrated
    }

    @Synchronized fun append(session: QuickRollbackSession) {
        val all = listOf(session) + load()
        require(session.entries.isNotEmpty() && all.distinctBy { it.id }.size == all.size)
        persist(all.take(10))
        all.drop(10).forEach { removeFiles(it) }
    }

    @Synchronized fun remove(session: QuickRollbackSession) {
        val current = load()
        check(session in current)
        persist(current.filterNot { it.id == session.id })
        removeFiles(session)
    }

    internal fun removeFiles(session: QuickRollbackSession) {
        val folder = sessionDir(session.id)
        folder.listFiles()?.filter { it.isFile && it.name.startsWith("original_") }?.forEach { it.delete() }
        folder.delete()
    }

    internal fun encodeSessions(sessions: List<QuickRollbackSession>) = buildJsonArray {
            sessions.forEach { s ->
                addJsonObject {
                    put("id", s.id)
                    put("timestampMs", s.timestampMs)
                    put("packageName", s.packageName)
                    put("uid", s.uid)
                    put("summary", s.summary)
                    putJsonArray("entries") {
                        s.entries.forEach { e ->
                            addJsonObject {
                                put("targetPath", e.targetPath)
                                put("snapshotPath", e.snapshotPath)
                                put("createdNew", e.createdNew)
                                e.originalHash?.let { put("originalHash", it) }
                                e.appliedHash?.let { put("appliedHash", it) }
                            }
                        }
                    }
                }
            }
        }

    private fun persist(sessions: List<QuickRollbackSession>) {
        val data = encodeSessions(sessions)
        val tmp = File(dir, "history.tmp")
        tmp.outputStream().use { it.write(data.toString().toByteArray()); it.fd.sync() }
        if (history.exists()) {
            if (previous.exists()) check(previous.delete())
            check(history.renameTo(previous))
        }
        if (!tmp.renameTo(history)) {
            previous.renameTo(history)
            error(bi("Không lưu được lịch sử hoàn tác.", "Could not save rollback history."))
        }
        previous.delete()
    }
}
