package com.dmedit.feature.backups

import org.junit.Assert.*
import org.junit.Test
import com.dmedit.core.model.BackupArchiveInfo

class BackupListTest {
    @Test fun combinedQueryMatchesUidDateAndSource() {
        val info = BackupArchiveInfo("auto_UID_42_test.skdb", "test", 1, lastModifiedMs = 1800000000000,
            entryNames = listOf("files/item_data_42_.data"))
        assertTrue(info.matchesFilter("42 " + info.dateLabel() + " " + info.sourceLabel()))
        assertFalse(info.matchesFilter("42 2020-01-01"))
        assertFalse(info.matchesFilter("unrelated"))
    }
    @Test fun legacyMessageDoesNotClaimVerification() {
        assertNotEquals(restoreMessage(2, true), restoreMessage(2, false))
        assertTrue(restoreMessage(2, false).contains("Legacy", true))
    }
    @Test fun anonymizeSharedShardNameAndSettingStripRemoveUid() {
        assertEquals("item_data_SHARED_.data.new", anonymizeSharedShardName("item_data_234612704_.data.new"))
        assertEquals("setting_SHARED_.data", anonymizeSharedShardName("setting_77614388_.data"))
        assertEquals("game.data", anonymizeSharedShardName("game.data"))

        val cleaned = filteredJson("""{"ChillyUid":"234612704","LocalSaveMigratedPid":"pid1","LocalSaveMigrationTransactionId":"tx1","UseRijData":true,"bgmName":"bgm_hall"}""", emptyList(), listOf("234612704"))
        assertFalse(cleaned.contains("234612704"))
        assertFalse(cleaned.contains("LocalSaveMigratedPid"))
        assertFalse(cleaned.contains("LocalSaveMigrationTransactionId"))
        assertTrue(cleaned.contains("UseRijData"))
        assertTrue(cleaned.contains("bgm_hall"))
    }
}
