package com.dmedit.feature.explorer

import org.junit.Assert.*
import org.junit.Test
import com.dmedit.core.model.FileStat
import com.dmedit.core.model.SaveFileEntry

class ExplorerFilterTest {
    private val files = listOf("game.data", "item_data_123_.data.new", "item_data_456_.data",
        "item_data.data", "folder").map {
        SaveFileEntry(it, it, it, FileStat(isDirectory = it == "folder"), isGameRelevant = it != "folder")
    }
    private val state = ExplorerUiState(onlyUid = true, uid = "123", entries = files)
    @Test fun keepsCommonSaveAndDirectories() {
        assertEquals(listOf(files[0], files[1], files[4]), state.visibleEntries)
    }
    @Test fun searchAndGuestFiltersStillWork() {
        assertEquals(listOf(files[1]), state.copy(searchQuery = "ITEM").visibleEntries)
        assertEquals(files, state.copy(uid = "").visibleEntries)
    }
}
