package com.dmedit.core.shell

import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.json.*

class ForgeWeaponsTest {
    @Test fun bothCountersAndTypeAreAddedAndRepeatedMergeIsStable() {
        val preset = buildJsonObject { put("a", 1); put("b", 12) }
        val initial = Json.parseToJsonElement("""{"other":true,"object2ObtainTime":{"a":99}}""").jsonObject
        val result = initial.withForgeWeapons(preset)
        val stats = result.getValue("StatisticsData").jsonObject.getValue("WeaponGameStatisticData").jsonObject
        assertEquals("GameStatisticSystem.WeaponGameStatisticData", stats.getValue("\$type").jsonPrimitive.content)
        assertEquals("""{"a":8,"b":12}""", stats["_weaponUsedTimes"].toString())
        for (extra in listOf("_weaponBuiltTimes", "_weaponEatTimes", "_weaponFusionTimes", "_weaponItemTimes")) {
            assertEquals("{}", stats[extra].toString())
        }
        assertEquals("""{"a":99,"b":12}""", result["object2ObtainTime"].toString())
        assertEquals(initial["other"], result["other"])
        assertEquals(result, result.withForgeWeapons(preset))
    }
}
