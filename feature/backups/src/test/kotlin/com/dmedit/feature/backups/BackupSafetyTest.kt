package com.dmedit.feature.backups

import com.dmedit.core.model.BackupArchiveInfo
import com.dmedit.core.model.BackupEntry
import com.dmedit.core.model.BackupManifest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class BackupSafetyTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun duplicateAndSimultaneousNamesPreserveEveryOriginal() {
        val dir = temp.newFolder()
        val data = (1..4).map { n -> temp.newFile().apply { writeText("save-$n") } }
        val origin = copyNewBackup(data.first(), dir, "same")
        val hash = origin.archiveFingerprint()
        val latch = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(3)
        try {
            val futures = data.drop(1).map { file -> pool.submit<String> {
                latch.await()
                copyNewBackup(file, dir, "same").readText()
            } }
            latch.countDown()
            assertEquals(data.drop(1).map { it.readText() }, futures.map { it.get(10, TimeUnit.SECONDS) })
            assertEquals(hash, origin.archiveFingerprint())
            assertEquals(setOf("same.skdb", "same (1).skdb", "same (2).skdb", "same (3).skdb"),
                dir.list()!!.toSet())
        } finally { pool.shutdownNow() }
    }

    @Test fun samePathLengthAndTimestampDoNotReuseVerification() {
        val file = temp.newFile().apply { writeText("first") }
        val time = file.lastModified()
        val check = ArchiveCheck(file.archiveFingerprint(), BackupVerificationStatus.VERIFIED)
        assertTrue(check.stillMatches(file))
        file.writeText("other")
        assertTrue(file.setLastModified(time))
        assertFalse(check.stillMatches(file))
        assertFalse(check.copy(status = BackupVerificationStatus.CORRUPTED).stillMatches(file))
    }

    @Test fun disjointUidsNeverMixEvenWhenFileTypesDiffer() {
        val names = listOf("item_data_123456_.data", "statistic_pid_main_765432_.data.new", "game.data",
            "setting.data.rij", "misc_data_SHARED_.data", "unknown_123456_.data", "login.xml")
        assertTrue(runCatching { sharePlan(names, null) }.isFailure)
        assertTrue(runCatching { sharePlan(names, "765432") }.isFailure)
        assertEquals(mapOf(names[0] to "item_data_SHARED_.data"), sharePlan(names, "123456"))
        assertEquals(mapOf(names[1] to "statistic_SHARED_.data.new"), sharePlan(names, "pid_main_765432"))
    }

    @Test fun matchingTypesWithTwoAccountsKeepOnlySelectedFiles() {
        val names = listOf("setting_111_.data.rij", "setting_222_.data.rij", "setting_LOCAL.data.rij")
        assertEquals(mapOf(names[1] to "setting_SHARED_.data.rij"), sharePlan(names, "222"))
    }

    @Test fun guestSettingsAndUnrecognizedFiles() {
        val names = listOf("setting.data.rij", "setting.data.new", "setting.data", "screen.jpg",
            "game.data", "unused.json", "prefs.xml", "rogue.data.new")
        assertEquals(listOf("setting_SHARED_.data.rij", "setting_SHARED_.data.new", "setting_SHARED_.data",
            "game.data"), sharePlan(names, null).values.toList())
        assertTrue(runCatching { sharePlan(listOf("setting.data", "setting_LOCAL.data"), null) }.isFailure)
    }

    @Test fun nestedFieldsAreRemovedAndResidualIdsFailClosed() {
        val raw = """{"ChillyUid":"765432","tabs":[{"account2Name":"x","customPrivate":"secret","volume":0.4}],"uid":123456}"""
        assertEquals("""{"tabs":[{"volume":0.4}]}""", filteredJson(raw, listOf("customPrivate"), emptyList()))
        for (body in listOf("""{"x":"pid_main_765432"}""", """{"x":765432}""", "invalid", "null"))
            assertTrue(runCatching { filteredJson(body, emptyList(), listOf("pid_main_765432")) }.isFailure)
    }

    @Test fun xmlFilteringIsNotAnAnonymityClaim() {
        val entry = BackupEntry("shared_prefs/prefs.xml", "prefs.xml", 1, "test", true)
        val manifest = BackupManifest(gameProfileId = "test", packageName = "test", createdAtEpochMs = 1,
            sanitized = true, entries = listOf(entry))
        val backup = BackupArchiveInfo("personal.skdb", "personal.skdb", 1, manifest = manifest,
            entryNames = listOf(entry.archivePath, "files/setting_123_.data"))
        assertTrue(backup.privacyLabel().contains("XML"))
        assertFalse(backup.hasSharedEntries())
        val shared = backup.copy(entryNames = listOf("files/setting_SHARED_.data"))
        assertTrue(shared.hasSharedEntries())
        assertNotEquals(backup.privacyLabel(), shared.privacyLabel())
    }
}
