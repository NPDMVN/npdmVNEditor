package com.dmedit.feature.settings

import org.junit.Assert.*
import org.junit.Test
import com.dmedit.core.shell.AppLanguage
import com.dmedit.core.shell.PresetOverrideInfo

class PresetSummaryTest {
    @Test fun builtInAndCustomCountsInBothLanguages() {
        for (lang in listOf(AppLanguage.VI, AppLanguage.EN)) {
            assertTrue(presetSummary(PresetOverrideInfo(), lang).contains("33"))
            val added = presetSummary(PresetOverrideInfo(true, 17, 478), lang)
            assertTrue(added.contains("17") && added.contains("478"))
        }
    }
}
