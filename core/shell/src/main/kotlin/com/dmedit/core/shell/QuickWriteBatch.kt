package com.dmedit.core.shell

import java.io.File

/** Snapshots are mandatory even when the optional portable .skdb is turned off. */
internal class QuickWriteBatch(
    private val store: QuickRollbackStore,
    private val scan: QuickModScanResult,
    private val read: suspend (String) -> ByteArray,
    private val exists: suspend (String) -> Boolean,
    private val writeBytes: suspend (String, ByteArray) -> Unit
) {
    val id = newSessionId()
    private val originals = linkedMapOf<String, RollbackEntry>()
    private val changes = linkedMapOf<String, RollbackEntry>()
    val entries get() = changes.values.toList()
    private var saved = false
    private var requiredPaths: Set<String>? = null
    var unverifiedPath: String? = null
        private set

    suspend fun prepare(plan: QuickModPlan, createArchive: (Map<String, RollbackEntry>) -> Unit) {
        check(!saved && requiredPaths == null && originals.isEmpty())
        store.load()
        val targets = scan.targets
        val required = plan.requestedFiles(scan).mapNotNull { it.second }.toMutableSet()
        if (plan.needsPrefs(scan)) {
            required += checkNotNull(targets.prefsFile) {
                bi("Không tìm thấy playerprefs.xml.", "Missing playerprefs.xml.")
            }
        }
        val paths = if (plan.autoCreateSkdbBackup) targets.allExisting() else required
        for (path in paths) {
            val bytes = read(path)
            if (path == targets.prefsFile && path in required) SoulKnightFormatSyncer.parsePrefsNodes(bytes)
            originals[path] = store.stage(id, path, bytes)
        }
        if (plan.autoCreateSkdbBackup) createArchive(originals)
        requiredPaths = required
    }

    /** If a later input disappeared during backup, abort before touching the first one. */
    private suspend fun preflight(required: Set<String>, firstPath: String, firstSize: Long) {
        var largest = firstSize
        // Verify the file about to be written last to minimize the gap before replacement.
        for (path in required.sortedBy { it == firstPath }) {
            val snapshot = originals.getValue(path)
            val original = originalBytes(path)
            largest = maxOf(largest, original.size.toLong())
            val current = read(path)
            check(current.sha256() == snapshot.originalHash) { changedMessage() }
        }
        store.checkWriteSpace(largest)
    }

    fun stageDraft(draft: SaveDraft, files: List<PlannedFile>, backup: Boolean): Map<String, RollbackEntry> {
        check(requiredPaths == null && !saved)
        val existing = files.filter { it.before != null }.map { it.path }.toSet()
        val paths = if (backup) existing + scan.targets.allExisting() else existing
        paths.forEach { path ->
            originals[path] = store.stage(id, path, checkNotNull(draft.inputs[path]))
        }
        requiredPaths = files.filter { it.before != null && it.after != null }.map { it.path }.toSet()
        return originals
    }

    fun originalBytes(path: String): ByteArray {
        val entry = originals.getValue(path)
        val bytes = try {
            File(entry.snapshotPath).readBytes()
        } catch (error: java.io.IOException) {
            throw IllegalStateException(bi("Không đọc được bản gốc của ${File(path).name}. Hãy thử lại.",
                "Cannot read the original for ${File(path).name}. Please retry."), error)
        }
        check(bytes.sha256() == entry.originalHash) { changedMessage() }
        return bytes
    }

    suspend fun write(path: String, bytes: ByteArray, created: Boolean = false) {
        val required = checkNotNull(requiredPaths)
        check(!saved && unverifiedPath == null && (created || path in required))
        if (changes.isEmpty()) preflight(required, path, bytes.size.toLong())
        else store.checkWriteSpace(bytes.size.toLong())
        val original = if (created) {
            check(path !in originals && !exists(path)) { changedMessage() }
            RollbackEntry(path, "", createdNew = true)
        } else {
            val snapshot = checkNotNull(originals[path]) { changedMessage() }
            if (changes.isNotEmpty()) {
                val expected = changes[path]?.appliedHash ?: snapshot.originalHash
                check(read(path).sha256() == expected) { changedMessage() }
            }
            snapshot
        }
        val updated = original.copy(appliedHash = bytes.sha256())
        try {
            writeBytes(path, bytes)
        } catch (error: Exception) {
            // Replacement may already have happened. If reading fails, preserve the original.
            // Rollback will still require the expected post-write hash before restoring it.
            val observed = runCatching { read(path).sha256() }.getOrNull()
            val before = changes[path]?.appliedHash ?: original.originalHash
            if (observed == null || observed != before) {
                changes[path] = updated
                if (observed != updated.appliedHash) unverifiedPath = path
            }
            throw error
        }
        changes[path] = updated
    }

    fun finish(summary: String): QuickRollbackSession? {
        if (saved) return null
        val session = if (changes.isEmpty()) null else QuickRollbackSession(
            id, System.currentTimeMillis(), scan.packageName, scan.selectedUid, summary, entries
        ).also { store.append(it) }
        saved = true
        originals.filterKeys { it !in changes }.values.forEach { File(it.snapshotPath).delete() }
        if (session == null) store.discardEmpty(id)
        return session
    }

    private fun changedMessage() = bi(
        "Tệp đích đã thay đổi. Hãy quét lại trước khi áp dụng.",
        "The target file changed. Rescan before applying."
    )
}
