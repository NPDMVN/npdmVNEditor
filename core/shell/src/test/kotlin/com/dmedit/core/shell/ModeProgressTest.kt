package com.dmedit.core.shell

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ModeProgressTest {
    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject
    private val presets = obj(requireNotNull(javaClass.getResource("/full_resources_80810.json")).readText())
    private fun patch(text: String) = ShardPatch(text).apply { applyModeProgress(presets) }.result()

    @Test fun freshLobbyHasIndependentMilestonesAndAllDifficulties() {
        val result = patch("{}")
        val events = result.getValue("event2Count").jsonObject
        assertTrue(events.getValue("pass").jsonPrimitive.int >= 1)
        assertTrue(events.getValue("room_unlock_statements_count").jsonPrimitive.int >= 7)
        for (index in listOf(10, 15, 20)) assertEquals(JsonPrimitive(1), events["room_unlock_level_index_$index"])
        for (tier in 0..3) assertEquals(JsonPrimitive(1), events["pass_normal_difficulty_$tier"])
        for (gate in listOf("badass", "season_mode", "defence_mode")) {
            assertEquals(JsonPrimitive(1), events["room_unlock_$gate"])
        }
        assertTrue(events.getValue("evt_bossrush").jsonPrimitive.int >= 3)
        val level = result.getValue("StatisticsData").jsonObject.getValue("LevelGameStatisticData").jsonObject
        assertEquals(JsonPrimitive("GameStatisticSystem.LevelGameStatisticData"), level["\$type"])
        assertEquals(result, patch(result.toString()))
    }

    @Test fun lowProgressIsRaisedAndHigherOrUnrelatedValuesSurvive() {
        val before = """{
            "passInfo":{"pass_normal_cur_level":"1","pass_bossrush_level":"3","pass_bossrush_cur_level":"42","custom":"x"},
            "event2Count":{"room_unlock_statements_count":1,"pass_normal_difficulty_3":9,"other":77},
            "StatisticsData":{"LevelGameStatisticData":{"_highestLevelArrived":{"Normal":35,"BossRush":3},
                "_enterDungeonTimes":{"Normal":99},"_finishLevelTimes":{"Normal#0":12}}},
            "recordedEvents":["custom","NewGameEntryBadass"]
        }"""
        val after = patch(before)
        val pass = after.getValue("passInfo").jsonObject
        assertEquals(JsonPrimitive("2"), pass["pass_normal_cur_level"])
        assertEquals(JsonPrimitive("20"), pass["pass_bossrush_level"])
        assertEquals(JsonPrimitive("42"), pass["pass_bossrush_cur_level"])
        assertEquals(JsonPrimitive("x"), pass["custom"])
        val level = after.getValue("StatisticsData").jsonObject.getValue("LevelGameStatisticData").jsonObject
        assertEquals(JsonPrimitive(35), level.getValue("_highestLevelArrived").jsonObject["Normal"])
        assertEquals(JsonPrimitive(20), level.getValue("_highestLevelArrived").jsonObject["BossRush"])
        assertEquals(JsonPrimitive(99), level.getValue("_enterDungeonTimes").jsonObject["Normal"])
        assertEquals(JsonPrimitive(12), level.getValue("_finishLevelTimes").jsonObject["Normal#0"])
        val events = after.getValue("event2Count").jsonObject
        assertEquals(JsonPrimitive(9), events["pass_normal_difficulty_3"])
        assertEquals(JsonPrimitive(77), events["other"])
        assertEquals(1, after.getValue("recordedEvents").jsonArray.count { it == JsonPrimitive("NewGameEntryBadass") })
        assertEquals(after, patch(after.toString()))
    }
}
