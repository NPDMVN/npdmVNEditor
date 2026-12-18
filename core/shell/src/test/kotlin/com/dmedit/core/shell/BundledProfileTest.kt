package com.dmedit.core.shell

import org.junit.Assert.*
import org.junit.Test
import com.dmedit.core.model.VisualSchema
import com.dmedit.core.model.SchemaField
import kotlinx.serialization.json.*
import java.io.File

class BundledProfileTest {
    private val dir = File(checkNotNull(System.getProperty("appMainDir")), "assets/profiles/soul_knight")
    private val parser = Json { ignoreUnknownKeys = true }
    private val schemas = dir.resolve("schemas").listFiles().orEmpty().filter { it.name.endsWith(".schema.json") }
    private fun read(file: File) = parser.parseToJsonElement(file.readText())
    private fun schema(node: JsonElement) = parser.decodeFromJsonElement(VisualSchema.serializer(), node)

    @Test fun englishFormsKeepEveryFieldAndPath() {
        assertEquals(8, schemas.size)
        for (file in schemas) {
            val raw = read(file)
            val vi = schema(raw)
            val en = schema(englishSchema(raw))
            assertNotEquals(vi.title, en.title)
            val original = vi.sections.flatMap { it.fields }
            val translated = en.sections.flatMap { it.fields }
            assertEquals(original.map { it.id to it.jsonPath }, translated.map { it.id to it.jsonPath })
            assertTrue(translated.all { it.label.isNotBlank() })
        }
    }

    @Test fun countsAndCatalogMatchPreset() {
        val preset = read(dir.resolve("presets/full_resources_80810.json")).jsonObject
        val items = read(dir.resolve("catalogs/items_vi_en.json")).jsonObject.getValue("items").jsonObject
        assertEquals(33, preset.size)
        assertEquals(1083, preset.getValue("forge_weapons_all").jsonObject.size)
        val materials = preset.getValue("materials_all").jsonObject.keys
        assertEquals(147, materials.size)
        assertEquals(145, materials.count(::isBulkMaterial))
        val seeds = preset.getValue("seeds_all").jsonObject.keys
        assertEquals(47, seeds.size)
        assertTrue(items.keys.containsAll(materials + seeds))
        assertEquals(58, items.values.count { it.jsonObject["category"] == JsonPrimitive("pet") })
    }

    @Test fun formLimitsMatchCurrencyWarningsAndArenaCaps() {
        val fields = schemas.flatMap { schema(read(it)).sections }.flatMap { it.fields }.associateBy { it.jsonPath }
        for ((key, limit) in mapOf("gems" to 2000000L, "coin" to 500000L, "money" to 1000000L)) {
            assertEquals(limit, (fields.getValue("$.$key") as SchemaField.NumberStepper).safeMax)
        }
        assertEquals(5L, (fields.getValue("$.CollectedMonsters") as SchemaField.InventoryGrid).max)
        assertEquals(8L, (fields.getValue("$.CollectedEmblems") as SchemaField.InventoryGrid).max)
    }
}
