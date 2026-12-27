package com.dmedit.core.shell

import kotlinx.serialization.json.*

/** Both counters are one preset and one undo step, including on fresh accounts. */
fun JsonObject.withForgeWeapons(preset: JsonObject): JsonObject {
    fun JsonObject.child(name: String): JsonObject = when (val value = get(name)) {
        null, JsonNull -> JsonObject(emptyMap())
        is JsonObject -> value
        else -> error(bi("Sai cấu trúc ở $name", "Invalid structure at $name"))
    }
    fun JsonObject.counts(key: String): JsonObject {
        val values = child(key).toMutableMap()
        for ((id, amount) in preset) {
            val previous = (values[id] as? JsonPrimitive)?.longOrNull ?: 0L
            val requested = (amount as? JsonPrimitive)?.intOrNull ?: 8
            values[id] = JsonPrimitive(maxOf(8L, previous, requested.toLong()))
        }
        return JsonObject(values)
    }

    val stats = child("StatisticsData")
    val weapons = stats.child("WeaponGameStatisticData")
    val updated = buildJsonObject {
        put("\$type", "GameStatisticSystem.WeaponGameStatisticData")
        weapons.forEach { (key, value) -> if (key != "\$type" && key != "_weaponUsedTimes") put(key, value) }
        for (extra in listOf("_weaponBuiltTimes", "_weaponEatTimes", "_weaponFusionTimes", "_weaponItemTimes")) {
            if (extra !in weapons) put(extra, JsonObject(emptyMap()))
        }
        put("_weaponUsedTimes", weapons.counts("_weaponUsedTimes"))
    }
    return JsonObject(this + mapOf(
        "object2ObtainTime" to counts("object2ObtainTime"),
        "StatisticsData" to JsonObject(stats + ("WeaponGameStatisticData" to updated))
    ))
}
