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
        val profile = read(dir.resolve("profile.json")).jsonObject
        assertEquals(JsonPrimitive("8.9.0"), profile["supportedGameVersion"])
        assertEquals(listOf(JsonPrimitive(80900)), profile["supportedVersionCodes"]?.jsonArray?.toList())

        val preset = read(dir.resolve("presets/full_resources_80900.json")).jsonObject
        val items = read(dir.resolve("catalogs/items_vi_en.json")).jsonObject.getValue("items").jsonObject
        assertEquals(34, preset.size)
        val escLegacy = preset.getValue("escape_heroes_legacy").jsonArray
        assertEquals(41, escLegacy.size)
        assertTrue(escLegacy.all { it is JsonPrimitive && it.isString })
        assertEquals(JsonPrimitive("Ranger"), escLegacy.first())
        assertEquals(JsonPrimitive("LadyChef"), escLegacy.last())
        assertEquals(1083, preset.getValue("forge_weapons_all").jsonObject.size)
        assertEquals(294, preset.getValue("blueprints_modern").jsonObject.size)
        assertEquals(294, preset.getValue("blueprints_legacy").jsonObject.size)
        val evolutions = preset.getValue("weapon_evolutions_all").jsonObject
        assertEquals(190, evolutions.size)
        for (w in listOf("weapon_012", "weapon_075", "weapon_103", "weapon_116", "weapon_176", "weapon_182", "weapon_198", "weapon_300")) {
            assertTrue("Missing 8.9.0 weapon evolution $w", w in evolutions)
        }
        val w270Skins = evolutions.getValue("weapon_270").jsonObject.getValue("UnlockedSkins").jsonArray
        assertTrue(JsonPrimitive("weapon_270_s_2") in w270Skins)

        val materials = preset.getValue("materials_all").jsonObject.keys
        assertEquals(151, materials.size)
        assertEquals(149, materials.count(::isBulkMaterial))
        val seeds = preset.getValue("seeds_all").jsonObject.keys
        assertEquals(47, seeds.size)
        assertTrue(items.keys.containsAll(materials + seeds))
        assertEquals(59, items.values.count { it.jsonObject["category"] == JsonPrimitive("pet") })
        assertTrue("MuscleReindeer" in items)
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
