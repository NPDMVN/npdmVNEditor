package com.dmedit.feature.editor

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PendingEditsTest {
    @Test fun oneUndoSnapshotPerBurstAndNoLostLastKeystroke() = runTest {
        val edits = PendingEdits(this)
        val history = mutableListOf<Int>()
        repeat(40) { i -> edits.schedule("raw", 350) { history += i } }
        delay(349)
        assertEquals(emptyList<Int>(), history)
        delay(2)
        assertEquals(listOf(39), history)
        edits.schedule("raw", 350) { history += 40 }
        edits.flush()
        delay(400)
        assertEquals(listOf(39, 40), history)
    }

    @Test fun independentFieldsFlushTogetherBeforeReview() = runTest {
        val edits = PendingEdits(this)
        val values = mutableListOf<Int>()
        edits.schedule("gems", 150) { values += 1 }
        edits.schedule("money", 150) { values += 2 }
        edits.schedule("gems", 150) { values += 3 }
        edits.flush()
        assertEquals(listOf(3, 2), values)
        edits.schedule("stale", 150) { values += 4 }
        edits.clear()
        delay(200)
        assertEquals(listOf(3, 2), values)
    }
}
