package com.dmedit.core.shell

import org.junit.Assert.*
import org.junit.Test
import com.dmedit.core.model.BackupArchiveInfo
import com.dmedit.core.model.BackupManifest

class BackupGameTest {
    private val backup = BackupArchiveInfo("test.skdb", "test", 10, manifest = BackupManifest(
        gameProfileId = "sk", packageName = "game.vn", createdAtEpochMs = 0L))
    @Test fun refusesDifferentPackageOrProfile() {
        backup.requireMatchingGame("sk", "game.vn")
        assertTrue(runCatching { backup.requireMatchingGame("sk", "game") }.isFailure)
        assertTrue(runCatching { backup.requireMatchingGame("other", "game.vn") }.isFailure)
    }
}
