package com.dmedit.feature.spoofer

import org.junit.Assert.*
import org.junit.Test
import com.dmedit.core.model.SpooferState

class SpooferStateTest {
    @Test fun refreshKeepsResultOnlyOnSamePackage() {
        val old = SpooferState(packageName = "a", statusMessage = "done")
        val loaded = SpooferState(packageName = "a", accountKeysFound = listOf("key"), errorMessage = "read")
        assertEquals(loaded.copy(statusMessage = "done"), loaded.afterRefresh(old))
        assertNull(loaded.copy(packageName = "b").afterRefresh(old).statusMessage)
    }
    @Test fun validatesHexBeforeConfirmation() {
        assertTrue(validSsaid("ABCDef0123456789"))
        assertFalse(validSsaid("xyz0123456789123"))
        assertFalse(validSsaid(""))
    }
}
