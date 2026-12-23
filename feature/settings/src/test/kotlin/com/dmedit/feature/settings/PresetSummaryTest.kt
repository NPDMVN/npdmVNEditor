package com.dmedit.feature.settings

import org.junit.Assert.*
import org.junit.Test
import com.dmedit.core.shell.AppLanguage
import com.dmedit.core.shell.PresetOverrideInfo

class PresetSummaryTest {
    @Test fun builtInAndCustomCountsInBothLanguages() {
        for (lang in listOf(AppLanguage.VI, AppLanguage.EN)) {
            val builtIn = presetSummary(PresetOverrideInfo(), lang)
            assertTrue(builtIn.contains("33") && builtIn.contains("8.9.0"))
            val added = presetSummary(PresetOverrideInfo(true, 17, 478), lang)
            assertTrue(added.contains("17") && added.contains("478") && added.contains("8.9.0"))
        }
    }
}
