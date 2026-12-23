package com.dmedit.core.shell

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SaveJournalTest {
    @get:Rule val temp = TemporaryFolder()
    private val game = "/files/game.data"
    private val xml = "/shared_prefs/playerprefs.xml"
    private val created = "/files/misc_data_111_.data.new"
    private val target = QuickModScanResult(hasRoot = true, packageName = "game", selectedUid = "111",
        filesDir = "/files", targets = QuickModTargets(gameFile = game, prefsFile = xml))
    private fun prefs(a: Int, b: Int = 20, flag: Boolean = false) =
        ("""<map><int name="111_gems" value="$a"/><int name="222_gems" value="$b"/>""" +
            (if (flag) """<int name="111_flag" value="1"/>""" else "") + "</map>").toByteArray()

    private class ProcessDeath : Error()

    private inner class Fixture {
        val folder = temp.newFolder()
        val gate = GameWriteGate(File(folder, "pending"))
        val store = QuickRollbackStore(folder, temp.newFolder())
        val disk = mutableMapOf(game to "old".toByteArray(), xml to prefs(1))
        val writes = mutableListOf<String>()
        var canRecover = true
        var afterWrite: suspend (Int) -> Unit = {}
        fun journal() = SaveJournal(gate, store, { disk[it] }, { path, bytes ->
            assertTrue(gate.record("game").isFile)
            if (bytes == null) disk.remove(path) else disk[path] = bytes
            writes += path
            afterWrite(writes.size)
        }, { check(canRecover) { "No root" } })
        fun draft() = SaveDraft(target) { disk[it] }
        suspend fun plan() = draft().also {
            it.put(game, "new".toByteArray())
            it.put(xml, prefs(2))
            it.put(created, "mode".toByteArray(), created = true)
            assertArrayEquals(prefs(2), it.read(xml))
            it.put(xml, prefs(2, flag = true))
        }
        fun assertRestored() {
            assertArrayEquals("old".toByteArray(), disk[game])
            assertArrayEquals(prefs(1), disk[xml])
            assertFalse(created in disk)
            assertTrue(store.load().isEmpty())
            assertTrue(journal().pendingPackages().isEmpty())
        }
    }

    @Test fun restorePreviewIncludesSynchronizedXmlAndKeepsDiskUntouched() = runTest {
        val f = Fixture()
        val draft = f.plan()
        val same = "/files/statistic_111_.data"
        f.disk[same] = byteArrayOf(8)
        draft.put(same, byteArrayOf(8))
        val plan = RestorePreview(draft, setOf(game, created, same))
        assertEquals(listOf("game.data", "playerprefs.xml"), plan.overwritten)
        assertEquals(listOf(File(created).name), plan.created)
        assertEquals(listOf(File(same).name), plan.unchanged)
        assertTrue(f.writes.isEmpty())
        assertArrayEquals("old".toByteArray(), f.disk[game])
        f.disk[game] = "changed".toByteArray()
        assertTrue(runCatching { f.journal().commit(plan.draft, "restore") }.isFailure)
        assertTrue(f.writes.isEmpty())
    }

    @Test fun upgradeBetweenValidationAndWritingStopsAllChanges() = runTest {
        val f = Fixture()
        var version = 80900L
        val action = runCatching {
            f.journal().commit(f.plan(), "restore") {
                evaluateGameCompatibility("8.9.0", version, "8.9.0", listOf(80900L)).requireWritable()
                version = 81000L
            }
        }
        assertTrue(action.isFailure)
        assertTrue(f.writes.isEmpty())
        f.assertRestored()
    }

    @Test fun writePermissionRequiresExactVersionAndCode() {
        fun version(name: String?, code: Long?) = evaluateGameCompatibility(name, code, "8.9.0", listOf(80900L))
        version("8.9.0", 80900L).requireWritable()
        for (v in listOf(version(null, null), version("8.9.0", 0), version("8.9.1", 80900),
            version("8.8.1", 80810), version("8.9.1", 80901), version(null, 80900)))
            assertTrue(runCatching { v.requireWritable() }.isFailure)
    }

    @Test fun storageWarningBeforeBackupCanBeRetried() {
        val need = backupSpaceRequired(2000000, 4)
        val dir = temp.newFolder()
        assertTrue(runCatching { dir.requireBackupSpace(2000000, 4, need - 1) }.isFailure)
        dir.requireBackupSpace(2000000, 4, need)
        assertTrue(runCatching { backupSpaceRequired(Long.MAX_VALUE, 1) }.isFailure)
    }

    @Test fun exceptionAtEachWriteReversesOnlyTheAttemptedChanges() = runTest {
        for (n in 1..3) {
            val f = Fixture()
            f.afterWrite = { if (it == n) error("Interrupted") }
            val result = runCatching { f.journal().commit(f.plan(), "test") }
            assertTrue(result.isFailure)
            val first = listOf(game, xml, created).take(n)
            assertEquals(first + first.reversed(), f.writes)
            f.assertRestored()
        }
    }

    @Test fun restartAfterEachStepIncludingGameBeforeXml() = runTest {
        for (n in 1..3) {
            val f = Fixture()
            f.afterWrite = { if (it == n) throw ProcessDeath() }
            assertTrue(runCatching { f.journal().commit(f.plan(), "test") }.exceptionOrNull() is ProcessDeath)
            assertEquals(listOf("game"), f.journal().pendingPackages())
            assertEquals(n, f.journal().describe("game", "").files.size)
            f.journal().retry("game")
            f.journal().retry("game")
            assertEquals(2 * n, f.writes.size)
            f.assertRestored()
        }
    }

    @Test fun interruptedRecoveryCanResumeWithoutOverwritingAlreadyRestoredFiles() = runTest {
        val f = Fixture()
        f.afterWrite = { if (it == 3 || it == 4) throw ProcessDeath() }
        runCatching { f.journal().commit(f.plan(), "edit") }
        assertTrue(runCatching { f.journal().retry("game") }.exceptionOrNull() is ProcessDeath)
        assertFalse(created in f.disk)
        f.journal().retry("game")
        f.assertRestored()
        assertEquals(listOf(game, xml, created, created, xml, game), f.writes)
    }

    @Test fun failedRetryListsOnlyUnrestoredFilesAndCanChangeLanguage() = runTest {
        val f = Fixture()
        f.afterWrite = { if (it == 3) throw ProcessDeath() }
        runCatching { f.journal().commit(f.plan(), "edit") }
        f.disk.remove(created)
        f.disk[xml] = prefs(3, b = 21)
        val issue = runCatching { f.journal().retry("game") }.exceptionOrNull() as RecoveryProblem
        val pending = f.journal().describe("game", issue.vi, issue.en)
        assertEquals(listOf("game.data", "playerprefs.xml"), pending.files)
        assertTrue(pending.reason(AppLanguage.VI).contains("bên ngoài"))
        assertTrue(pending.reason(AppLanguage.EN).contains("externally"))
    }

    @Test fun rootLossBlocksOnlyTheAffectedPackageUntilRetry() = runTest {
        val f = Fixture()
        f.canRecover = false
        f.afterWrite = { if (it == 1) error("offline") }
        assertTrue(runCatching { f.journal().commit(f.plan(), "edit") }.isFailure)
        assertEquals(listOf("game.data"), f.journal().describe("game", "No root").files)
        assertTrue(runCatching { f.gate.exclusive("game") { 1 } }.isFailure)
        assertEquals(1, f.gate.exclusive("another.game") { 1 })
        f.canRecover = true
        f.journal().retry("game")
        f.assertRestored()
    }

    @Test fun externalXmlChangeAfterCrashBlocksRecoveryOfThePair() = runTest {
        val f = Fixture()
        f.afterWrite = { if (it == 2) throw ProcessDeath() }
        runCatching { f.journal().commit(f.plan(), "edit") }
        f.disk[xml] = prefs(2, b = 99)
        assertTrue(runCatching { f.journal().retry("game") }.isFailure)
        assertArrayEquals(prefs(2, b = 99), f.disk[xml])
        assertEquals(2, f.writes.size)
        assertTrue(f.gate.record("game").isFile)
    }

    @Test fun singleHistoryEntryHoldsTheFirstXmlAndLastAppliedHash() = runTest {
        val f = Fixture()
        val plan = f.plan()
        assertEquals(setOf("111_gems","111_flag"), plan.previewFiles()[1].changes.map { it.field }.toSet())
        assertTrue(plan.previewFiles().last().created)
        val saved = f.journal().commit(plan, "edit")!!
        assertEquals(saved, f.store.load().single())
        assertEquals(3, saved.entries.size)
        val original = saved.entries.single { it.targetPath == xml }
        assertArrayEquals(prefs(1), File(original.snapshotPath).readBytes())
        assertEquals(prefs(2, flag = true).sha256(), original.appliedHash)
        assertTrue(runCatching { f.journal().commit(plan, "duplicate") }.isFailure)
        assertEquals(1, f.store.load().size)
        assertEquals(3, f.writes.size)
    }

    @Test fun undoCanDeleteFirstAndRecoverAfterNextWriteFails() = runTest {
        val f = Fixture()
        val saved = f.journal().commit(f.plan(), "edit")!!
        val undo = f.draft()
        restoreOriginals(saved.entries.reversed(), undo::read) { path, value -> undo.put(path, value) }
        f.afterWrite = { if (it == 5) error("undo failed") }
        assertTrue(runCatching { f.journal().commit(undo, "undo", retain = false, undo = saved) }.isFailure)
        assertArrayEquals("mode".toByteArray(), f.disk[created])
        assertArrayEquals(prefs(2, flag = true), f.disk[xml])
        assertEquals(saved, f.store.load().single())
        f.journal().commit(undo, "undo", retain = false, undo = saved)
        f.assertRestored()
    }

    @Test fun noChangeSkipsBackupValidationHistoryAndWrites() = runTest {
        val f = Fixture()
        val plan = f.draft()
        plan.putJson(game, "randomized ciphertext".toByteArray(), """{"x":1, "y":2}""", """{"y":2,"x":1}""")
        plan.put(xml, prefs(1))
        assertTrue(plan.previewFiles().isEmpty())
        assertNull(f.journal().commit(plan, "nothing", backup = { _, _ -> fail() }, validate = { fail() }))
        assertTrue(f.writes.isEmpty())
        f.assertRestored()
    }

    @Test fun staleBytesChangedUidOrUnexpectedNewFileAbortBeforeWriting() = runTest {
        for (n in 0..2) {
            val f = Fixture()
            val plan = f.plan()
            if (n == 0) f.disk[xml] = prefs(3)
            if (n == 1) f.disk[created] = "other".toByteArray()
            var calls = 0
            val result = runCatching { f.journal().commit(plan, "edit", validate = { check(++calls < 2) }) }
            assertTrue(result.isFailure)
            assertTrue(f.writes.isEmpty())
            assertTrue(f.journal().pendingPackages().isEmpty())
            assertTrue(f.store.load().isEmpty())
        }
    }

    @Test fun concurrentDoubleClickCommitsOnce() = runTest {
        val f = Fixture()
        val plan = f.plan()
        val entered = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        f.afterWrite = { entered.complete(Unit); resume.await() }
        val first = async { f.journal().commit(plan, "edit") }
        entered.await()
        assertTrue(runCatching { f.journal().commit(plan, "second") }.isFailure)
        resume.complete(Unit)
        assertEquals(first.await(), f.store.load().single())
        assertEquals(3, f.writes.size)
    }

    @Test fun xmlScopeRejectsEditsOrRemovalOfOtherUid() {
        checkPrefsScope("111", prefs(1), prefs(2, flag = true))
        assertTrue(runCatching { checkPrefsScope("111", prefs(1), prefs(2, b = 21)) }.isFailure)
        assertTrue(runCatching { checkPrefsScope("111", prefs(1), "<map/>".toByteArray()) }.isFailure)
    }

    @Test fun nestedJsonPreviewShowsTheChangedValuesOnly() {
        val f = kotlinx.serialization.json.Json
        assertEquals(listOf(ValueChange("$.list[1].a", "2", "3")), jsonChanges(
            f.parseToJsonElement("""{"list":[1,{"a":2}]}"""), f.parseToJsonElement("""{"list":[1,{"a":3}]}""")))
    }
}
