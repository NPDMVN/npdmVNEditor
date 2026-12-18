package com.dmedit.core.shell

import kotlinx.serialization.json.*

/** The lobby reads event2Count independently of the dungeon statistics. */
internal fun ShardPatch.applyModeProgress(presets: Map<String, JsonElement>) {
    val stats = original["StatisticsData"] as? JsonObject
    val level = stats?.get("LevelGameStatisticData") as? JsonObject
    val path = "$.StatisticsData.LevelGameStatisticData"
    if (level == null) {
        set("$path.\$type", JsonPrimitive("GameStatisticSystem.LevelGameStatisticData"))
    }

    fun raiseMap(field: String, current: JsonElement?, presetKey: String) {
        val required = requireNotNull(presets[presetKey] as? JsonObject) { presetKey }
        val old = current as? JsonObject
        val raised = buildJsonObject {
            for ((key, target) in required) {
                // passInfo stores decimal strings. The statistic maps store integers.
                val value = (old?.get(key) as? JsonPrimitive)?.longOrNull
                if (value == null || value < target.jsonPrimitive.long) put(key, target)
            }
        }
        if (raised.isNotEmpty()) merge(field, raised, overwriteExisting = true)
    }
    raiseMap("$path._enterDungeonTimes", level?.get("_enterDungeonTimes"), "mode_unlock_enter_times")
    raiseMap("$path._finishDungeonTimes", level?.get("_finishDungeonTimes"), "mode_unlock_finish_times")
    raiseMap("$path._highestLevelArrived", level?.get("_highestLevelArrived"), "mode_unlock_highest_level")
    if (((level?.get("_enterBadAssTimes") as? JsonPrimitive)?.longOrNull ?: 0L) < 1L) {
        set("$path._enterBadAssTimes", JsonPrimitive(1))
    }
    raiseMap("$.event2Count", original["event2Count"], "mode_unlock_event_counts")
    raiseMap("$.passInfo", original["passInfo"], "mode_unlock_pass_info")
    merge("$.recordedEvents", presets.getValue("mode_unlock_recorded_events"), overwriteExisting = false)
}

// game.data uses enum names. Unity PlayerPrefs expects the same record with numeric enum IDs.
internal fun normalCertificateForPrefs(certificate: JsonObject): JsonObject? {
    val mode = certificate["gameMode"] as? JsonPrimitive ?: return null
    if (mode.content != "Normal" && mode.intOrNull != 0) return null
    val difficulty = (certificate["difficulty"] as? JsonPrimitive)?.content
        ?.removePrefix("Tier")?.toIntOrNull()?.takeIf { it in 0..3 } ?: return null
    return JsonObject(certificate + mapOf("gameMode" to JsonPrimitive(0), "difficulty" to JsonPrimitive(difficulty)))
}
