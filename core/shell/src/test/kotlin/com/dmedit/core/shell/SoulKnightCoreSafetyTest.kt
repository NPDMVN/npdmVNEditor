package com.dmedit.core.shell

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xml.sax.SAXParseException

class SoulKnightCoreSafetyTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun minimalTemplatesAreValidJsonAndEscapeHasNonNullDeathBox() {
        val escObj = json.parseToJsonElement(SoulKnightQuickPatchEngine.MINIMAL_ESCAPE_TEMPLATE) as JsonObject
        val deathBox = escObj["deathBox"] as? JsonObject
        assertNotNull("deathBox must be a non-null EscapeDeathBoxData object", deathBox)
        assertEquals(false, (deathBox!!["hasDeathBox"] as? JsonPrimitive)?.booleanOrNull)
        val items = deathBox["items"] as? JsonObject
        assertNotNull(items)
        assertEquals(0, (items!!["slotCount"] as? JsonPrimitive)?.intOrNull)

        val monsObj = json.parseToJsonElement(SoulKnightQuickPatchEngine.MINIMAL_MONSRISE_TEMPLATE) as JsonObject
        assertTrue(monsObj.containsKey("CollectedMonsters"))
        assertTrue(monsObj.containsKey("CollectedEmblems"))

        val miscObj = json.parseToJsonElement(SoulKnightQuickPatchEngine.MINIMAL_MISC_TEMPLATE) as JsonObject
        assertTrue(miscObj.containsKey("unlockedKillEffectIds"))
    }

    @Test
    fun normalizeAndMergeMythicWeaponsStripsDuplicatesAndPhantomId28() {
        // Simulates a save previously modified by older preset containing duplicate IDs 18/19/20 and phantom ID 28
        val corruptedExisting = JsonArray(
            listOf(
                JsonObject(mapOf("id" to JsonPrimitive(0), "level" to JsonPrimitive(1))),
                JsonObject(mapOf("id" to JsonPrimitive(18), "level" to JsonPrimitive(2))),
                JsonObject(mapOf("id" to JsonPrimitive(18), "level" to JsonPrimitive(3))),
                JsonObject(mapOf("id" to JsonPrimitive(19), "level" to JsonPrimitive(3))),
                JsonObject(mapOf("id" to JsonPrimitive(19), "level" to JsonPrimitive(1))),
                JsonObject(mapOf("id" to JsonPrimitive(28), "level" to JsonPrimitive(3))),
                JsonObject(mapOf("id" to JsonPrimitive(-1), "level" to JsonPrimitive(3))),
                JsonPrimitive("corrupt_entry")
            )
        )
        val preset881 = JsonArray(
            (0..27).map { id ->
                JsonObject(mapOf("id" to JsonPrimitive(id), "level" to JsonPrimitive(3)))
            }
        )

        val merged = SoulKnightQuickPatchEngine.normalizeAndMergeMythicWeapons(corruptedExisting, preset881)
        assertEquals(28, merged.size)
        val ids = merged.map { ((it as JsonObject)["id"] as JsonPrimitive).intOrNull!! }
        assertEquals((0..27).toList(), ids)
        assertTrue(merged.all { ((it as JsonObject)["level"] as JsonPrimitive).intOrNull == 3 })
    }

    @Test
    fun mergePresetMapsDeduplicatesObjectArraysByPrimaryKey() {
        val base = mapOf(
            "mythic_weapons_all" to JsonArray(
                listOf(
                    JsonObject(mapOf("id" to JsonPrimitive(0), "level" to JsonPrimitive(3))),
                    JsonObject(mapOf("id" to JsonPrimitive(1), "level" to JsonPrimitive(3)))
                )
            ),
            "season_chips_modern" to JsonArray(
                listOf(
                    JsonObject(mapOf("chipName" to JsonPrimitive(4000), "level" to JsonPrimitive(10), "refineLevel" to JsonPrimitive(10)))
                )
            ),
            "escape_craft_blueprints_all" to JsonArray(listOf(JsonPrimitive("bp_a"), JsonPrimitive("bp_b"))),
            "materials_all" to JsonObject(mapOf("material_wood" to JsonPrimitive(500)))
        )

        val extra = mapOf(
            // Same id=0 with different level should NOT duplicate; new id=28 (future 8.9) SHOULD be appended
            "mythic_weapons_all" to JsonArray(
                listOf(
                    JsonObject(mapOf("id" to JsonPrimitive(0), "level" to JsonPrimitive(1))),
                    JsonObject(mapOf("id" to JsonPrimitive(28), "level" to JsonPrimitive(3)))
                )
            ),
            // Same chipName=4000 with lower level should NOT duplicate
            "season_chips_modern" to JsonArray(
                listOf(
                    JsonObject(mapOf("chipName" to JsonPrimitive(4000), "level" to JsonPrimitive(5), "refineLevel" to JsonPrimitive(2))),
                    JsonObject(mapOf("chipName" to JsonPrimitive(5000), "level" to JsonPrimitive(10), "refineLevel" to JsonPrimitive(10)))
                )
            ),
            "escape_craft_blueprints_all" to JsonArray(listOf(JsonPrimitive("bp_b"), JsonPrimitive("bp_c"))),
            "materials_all" to JsonObject(
                mapOf(
                    "material_wood" to JsonPrimitive(10),
                    "material_future_new" to JsonPrimitive(500)
                )
            )
        )

        val merged = ProfileRepository.mergePresetMaps(base, extra)

        val mythics = merged["mythic_weapons_all"] as JsonArray
        assertEquals(3, mythics.size)
        assertEquals(3, ((mythics[0] as JsonObject)["level"] as JsonPrimitive).intOrNull)
        assertEquals(28, ((mythics[2] as JsonObject)["id"] as JsonPrimitive).intOrNull)

        val chips = merged["season_chips_modern"] as JsonArray
        assertEquals(2, chips.size)

        val craftBps = merged["escape_craft_blueprints_all"] as JsonArray
        assertEquals(3, craftBps.size)

        val mats = merged["materials_all"] as JsonObject
        assertEquals(500, (mats["material_wood"] as JsonPrimitive).intOrNull)
        assertEquals(500, (mats["material_future_new"] as JsonPrimitive).intOrNull)
    }

    @Test
    fun sanitizeBackupFileBaseNameBlocksTraversalAndPreservesVietnamese() {
        assertEquals("fallback", AppStoragePaths.sanitizeFileBaseName("", "fallback"))
        assertEquals("fallback", AppStoragePaths.sanitizeFileBaseName("   ...  ", "fallback"))
        assertEquals("etc_passwd", AppStoragePaths.sanitizeFileBaseName("../../etc/passwd", "fallback"))
        assertEquals("save_1_2_3", AppStoragePaths.sanitizeFileBaseName("save:1/2\\3*?\"<>|", "fallback"))
        assertEquals("Sao lưu bản 8.8.1", AppStoragePaths.sanitizeFileBaseName("Sao lưu bản 8.8.1", "fallback"))
    }

    @Test
    fun surgicalXmlPatchEscapesAttributesAndPreservesUntouchedEntries() {
        val originalXml = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <int name="77614388_gems" value="100" />
    <string name="77614388_note">hello</string>
    <string name="untouched_url">a%20b%26c</string>
</map>
"""
        val nodes = SoulKnightFormatSyncer.parsePrefsNodes(originalXml.toByteArray(Charsets.UTF_8))
        val updates = linkedMapOf(
            "77614388_gems" to SoulKnightFormatSyncer.XmlPatchOp("int", "500000", nodes["77614388_gems"]),
            "77614388_note" to SoulKnightFormatSyncer.XmlPatchOp("string", "A & B <tag> \"ok\"", nodes["77614388_note"]),
            "77614388_new_attr" to SoulKnightFormatSyncer.XmlPatchOp("int", "1", null)
        )

        val patched = SoulKnightFormatSyncer.applySurgicalXmlPatches(originalXml, updates)
        // Must remain valid well-formed XML and round-trip exact values!
        val reparsed = SoulKnightFormatSyncer.parsePrefsNodes(patched.toByteArray(Charsets.UTF_8))
        assertEquals("500000", SoulKnightFormatSyncer.nodeValue(reparsed["77614388_gems"]!!))
        assertEquals("A & B <tag> \"ok\"", SoulKnightFormatSyncer.nodeValue(reparsed["77614388_note"]!!))
        assertEquals("a%20b%26c", SoulKnightFormatSyncer.nodeValue(reparsed["untouched_url"]!!))
        assertEquals("1", SoulKnightFormatSyncer.nodeValue(reparsed["77614388_new_attr"]!!))
        // Untouched entry must remain byte-identical
        assertTrue(patched.contains("""<string name="untouched_url">a%20b%26c</string>"""))
    }

    @Test(expected = SAXParseException::class)
    fun parsePrefsNodesRejectsTruncatedCorruptXml() {
        SoulKnightFormatSyncer.parsePrefsNodes("<map><int name=\"broken\"".toByteArray(Charsets.UTF_8))
    }

    @Test
    fun forbiddenServerMaterialsAndMultiUidModernDetectionWorkCorrectly() {
        assertTrue(SoulKnightAdvancedTools.isForbiddenServerMaterial("material_bp_point"))
        assertTrue(SoulKnightAdvancedTools.isForbiddenServerMaterial("material_activity_coin_2026"))
        assertTrue(SoulKnightAdvancedTools.isForbiddenServerMaterial("material_master_insight"))
        assertTrue(SoulKnightAdvancedTools.isForbiddenServerMaterial("material_master_enlightenment"))
        assertTrue(SoulKnightAdvancedTools.isForbiddenServerMaterial("material_mentor_wish"))
        assertTrue(SoulKnightAdvancedTools.isForbiddenServerMaterial("material_c12_master_inspiration"))
        assertFalse(SoulKnightAdvancedTools.isForbiddenServerMaterial("material_mech_fragment_m_mech_8"))
        assertFalse(SoulKnightAdvancedTools.isForbiddenServerMaterial("material_tape_doctor_12"))

        val summary = PrefsAccountSummary(
            prefsPath = "/data/user/0/com.ChillyRoom.DungeonShooter/shared_prefs/prefs.xml",
            activeUidHint = "111",
            observedUids = listOf("111", "222"),
            isModernRijEnabled = true,
            modernRijEnabledUids = setOf("111"),
            modernRijDisabledUids = setOf("222")
        )
        assertTrue(summary.isModernEnabledForUid("111"))
        assertFalse(summary.isModernEnabledForUid("222"))
        assertTrue(summary.isModernEnabledForUid("333"))
    }

    @Test
    fun quickModPlanDefaultsAndSafetyAuditAreConsistent() {
        val noIap = QuickModPlan.noIapSafeDefaults()
        assertFalse(noIap.editFishChips)
        assertFalse(noIap.unlockHeroes)
        assertTrue(noIap.gemSkinsOnly)
        assertTrue(noIap.unlockEscapeCraftBlueprints)
        assertFalse(noIap.evaluateCloudSafety(AppLanguage.EN).hasHighRisk)

        val onlyCraftBp = QuickModPlan(
            unlockHeroes = false, maxHeroLevels = false, unlockSkins = false, unlockSkills = false,
            unlockPets = false, enableRebornCard = false, maxRoomObjects = false, editGems = false,
            editFishChips = false, editSeasonCoins = false, editEscapeMoney = false, fullMaterials = false,
            fullSeeds = false, fullBlueprints = false, fullTickets = false, unlockGardenAndMoto = false,
            fullMythicWeapons = false, fullJewelry = false, fullWeaponEvolutions = false,
            unlockAllForgeWeapons = false, fullSeasonChipsAndSkills = false, expandEscapeStorage = false,
            fullMonsterRise = false, fullKillEffects = false, unlockAllGameModes = false,
            unlockEscapeMapsAndBase = false, unlockEscapeCraftBlueprints = true
        )
        assertEquals(1, onlyCraftBp.selectedCount)
        assertTrue(onlyCraftBp.touchesEscapeSeasonData)
        assertFalse(onlyCraftBp.touchesGameData)

        val risky = QuickModPlan(editFishChips = true)
        assertTrue(risky.evaluateCloudSafety(AppLanguage.VI).hasHighRisk)
        assertTrue(risky.evaluateCloudSafety(AppLanguage.EN).hasHighRisk)
    }
}
