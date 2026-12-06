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

    @Test
    fun detectActiveAccountHintPrioritizesLiveSdkV2OverStaleLastAccountId() {
        val xml = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="last_account_id">234612704</string>
    <string name="last_chilly_uid">234612704</string>
    <string name="cloudSaveId">GPV2_234612704</string>
    <string name="SdkUserCache">{}</string>
    <string name="SdkUserCacheV2%231">%7B%22Id%22%3A237148110%2C%22Email%22%3A%22new%40example.com%22%7D</string>
    <string name="SdkSessionCacheV2%231">%7B%22Token%22%3A%22live_token_abc%22%7D</string>
</map>
"""
        val nodes = SoulKnightFormatSyncer.parsePrefsNodes(xml.toByteArray(Charsets.UTF_8))
        assertEquals("237148110", SoulKnightFormatSyncer.detectActiveAccountHint(nodes))
    }

    @Test
    fun detectActiveAccountHintFallsBackToCloudSaveIdWhenSdkSessionCleared() {
        val xml = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="last_chilly_uid">234612704</string>
    <string name="SdkUserCacheV2%231">%7B%22Id%22%3A234612704%7D</string>
    <string name="SdkSessionCacheV2%231">%7B%22Token%22%3A%22%22%7D</string>
    <string name="cloudSaveId">GP_a269e9edd6f057cd</string>
</map>
"""
        val nodes = SoulKnightFormatSyncer.parsePrefsNodes(xml.toByteArray(Charsets.UTF_8))
        assertEquals("a269e9edd6f057cd", SoulKnightFormatSyncer.detectActiveAccountHint(nodes))
    }

    @Test
    fun detectActiveAccountHintNormalizesPrefixedIdsAndThinkingDataFallback() {
        assertEquals("237148110", SoulKnightFormatSyncer.normalizeUidValue("GPV2_237148110"))
        assertEquals("a269e9edd6f057cd", SoulKnightFormatSyncer.normalizeUidValue("GP_a269e9edd6f057cd"))
        assertEquals("998877", SoulKnightFormatSyncer.normalizeUidValue("TapTap_998877"))
        assertEquals(null, SoulKnightFormatSyncer.normalizeUidValue("LOCAL"))
        assertEquals(null, SoulKnightFormatSyncer.normalizeUidValue("0"))

        val xmlPrefixedLast = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <string name="last_account_id">GPV2_555666777</string>
</map>
"""
        val nodesPrefixed = SoulKnightFormatSyncer.parsePrefsNodes(xmlPrefixedLast.toByteArray(Charsets.UTF_8))
        assertEquals("555666777", SoulKnightFormatSyncer.detectActiveAccountHint(nodesPrefixed))

        val emptyXml = "<map></map>"
        val emptyNodes = SoulKnightFormatSyncer.parsePrefsNodes(emptyXml.toByteArray(Charsets.UTF_8))
        assertEquals("888999000", SoulKnightFormatSyncer.detectActiveAccountHint(emptyNodes, thinkingDataLoginId = "888999000"))
    }

    @Test
    fun collectObservedUidsDiscoversFreshAccountsWithoutHeroUnlockKeys() {
        val xml = """<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <int name="234612704_gems" value="500000" />
    <int name="OpenRijTest_237148110" value="1" />
    <string name="AccountSaveSettingsIds">%7B%2211223344%22%3A%2211223344%22%7D</string>
    <string name="UsedAccountsHistory">%7B%22MaxCapacity%22%3A10%2C%22_list%22%3A%5B%22234612704%22%2C%2299001122%22%5D%7D</string>
    <string name="_movedLocalDataIds_">GPV2_234612704,GP_a269e9edd6f057cd,</string>
    <int name="LOCALhas_item_data" value="1" />
</map>
"""
        val nodes = SoulKnightFormatSyncer.parsePrefsNodes(xml.toByteArray(Charsets.UTF_8))
        val uids = SoulKnightFormatSyncer.collectObservedUids(nodes, activeHint = "237148110")
        assertTrue("237148110" in uids)
        assertTrue("234612704" in uids)
        assertTrue("11223344" in uids)
        assertTrue("99001122" in uids)
        assertTrue("a269e9edd6f057cd" in uids)
        assertFalse(uids.any { it.equals("LOCAL", ignoreCase = true) || it.isBlank() })
    }

    @Test
    fun resolveUidSelectionFollowsActiveAccountAndMtimeAndMatchesFlexibleUidFormats() {
        // 1. Flexible shard matching
        assertEquals("237148110", SoulKnightQuickPatchEngine.matchUidShardFile("item_data_237148110_.data")?.second)
        assertEquals("a269e9edd6f057cd", SoulKnightQuickPatchEngine.matchUidShardFile("item_data_a269e9edd6f057cd_.data.new")?.second)
        assertEquals("9e30ab3a-411b-5b23-e9de-1bc483789f6f", SoulKnightQuickPatchEngine.matchUidShardFile("statistic_9e30ab3a-411b-5b23-e9de-1bc483789f6f_.data")?.second)
        assertEquals(null, SoulKnightQuickPatchEngine.matchUidShardFile("mall_reload_data_LOCAL.data"))
        assertEquals(null, SoulKnightQuickPatchEngine.matchUidShardFile("item_data.data"))
        assertEquals(null, SoulKnightQuickPatchEngine.matchUidShardFile("escape_season_data_.data"))

        val files = setOf(
            "game.data",
            "item_data_234612704_.data",
            "item_data_237148110_.data",
            "statistic_234612704_.data",
            "statistic_237148110_.data"
        )
        val byMtime = listOf(
            "game.data",
            "item_data_237148110_.data",
            "statistic_237148110_.data",
            "item_data_234612704_.data",
            "statistic_234612704_.data"
        )

        // 2. Auto-follow active account when preferredUid is null (Refresh / ON_RESUME)
        val resActive = SoulKnightQuickPatchEngine.resolveUidSelection(
            activeUidHint = "237148110",
            observedUids = listOf("234612704", "237148110"),
            fileNames = files,
            filesByMtimeDesc = byMtime,
            preferredUid = null
        )
        assertEquals("237148110", resActive.detectedActiveUid)
        assertEquals("237148110", resActive.chosenUid)
        assertEquals(listOf("237148110", "234612704"), resActive.availableUids)

        // 3. Mtime tie-breaker when playerprefs activeUidHint is missing
        val resMtime = SoulKnightQuickPatchEngine.resolveUidSelection(
            activeUidHint = null,
            observedUids = listOf("234612704"),
            fileNames = files,
            filesByMtimeDesc = byMtime,
            preferredUid = null
        )
        assertEquals("237148110", resMtime.detectedActiveUid)
        assertEquals("237148110", resMtime.chosenUid)

        // 4. Explicit chip tap still allows switching manually to older UID
        val resManual = SoulKnightQuickPatchEngine.resolveUidSelection(
            activeUidHint = "237148110",
            observedUids = listOf("234612704", "237148110"),
            fileNames = files,
            filesByMtimeDesc = byMtime,
            preferredUid = "234612704"
        )
        assertEquals("237148110", resManual.detectedActiveUid)
        assertEquals("234612704", resManual.chosenUid)
    }
}
