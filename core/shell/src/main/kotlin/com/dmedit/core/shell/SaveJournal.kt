package com.dmedit.core.shell

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.File

internal class RecoveryProblem(val vi: String, val en: String) : IllegalStateException(bi(vi, en))

data class PendingSave(
    val packageName: String, val uid: String, val files: List<String>,
    private val vi: String, private val en: String
) {
    fun reason(lang: AppLanguage): String = bi(vi, en, lang)
}

internal data class JournalRecord(
    val session: QuickRollbackSession,
    val filesDir: String,
    val modern: Boolean,
    val soulKnight: Boolean,
    val retain: Boolean,
    val undoId: String?
)

/** A marker is published before each write, never after it. The on-disk hash resolves
 * a crash between publishing the marker and replacing the target. */
internal class SaveJournal(
    private val gate: GameWriteGate,
    private val store: QuickRollbackStore,
    private val read: suspend (String) -> ByteArray?,
    private val replace: suspend (String, ByteArray?) -> Unit,
    private val checkRecovery: suspend (JournalRecord) -> Unit
) {
    private fun flag(id: String, step: String) = File(gate.folder, "$id.$step")
    private fun mark(id: String, step: String) {
        flag(id, step).outputStream().use { it.write(1); it.fd.sync() }
    }

    private fun publish(record: JournalRecord) {
        check(gate.folder.isDirectory || gate.folder.mkdirs())
        val file = gate.record(record.session.packageName)
        check(!file.exists())
        val tmp = File(gate.folder, record.session.id + ".tmp")
        val data = buildJsonObject {
            put("session", store.encodeSessions(listOf(record.session)))
            put("filesDir", record.filesDir)
            put("modern", record.modern)
            put("soulKnight", record.soulKnight)
            put("retain", record.retain)
            record.undoId?.let { put("undoId", it) }
        }
        try {
            tmp.outputStream().use { it.write(data.toString().toByteArray()); it.fd.sync() }
            check(tmp.renameTo(file))
        } finally {
            tmp.delete()
        }
    }

    private fun parse(pkg: String): JournalRecord {
        val obj = Json.parseToJsonElement(gate.record(pkg).readText()).jsonObject
        val session = store.decodeSessions(obj.getValue("session").toString()).single()
        check(session.packageName == pkg && session.id.matches(Regex("rb_[a-zA-Z0-9_-]+")))
        return JournalRecord(session, obj.getValue("filesDir").jsonPrimitive.content,
            obj.getValue("modern").jsonPrimitive.boolean, obj.getValue("soulKnight").jsonPrimitive.boolean,
            obj.getValue("retain").jsonPrimitive.boolean, obj["undoId"]?.jsonPrimitive?.content)
    }

    fun pendingPackages() = gate.folder.listFiles().orEmpty().filter { it.extension == "json" }.map { it.nameWithoutExtension }

    fun describe(pkg: String, reason: String, english: String = reason): PendingSave {
        val session = runCatching { parse(pkg).session }.getOrNull()
        val paths = session?.entries?.mapIndexedNotNull { index, entry ->
            if (flag(session.id, index.toString()).exists()) File(entry.targetPath).name else null
        }.orEmpty()
        return PendingSave(pkg, session?.uid.orEmpty(), paths, reason, english)
    }

    private fun clear(session: QuickRollbackSession, keepOriginals: Boolean) {
        val marker = gate.record(session.packageName)
        check(!marker.exists() || marker.delete())
        session.entries.indices.forEach { flag(session.id, it.toString()).delete() }
        flag(session.id, "done").delete()
        if (!keepOriginals) store.removeFiles(session)
    }

    suspend fun retry(pkg: String) = gate.exclusive(pkg, recovery = true) {
        if (gate.record(pkg).exists()) recover(parse(pkg))
    }

    private suspend fun recover(record: JournalRecord) {
        val s = record.session
        val history = store.load()
        // A durable history entry is itself the commit point for a retained edit.
        if (record.retain && history.any { it.id == s.id }) {
            clear(s, true)
            return
        }
        if (flag(s.id, "done").exists()) {
            history.singleOrNull { it.id == record.undoId }?.let { store.remove(it) }
            clear(s, false)
            return
        }
        val attempted = s.entries.withIndex().filter { flag(s.id, it.index.toString()).exists() }
        if (attempted.isNotEmpty()) {
            checkRecovery(record)
            val restore = mutableListOf<Triple<Int, RollbackEntry, ByteArray?>>()
            for ((index, entry) in attempted.asReversed()) {
                val now = read(entry.targetPath)?.sha256()
                if (now == entry.originalHash) {
                    flag(s.id, index.toString()).delete()
                    continue
                }
                val name = File(entry.targetPath).name
                if (now != entry.appliedHash) throw RecoveryProblem(
                    "$name đã thay đổi bên ngoài. Không ghi đè.", "$name was modified externally. Recovery paused."
                )
                val original = if (entry.createdNew) null else {
                    val file = File(entry.snapshotPath)
                    if (file.parentFile != File(gate.folder.parentFile, s.id) || !file.isFile) {
                        throw RecoveryProblem("Thiếu bản gốc $name.", "Missing original for $name.")
                    }
                    file.readBytes().also { check(it.sha256() == entry.originalHash) }
                }
                restore += Triple(index, entry, original)
            }
            for ((index, entry, original) in restore) {
                check(read(entry.targetPath)?.sha256() == entry.appliedHash) { staleSaveMessage() }
                replace(entry.targetPath, original)
                check(sameBytes(read(entry.targetPath), original)) { staleSaveMessage() }
                flag(s.id, index.toString()).delete()
            }
        }
        clear(s, false)
    }

    suspend fun commit(
        draft: SaveDraft,
        summary: String,
        soulKnight: Boolean = true,
        retain: Boolean = true,
        undo: QuickRollbackSession? = null,
        backup: ((Map<String, RollbackEntry>, String) -> Unit)? = null,
        validate: suspend () -> Unit = {}
    ): QuickRollbackSession? = gate.exclusive(draft.scan.packageName) {
        val files = draft.files
        if (files.isEmpty()) return@exclusive null
        require(!retain || (undo == null && files.none { it.after == null }))
        val history = store.load()
        if (undo != null) check(undo in history) { staleSaveMessage() }
        validate()
        val batch = QuickWriteBatch(store, draft.scan, { checkNotNull(read(it)) },
            { read(it) != null }, { path, bytes -> replace(path, bytes) })
        val staged = try {
            val originals = batch.stageDraft(draft, files, backup != null)
            backup?.invoke(originals, batch.id)
            val entries = files.map { f ->
                (originals[f.path] ?: RollbackEntry(f.path, "", createdNew = true))
                    .copy(appliedHash = f.after?.sha256())
            }
            val session = QuickRollbackSession(batch.id, System.currentTimeMillis(), draft.scan.packageName,
                draft.scan.selectedUid, summary, entries)
            store.checkWriteSpace(files.maxOf { maxOf(it.before?.size ?: 0, it.after?.size ?: 0) }.toLong())
            for ((path, before) in draft.inputs) check(sameBytes(read(path), before)) { staleSaveMessage() }
            validate()
            JournalRecord(session, draft.scan.filesDir, draft.scan.preferModernFormat, soulKnight, retain, undo?.id)
                .also { publish(it) }
        } catch (error: Exception) {
            batch.finish("cancelled")
            throw error
        }
        try {
            files.forEachIndexed { index, f ->
                check(sameBytes(read(f.path), f.before)) { staleSaveMessage() }
                mark(batch.id, index.toString())
                if (f.after == null) replace(f.path, null)
                else batch.write(f.path, f.after, created = f.before == null)
                check(sameBytes(read(f.path), f.after)) { staleSaveMessage() }
            }
            for (f in files) check(sameBytes(read(f.path), f.after)) { staleSaveMessage() }
            val saved = if (retain) batch.finish(summary) else {
                mark(batch.id, "done")
                if (undo != null) store.remove(undo)
                null
            }
            clear(staged.session, retain)
            saved
        } catch (failure: Exception) {
            val recovery = withContext(NonCancellable) { runCatching { recover(staged) } }
            val verifiedCommit = retain && recovery.isSuccess && store.load().any { it.id == batch.id }
            if (verifiedCommit) return@exclusive store.load().single { it.id == batch.id }
            val status = if (recovery.isFailure) {
                bi("Còn tệp chờ phục hồi. Mở Sửa nhanh để kiểm tra.", "Recovery pending. Review Quick Mod.")
            } else bi("Đã dừng và kiểm tra lại dữ liệu.", "Stopped and rechecked the save.")
            throw IllegalStateException("$status ${failure.message.orEmpty()}", failure).also { error ->
                recovery.exceptionOrNull()?.let { error.addSuppressed(it) }
            }
        }
    }
}
