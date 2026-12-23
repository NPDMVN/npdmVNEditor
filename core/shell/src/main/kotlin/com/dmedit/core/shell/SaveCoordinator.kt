package com.dmedit.core.shell

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/** The XML is shared. An edit for a logged-in account can only change its own namespace. */
internal fun checkPrefsScope(uid: String, before: ByteArray, after: ByteArray) {
    val old = prefsValues(before)
    val new = prefsValues(after)
    val allowedFlags = setOf("OpenRijTest_$uid", "OpenNewtonJsonTest_$uid")
    val valid = if (uid.isNotBlank()) {
        (old.keys + new.keys).all { key ->
            old[key] == new[key] || key.startsWith("${uid}_", ignoreCase = true) || key in allowedFlags
        }
    } else {
        listOf(before, after).all {
            SoulKnightFormatSyncer.collectObservedUids(SoulKnightFormatSyncer.parsePrefsNodes(it)).isEmpty()
        }
    }
    check(valid) { bi("XML có thay đổi ngoài UID đã chọn.", "The XML changes affect another account.") }
}

internal class SaveCoordinator(
    private val prober: AdaptiveRootProber,
    private val backend: AndroidRootBackend,
    private val gate: GameWriteGate,
    store: QuickRollbackStore,
    private val defaultShard: Regex,
    private val scan: suspend (String?, String?) -> QuickModScanResult,
    private val invalidateFiles: suspend () -> Unit,
    private val pending: MutableStateFlow<List<PendingSave>>
) {
    private val journal = SaveJournal(gate, store, backend::readOptional, { path, bytes ->
        val pkg = path.substringAfter("/data/user/").substringAfter('/').substringBefore('/')
        backend.checkStopped(pkg)
        if (bytes == null) backend.removeSaveFile(path)
        else backend.writeBytesTransactional(path, bytes, null, false).getOrThrow()
    }, ::checkRecovery)

    fun draft(target: QuickModScanResult) = SaveDraft(target, backend::readOptional)

    private fun report(pkg: String, error: Throwable?) {
        val issue = error?.suppressed?.filterIsInstance<RecoveryProblem>()?.firstOrNull() ?: error
        val item = when {
            !gate.record(pkg).isFile -> null
            issue is RecoveryProblem -> journal.describe(pkg, issue.vi, issue.en)
            else -> journal.describe(pkg, issue?.message ?: "Hãy thử phục hồi lại.", issue?.message ?: "Retry recovery.")
        }
        pending.update { list -> list.filterNot { it.packageName == pkg } + listOfNotNull(item) }
    }

    suspend fun recoverPending() {
        for (pkg in journal.pendingPackages()) {
            val error = runCatching { journal.retry(pkg) }.exceptionOrNull()
            report(pkg, error)
        }
    }

    fun validateRestorePaths(target: QuickModScanResult, paths: Set<String>) =
        checkDestinations(target, paths.toList(), true)

    private fun checkDestinations(live: QuickModScanResult, paths: List<String>, sk: Boolean) {
        val uid = live.selectedUid
        check(live.hasRoot && (live.detectedActiveUid.isBlank() || uid.equals(live.detectedActiveUid, true))) {
            staleSaveMessage()
        }
        for (path in paths) {
            if (path == live.targets.prefsFile) continue
            val file = File(path)
            check(file.path == path && file.parent == live.filesDir && file.name !in setOf("", ".", "..")) {
                staleSaveMessage()
            }
            if (!sk) continue
            val shard = SoulKnightQuickPatchEngine.matchUidShardFile(file.name)
            check(shard == null || shard.second.equals(uid, true)) { staleSaveMessage() }
            if (uid.isNotBlank()) {
                val save = file.name.endsWith(".data", true) || file.name.endsWith(".data.new", true) ||
                    file.name.endsWith(".data.rij", true)
                check(!defaultShard.matches(file.name) && (!save || shard != null || file.name.equals("game.data", true))) {
                    staleSaveMessage()
                }
            }
            if (file.name.equals("game.data", true)) {
                check(live.targets.gameFile == path || (live.targets.gameFile == null && uid.isBlank())) {
                    staleSaveMessage()
                }
            }
        }
    }

    private suspend fun requireRoot(pkg: String, dir: String) {
        val info = prober.probe()
        if (!info.hasRoot || prober.execRoot("id -u").stdout.singleOrNull()?.trim() != "0") {
            throw RecoveryProblem("Cần cấp lại quyền Root.", "Root access is required.")
        }
        check(dir.startsWith(backend.resolveGameDataRoot(info.activeUserId, pkg) + "/")) { staleSaveMessage() }
    }

    private suspend fun checkRecovery(record: JournalRecord) {
        val session = record.session
        val pkg = session.packageName
        requireRoot(pkg, record.filesDir)
        backend.checkStopped(pkg)
        val paths = session.entries.map { it.targetPath }
        if (record.soulKnight) {
            val live = scan(session.uid, pkg)
            if (!session.matches(live) || live.filesDir != record.filesDir) {
                throw RecoveryProblem("Kiểm tra lại UID và thư mục game.", "Check the account and game directory.")
            }
            checkDestinations(live, paths, true)
        } else {
            val prefsDir = checkNotNull(File(record.filesDir).parent) + "/shared_prefs"
            check(paths.all { File(it).parent == record.filesDir || File(it).parent == prefsDir }) { staleSaveMessage() }
        }
    }

    suspend fun commit(
        draft: SaveDraft,
        summary: String,
        soulKnight: Boolean = true,
        retain: Boolean = true,
        undo: QuickRollbackSession? = null,
        backup: ((Map<String, RollbackEntry>, String) -> Unit)? = null,
        forceStop: Boolean = true
    ): QuickRollbackSession? {
        val target = draft.scan
        val pkg = target.packageName
        var first = true
        try {
            return journal.commit(draft, summary, soulKnight, retain, undo, backup) {
                requireRoot(pkg, target.filesDir)
                if (soulKnight) target.installedGameVersion.requireWritable()
                if (first && forceStop) backend.forceStopPackage(pkg).getOrThrow()
                first = false
                // Re-read the package version in both journal checks; recovery stays independent.
                val live = if (soulKnight) scan(target.selectedUid, pkg) else target
                if (soulKnight) live.installedGameVersion.requireWritable()
                check(live.packageName == pkg && live.filesDir == target.filesDir &&
                    live.selectedUid == target.selectedUid && live.detectedActiveUid == target.detectedActiveUid &&
                    live.targets == target.targets && live.preferModernFormat == target.preferModernFormat) {
                    staleSaveMessage()
                }
                checkDestinations(live, draft.files.map { it.path }, soulKnight)
                if (soulKnight) {
                    live.targets.prefsFile?.let { path ->
                        SoulKnightFormatSyncer.parsePrefsNodes(draft.read(path))
                        draft.files.singleOrNull { it.path == path }?.let {
                            checkPrefsScope(live.selectedUid, checkNotNull(it.before), checkNotNull(it.after))
                        }
                    }
                }
                backend.checkStopped(pkg)
            }
        } catch (error: Exception) {
            if (gate.record(pkg).exists()) report(pkg, error)
            throw error
        } finally {
            invalidateFiles()
            if (!gate.record(pkg).exists()) report(pkg, null)
        }
    }
}
