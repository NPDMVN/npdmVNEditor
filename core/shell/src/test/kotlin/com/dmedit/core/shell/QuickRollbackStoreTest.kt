package com.dmedit.core.shell

import com.dmedit.core.model.BackupArchiveInfo
import com.dmedit.core.model.BackupEntry
import com.dmedit.core.model.BackupManifest
import kotlinx.coroutines.test.runTest
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class QuickRollbackStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val scan = QuickModScanResult(hasRoot = true, packageName = "game", selectedUid = "222")
    private val a = QuickRollbackSession("a", 1, "game", "111", "A", emptyList())
    private val b = a.copy(id = "b", uid = "222", summary = "B")

    @Test fun latestBelongsToSelectedPackageAndUidOnly() {
        assertNull(listOf(a).latestFor(scan))
        assertEquals(b, listOf(a, b.copy(packageName = "other"), b).latestFor(scan))
        assertNull(listOf(a, b).latestFor(scan.copy(selectedUid = "")))
        assertEquals("", listOf(a, b.copy(uid = "")).latestFor(scan.copy(selectedUid = ""))?.uid)
    }

    @Test fun missingLastOriginalPreventsAllWritesAndDeletions() = runTest {
        val entries = listOf(
            RollbackEntry("first", temp.newFile().absolutePath),
            RollbackEntry("new", "", createdNew = true),
            RollbackEntry("last", temp.root.resolve("missing").absolutePath)
        )
        val written = mutableListOf<String>()
        val result = runCatching {
            restoreOriginals(entries, { byteArrayOf(1) }) { path, _ -> written += path }
        }
        assertTrue("Unexpected writes: $written", written.isEmpty())
        assertTrue(result.exceptionOrNull()?.message?.contains(".skdb") == true)
    }
    @Test fun changingTheActiveAccountInvalidatesEvenAPinnedSelection() {
        assertFalse(b.matches(scan.copy(detectedActiveUid = "111")))
        assertFalse(b.matches(scan.copy(hasRoot = false)))
        assertTrue(b.matches(scan.copy(detectedActiveUid = "222")))
    }

    @Test fun migrationPreservesPartialSessionsAndSurvivesCacheRemoval() {
        val dir = temp.newFolder("quick_rollbacks")
        val cache = temp.newFolder("rollback")
        val src = File(cache, "old").apply { writeText("before") }
        val index = File(dir, "history.json")
        index.writeText("""[{"id":"rb_1","timestampMs":1,"packageName":"game","uid":"222","summary":"old",
            "entries":[{"targetPath":"x","snapshotPath":"${src.invariantSeparatorsPath}","createdNew":false},
            {"targetPath":"y","snapshotPath":"${src.invariantSeparatorsPath}.missing","createdNew":false},
            {"targetPath":"z","snapshotPath":"","createdNew":true}]}]""")
        val store = QuickRollbackStore(dir, cache)
        val migrated = store.load().single()
        assertEquals(1, migrated.missingCount)
        assertEquals(3, migrated.entries.size)
        assertTrue(src.delete())
        assertEquals(migrated, QuickRollbackStore(dir, cache).load().single())
        val file = File(migrated.entries.first().snapshotPath)
        assertEquals("before", file.readText())
        assertEquals(File(dir, "rb_1"), file.parentFile)
    }

    @Test fun sameTimeEditsKeepSeparateOriginalsAndTrimOnlyTheOldest() {
        val dir = temp.newFolder()
        val store = QuickRollbackStore(dir, temp.newFolder())
        val originals = (1..11).map { number ->
            val id = newSessionId()
            val snapshot = store.stage(id, "same", byteArrayOf(number.toByte()))
            store.append(b.copy(id = id, entries = listOf(snapshot)))
            File(snapshot.snapshotPath)
        }
        assertEquals(10, store.load().size)
        assertFalse(originals.first().exists())
        assertEquals((2..11).toList(), originals.drop(1).map { it.readBytes().single().toInt() })
        val latest = store.load().first()
        store.remove(latest)
        assertEquals(9, store.load().size)
        assertFalse(originals.last().exists())
    }

    @Test fun changedProgressOrDamagedSnapshotCancelsEntireRestore() = runTest {
        val store = QuickRollbackStore(temp.newFolder(), temp.newFolder())
        val id = newSessionId()
        val entries = listOf("first", "last").map {
            store.stage(id, it, byteArrayOf(1)).copy(appliedHash = byteArrayOf(2).sha256())
        }
        var writes = 0
        val changed = runCatching {
            restoreOriginals(entries, { byteArrayOf(if (it == "last") 3 else 2) }) { _, _ -> writes++ }
        }
        assertTrue(changed.isFailure)
        File(entries.last().snapshotPath).writeText("bad")
        val damaged = runCatching {
            restoreOriginals(entries, { byteArrayOf(2) }) { _, _ -> writes++ }
        }
        assertTrue(damaged.isFailure)
        assertEquals(0, writes)
    }

    private val plan = QuickModPlan(autoCreateMissingModeFiles = false)
    private val files = QuickModTargets(itemFile = "item", statisticFile = "statistic")

    @Test fun failedReadOrArchiveVerificationStopsBeforeFirstWrite() = runTest {
        val store = QuickRollbackStore(temp.newFolder(), temp.newFolder())
        for (failure in listOf("read", "archive", "readWithoutArchive")) {
            var writes = 0
            val batch = QuickWriteBatch(store, scan.copy(targets = files),
                { if (it == "statistic" && failure.startsWith("read")) error("read") else byteArrayOf(1) },
                { true }, { _, _ -> writes++ })
            val attempt = runCatching {
                batch.prepare(plan.copy(autoCreateSkdbBackup = failure != "readWithoutArchive")) { error("archive") }
                batch.write("item", byteArrayOf(2))
            }
            assertTrue(attempt.isFailure)
            assertEquals(0, writes)
            assertNull(batch.finish("failed"))
            assertTrue(store.load().isEmpty())
        }
    }

    @Test fun lateTargetChangeOrMissingSnapshotPreventsTheFirstWrite() = runTest {
        for (failure in listOf("removed", "changed", "snapshot")) {
            val store = QuickRollbackStore(temp.newFolder(), temp.newFolder())
            val disk = mutableMapOf("item" to byteArrayOf(1), "statistic" to byteArrayOf(2))
            val writes = mutableListOf<String>()
            val batch = QuickWriteBatch(store, scan.copy(targets = files),
                { disk.getValue(it) }, { disk.containsKey(it) }, { path, _ -> writes += path })
            lateinit var lastSnapshot: File
            batch.prepare(plan) { lastSnapshot = File(it.getValue("statistic").snapshotPath) }
            when (failure) {
                "removed" -> disk.remove("statistic")
                "changed" -> disk["statistic"] = byteArrayOf(3)
                "snapshot" -> assertTrue(lastSnapshot.delete())
            }
            val result = runCatching { batch.write("item", byteArrayOf(4)) }
            assertTrue("Expected $failure to abort before writing", result.isFailure)
            assertTrue(writes.isEmpty())
            assertNull(batch.finish("stopped"))
            assertTrue(store.load().isEmpty())
        }
    }

    @Test fun unreadableAfterWriteDoesNotDiscardTheOnlyOriginal() = runTest {
        val store = QuickRollbackStore(temp.newFolder(), temp.newFolder())
        val disk = mutableMapOf("item" to byteArrayOf(1), "statistic" to byteArrayOf(2))
        var canRead = true
        val batch = QuickWriteBatch(store, scan.copy(targets = files),
            { check(canRead); disk.getValue(it) }, { disk.containsKey(it) }, { path, bytes ->
                disk[path] = bytes
                canRead = false
                error("Read-back unavailable")
            })
        batch.prepare(plan.copy(autoCreateSkdbBackup = false)) { fail() }
        assertTrue(runCatching { batch.write("item", byteArrayOf(4)) }.isFailure)
        batch.finish("interrupted")
        val entry = store.load().single().entries.single()
        assertEquals("item", batch.unverifiedPath)
        assertArrayEquals(byteArrayOf(1), File(entry.snapshotPath).readBytes())
        assertEquals(disk.getValue("item").sha256(), entry.appliedHash)
        restoreOriginals(listOf(entry), { disk.getValue(it) }) { path, bytes -> disk[path] = bytes!! }
        assertArrayEquals(byteArrayOf(1), disk.getValue("item"))
    }

    @Test fun insufficientSpaceForLaterFileStopsBeforeAnyWrite() = runTest {
        val store = QuickRollbackStore(temp.newFolder(), temp.newFolder()) { 10L }
        val disk = mapOf("item" to byteArrayOf(1), "statistic" to ByteArray(6))
        var writes = 0
        val batch = QuickWriteBatch(store, scan.copy(targets = files),
            { disk.getValue(it) }, { true }, { _, _ -> writes++ })
        batch.prepare(plan) { assertEquals(2, it.size) }
        val result = runCatching { batch.write("item", byteArrayOf(2)) }
        assertTrue(result.isFailure)
        assertEquals(0, writes)
        assertNull(batch.finish("stopped"))
        assertTrue(store.load().isEmpty())
    }

    @Test fun failedPreparationCannotBeUsedForLaterWrites() = runTest {
        val store = QuickRollbackStore(temp.newFolder(), temp.newFolder())
        var writes = 0
        val batch = QuickWriteBatch(store, scan.copy(targets = files),
            { byteArrayOf(1) }, { true }, { _, _ -> writes++ })
        assertTrue(runCatching { batch.prepare(plan) { error("corrupt .skdb") } }.isFailure)
        assertTrue(runCatching { batch.write("item", byteArrayOf(2)) }.isFailure)
        assertEquals(0, writes)
        assertNull(batch.finish("stopped"))
    }

    @Test fun identicalDisplayMetadataCannotBypassStrictRollbackVerification() {
        val store = QuickRollbackStore(temp.newFolder(), temp.newFolder())
        val id = newSessionId()
        val entry = store.stage(id, "item", byteArrayOf(1, 2))
        store.append(b.copy(id = id, entries = listOf(entry)))
        val snapshot = File(entry.snapshotPath)
        val time = snapshot.lastModified()
        assertEquals(0, store.load(forDisplay = true).single().missingCount)
        snapshot.writeBytes(byteArrayOf(1, 3))
        assertTrue(snapshot.setLastModified(time))
        assertEquals(1, store.load().single().missingCount)
    }

    @Test fun damagedOriginalIsFlaggedBeforeOpeningTheConfirmation() {
        val store = QuickRollbackStore(temp.newFolder(), temp.newFolder())
        val id = newSessionId()
        val entry = store.stage(id, "item", byteArrayOf(1, 2))
        store.append(b.copy(id = id, entries = listOf(entry)))
        File(entry.snapshotPath).writeBytes(byteArrayOf(1, 3))
        assertEquals(1, store.load().single().missingCount)
    }

    @Test fun portableBackupOffStillRestoresFirstOriginalAndRemovesCreatedFile() = runTest {
        val store = QuickRollbackStore(temp.newFolder(), temp.newFolder())
        val disk = mutableMapOf("item" to byteArrayOf(1), "statistic" to byteArrayOf(2))
        val batch = QuickWriteBatch(store, scan.copy(targets = files),
            { disk.getValue(it) }, { disk.containsKey(it) }, { path, bytes -> disk[path] = bytes })
        batch.prepare(plan.copy(autoCreateSkdbBackup = false)) { fail("Unexpected archive") }
        batch.write("item", byteArrayOf(3))
        batch.write("item", byteArrayOf(4))
        batch.write("new", byteArrayOf(5), created = true)
        val session = batch.finish("two files")!!
        assertEquals(session, store.load().single())
        assertEquals(2, session.entries.size)
        restoreOriginals(session.entries, { disk.getValue(it) }) { path, bytes ->
            if (bytes == null) disk.remove(path) else disk[path] = bytes
        }
        assertArrayEquals(byteArrayOf(1), disk.getValue("item"))
        assertFalse(disk.containsKey("new"))
        assertEquals(2, disk.size)
    }

    @Test fun archiveMustMatchAllStagedNamesHashesAndPayloads() {
        val bytes = "abc".toByteArray()
        val hash = bytes.sha256()
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hash)
        val entry = BackupEntry("files/item", "item", 3, hash)
        val prefs = BackupEntry("shared_prefs/p.xml", "p.xml", 3, hash, true)
        val manifest = BackupManifest(gameProfileId = "game", packageName = "game", createdAtEpochMs = 1,
            sanitized = false, entries = listOf(entry, prefs))
        val expected = manifest.entries.associate { it.archivePath to it.sha256 }
        val archive = BackupArchiveInfo("test", "test", 100, manifest = manifest, entryNames = expected.keys.toList())
        verifyQuickBackup(archive, expected) { bytes }
        assertThrows(IllegalStateException::class.java) {
            verifyQuickBackup(archive.copy(entryNames = listOf("files/item")), expected) { bytes }
        }
        assertThrows(IllegalStateException::class.java) {
            verifyQuickBackup(archive, expected) { if (it == prefs.archivePath) "xyz".toByteArray() else bytes }
        }
        assertThrows(IllegalStateException::class.java) {
            verifyQuickBackup(archive, expected + ("files/item" to "wrong")) { bytes }
        }
    }

    @Test fun localizedResultsDistinguishMissingPartialAndComplete() {
        val skipped = plan.skippedGroups(scan, AppLanguage.VI)
        assertTrue(applySummary(0, skipped, AppLanguage.VI).startsWith("Chưa áp dụng"))
        assertTrue(skipped.any { it.contains("thiếu tệp game.data") })
        val en = plan.skippedGroups(scan.copy(targets = files), AppLanguage.EN)
        assertTrue(applySummary(2, en, AppLanguage.EN).contains("Partially applied"))
        assertTrue(en.any { it.contains("missing game.data") && it.contains("Gems") })
        assertFalse(en.any { it.contains("Fish Chips") })
        assertFalse(en.any { it.contains("item_data") })
        assertFalse(QuickModApplyResult(0, emptyList(), emptyList()).complete)
        assertFalse(QuickModApplyResult(2, emptyList(), emptyList(), skipped = en).complete)
        assertTrue(QuickModApplyResult(2, emptyList(), emptyList()).complete)
    }
}
