package com.dmedit.feature.editor

import com.dmedit.core.shell.QuickModPlan
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class CurrencyInputTest {
    @Test fun bulkInventoryAndImportedPresetsLeaveFishChipsAlone() {
        val materials = JsonObject(mapOf("material_fish" to JsonPrimitive(7), "material_wood" to JsonPrimitive(1)))
        assertEquals(setOf("material_wood"), materials.withoutFishChips().keys)
        val all = batchMaterials(materials, JsonPrimitive(500))
        assertEquals(JsonPrimitive(7), all["material_fish"])
        assertEquals(JsonPrimitive(500), all["material_wood"])
        assertTrue(batchMaterials(JsonObject(emptyMap()), JsonPrimitive(500)).isEmpty())
    }

    @Test fun emptyIsDistinctFromZeroAndValuesRespectTheLimit() {
        assertNull(parseCurrencyInput("", 100))
        assertNull(parseCurrencyInput(" ", 100))
        assertEquals(0L, parseCurrencyInput("0", 100))
        assertEquals(25L, parseCurrencyInput("25", 100))
        assertEquals(100L, parseCurrencyInput("9".repeat(30), 100))
    }

    @Test fun clearingAnyEnabledAmountInvalidatesThePlanUntilCorrectedOrDisabled() {
        val plan = QuickModPlan(editFishChips = true, editEscapeMoney = true)
        val blank = parseCurrencyInput("", 100)
        assertTrue(plan.copy(gemsValue = blank).hasMissingCurrency)
        assertTrue(plan.copy(fishChipsValue = blank).hasMissingCurrency)
        assertTrue(plan.copy(seasonCoinsValue = blank).hasMissingCurrency)
        assertTrue(plan.copy(escapeMoneyValue = blank).hasMissingCurrency)
        assertFalse(plan.copy(fishChipsValue = blank, editFishChips = false).hasMissingCurrency)
        assertFalse(plan.copy(escapeMoneyValue = 0L).hasMissingCurrency)
    }
}
