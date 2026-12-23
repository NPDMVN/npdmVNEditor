package com.dmedit.core.shell

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test

class OwnershipProtectionAndV150Test {
    private val presets = Json.parseToJsonElement(
        requireNotNull(javaClass.getResource("/full_resources_80900.json")).readText()
    ).jsonObject

    @Test
    fun protectedItemListMatches890AntiCheatTable() {
        assertTrue(SoulKnightOwnershipProtection.isProtectedHeroSkin("AiGirl", 10))
        assertFalse(SoulKnightOwnershipProtection.isProtectedHeroSkin("AiGirl", 9))
        assertFalse(SoulKnightOwnershipProtection.isProtectedHeroSkin("Knight", 10))
        assertTrue(SoulKnightOwnershipProtection.isProtectedPet("MuscleReindeer"))
        assertFalse(SoulKnightOwnershipProtection.isProtectedPet("FishChipKing"))
        assertTrue(SoulKnightOwnershipProtection.isProtectedKillEffect(9))
        assertTrue(SoulKnightOwnershipProtection.isProtectedKillEffect(10))
        assertFalse(SoulKnightOwnershipProtection.isProtectedKillEffect(8))
        assertTrue(SoulKnightOwnershipProtection.isProtectedWeaponSkin("weapon_012_s_1"))
        assertTrue(SoulKnightOwnershipProtection.isProtectedWeaponSkin("weapon_300_s_1"))
        assertFalse(SoulKnightOwnershipProtection.isProtectedWeaponSkin("weapon_270_s_2"))
    }

    @Test
    fun filterWeaponEvolutionsOmitsProtectedSkinsWhileKeepingEvolutionLevel() {
        val raw = presets.getValue("weapon_evolutions_all").jsonObject
        val full = SoulKnightOwnershipProtection.filterWeaponEvolutions(raw, skipProtected = false)
        assertEquals(190, full.size)
        assertTrue("weapon_012" in full)

        val safe = SoulKnightOwnershipProtection.filterWeaponEvolutions(raw, skipProtected = true)
        assertEquals(189, safe.size)
        assertFalse("weapon_012" in safe)

        val w300 = safe.getValue("weapon_300").jsonObject
        assertEquals(1, w300.getValue("Level").jsonPrimitive.int)
        assertEquals(0, w300.getValue("CurrentSkinIndex").jsonPrimitive.int)
        assertTrue(w300.getValue("UnlockedSkins").jsonArray.isEmpty())

        val w116 = safe.getValue("weapon_116").jsonObject
        assertEquals(1, w116.getValue("Level").jsonPrimitive.int)
        assertEquals(listOf(JsonPrimitive("weapon_116_s_1")), w116.getValue("UnlockedSkins").jsonArray.toList())
    }

    @Test
    fun filterKillEffectsStripsProtectedIdsWhenEnabled() {
        val raw = presets.getValue("kill_effects_all").jsonArray
        assertEquals(11, SoulKnightOwnershipProtection.filterKillEffects(raw, skipProtected = false).size)
        val safe = SoulKnightOwnershipProtection.filterKillEffects(raw, skipProtected = true)
        assertEquals(9, safe.size)
        assertFalse(JsonPrimitive(9) in safe)
        assertFalse(JsonPrimitive(10) in safe)
        assertTrue(JsonPrimitive(8) in safe)
    }

    @Test
    fun detectProtectedItemsInSaveFindsAllSixItems() {
        val game = Json.parseToJsonElement(
            """{"skinLock":{"AiGirl":[{"Key":9,"Value":1},{"Key":10,"Value":1}]},"petUnlock":{"MuscleReindeer":true,"Cat":true}}"""
        ).jsonObject
        val we = Json.parseToJsonElement(
            """{"weapons":{"weapon_012":{"UnlockedSkins":["weapon_012_s_1"]},"weapon_300":{"UnlockedSkins":["weapon_300_s_1"]}}}"""
        ).jsonObject
        val misc = Json.parseToJsonElement("""{"unlockedKillEffectIds":[0,1,9,10]}""").jsonObject

        val found = SoulKnightOwnershipProtection.detectProtectedItemsInSave(game, we, misc)
        assertEquals(6, found.size)

        val cleanGame = Json.parseToJsonElement(
            """{"skinLock":{"AiGirl":[{"Key":10,"Value":-1}]},"petUnlock":{"MuscleReindeer":false}}"""
        ).jsonObject
        val cleanWe = Json.parseToJsonElement("""{"weapons":{"weapon_300":{"UnlockedSkins":[]}}}""").jsonObject
        val cleanMisc = Json.parseToJsonElement("""{"unlockedKillEffectIds":[0,1,8]}""").jsonObject
        assertTrue(SoulKnightOwnershipProtection.detectProtectedItemsInSave(cleanGame, cleanWe, cleanMisc).isEmpty())
    }

    @Test
    fun presetsAndCloudSafetyRespectOwnershipProtection() {
        assertTrue(QuickModPlan.noIapSafeDefaults().skipProtectedOwnershipItems)
        assertTrue(QuickModPlan.cloudSafeDefaults().skipProtectedOwnershipItems)
        assertFalse(QuickModPlan.offlineDefaults().skipProtectedOwnershipItems)

        val noIapReport = QuickModPlan.noIapSafeDefaults().evaluateCloudSafety(AppLanguage.EN)
        assertFalse(noIapReport.hasHighRisk)
        assertTrue(noIapReport.protections.any { it.contains("8.9.0") })

        val cloudReport = QuickModPlan.cloudSafeDefaults().evaluateCloudSafety(AppLanguage.EN)
        assertFalse(cloudReport.hasHighRisk)
        assertTrue(cloudReport.protections.any { it.contains("8.9.0") })

        val offlineReport = QuickModPlan.offlineDefaults().evaluateCloudSafety(AppLanguage.EN)
        assertTrue(offlineReport.hasHighRisk)
        assertTrue(offlineReport.highRiskWarnings.any { it.contains("8.9.0") })
    }

    @Test
    fun prefsScopeSkipsProtectedSkinAndPetWhenUnchanged() {
        val before = Json.parseToJsonElement(
            """{"heroUnlock":{"AiGirl":true},"skinLock":{"AiGirl":[{"Key":1,"Value":2},{"Key":10,"Value":-1}]},"petUnlock":{"Cat":false,"MuscleReindeer":false}}"""
        ).jsonObject
        val after = Json.parseToJsonElement(
            """{"heroUnlock":{"AiGirl":true},"skinLock":{"AiGirl":[{"Key":1,"Value":1},{"Key":10,"Value":-1}]},"petUnlock":{"Cat":true,"MuscleReindeer":false}}"""
        ).jsonObject
        val xml = """<map><int name="123_c0_skin10" value="1"/><string name="123_p1_unlock">True</string></map>"""
        val nodes = SoulKnightFormatSyncer.parsePrefsNodes(xml.toByteArray())
        val plan = QuickModPlan.cloudSafeDefaults().copy(
            unlockHeroes = false, maxHeroLevels = false, unlockSkills = false,
            enableRebornCard = false, maxRoomObjects = false, editGems = false,
            unlockAllGameModes = false, unlockSkins = true, unlockPets = true,
            skipProtectedOwnershipItems = true
        )
        val updates = SoulKnightFormatSyncer.collectGameUpdates(after, listOf("123_"), nodes, GamePrefsScope.Quick(plan, before))
        assertEquals(setOf("123_c0_skin1", "123_p0_unlock"), updates.keys)
    }

    @Test
    fun gameCompatibilityDetectsVerifiedOlderAndNewerBuilds() {
        val verified = evaluateGameCompatibility("8.9.0", 80900L, "8.9.0", listOf(80900L))
        assertEquals(GameVersionCompatibility.VERIFIED, verified?.compatibility)

        val older = evaluateGameCompatibility("8.8.1", 80812L, "8.9.0", listOf(80900L))
        assertEquals(GameVersionCompatibility.OLDER, older?.compatibility)
        assertEquals(true, older?.isUnsupportedOlder)
        assertTrue(older?.summaryLabel(AppLanguage.EN)?.contains("Unsupported") == true)

        val newer = evaluateGameCompatibility("8.9.5", 80950L, "8.9.0", listOf(80900L))
        assertEquals(GameVersionCompatibility.NEWER_UNVERIFIED, newer?.compatibility)

        val semverNewer = evaluateGameCompatibility("9.0.0", 0L, "8.9.0", emptyList())
        assertEquals(GameVersionCompatibility.NEWER_UNVERIFIED, semverNewer?.compatibility)

        assertNull(evaluateGameCompatibility(null, null, "8.9.0", listOf(80900L)))
    }

    @Test
    fun presetImportValidationBlocksTypeMismatchAndSanitizesForbiddenMaterials() {
        val badType = ProfileRepository.validateAndPreviewPresetImport(
            base = presets,
            currentOverride = emptyMap(),
            rawJson = """{"materials_all":["not_an_object"]}""",
            lang = AppLanguage.EN
        )
        assertTrue(badType.isFailure)

        val badMythic = ProfileRepository.validateAndPreviewPresetImport(
            base = presets,
            currentOverride = emptyMap(),
            rawJson = """{"mythic_weapons_all":[{"id":28,"level":9}]}""",
            lang = AppLanguage.EN
        )
        assertTrue(badMythic.isFailure)

        val ok = ProfileRepository.validateAndPreviewPresetImport(
            base = presets,
            currentOverride = emptyMap(),
            rawJson = """{
                "materials_all": {
                    "material_wood": 500,
                    "material_fish": 999,
                    "material_activity_coin_talent3": 50,
                    "material_new_895": 100
                },
                "forge_weapons_all": {"weapon_999": 8}
            }""",
            lang = AppLanguage.EN
        ).getOrThrow()

        assertEquals(2, ok.validGroups)
        assertEquals(2, ok.addedEntries)
        assertEquals(1, ok.duplicateEntries)
        assertEquals(2, ok.skippedEntries)
        val cleanMats = ok.sanitizedPayload.getValue("materials_all").jsonObject
        assertFalse("material_fish" in cleanMats)
        assertFalse("material_activity_coin_talent3" in cleanMats)
        assertTrue("material_new_895" in cleanMats)
    }

    @Test
    fun sharedShardMatcherAcceptsAnonymizedNames() {
        assertEquals("item_data" to ".data.new", SoulKnightAdvancedTools.matchSharedShardFile("item_data_SHARED_.data.new"))
        assertEquals("setting" to ".data", SoulKnightAdvancedTools.matchSharedShardFile("setting_SHARED_.data"))
        assertNull(SoulKnightAdvancedTools.matchSharedShardFile("item_data_234612704_.data.new"))
    }

    @Test
    fun global890MigratedPidAccountIsParsedAndDetectedWithoutBreakingVnUid() {
        // 1. Shard filename matching for pid_main_<PlayerId>
        assertEquals(
            Triple("item_data", "pid_main_284477231", ".data"),
            SoulKnightQuickPatchEngine.matchUidShardFile("item_data_pid_main_284477231_.data")
        )
        assertEquals(
            Triple("weapon_evolution_data", "pid_main_284477231", ".data.new"),
            SoulKnightQuickPatchEngine.matchUidShardFile("weapon_evolution_data_pid_main_284477231_.data.new")
        )
        assertEquals(
            Triple("escape_season_data", "pid_main_284477231", ".data"),
            SoulKnightQuickPatchEngine.matchUidShardFile("escape_season_data_pid_main_284477231_.data")
        )
        assertEquals(
            Triple("item_data", "238382089", ".data.new"),
            SoulKnightQuickPatchEngine.matchUidShardFile("item_data_238382089_.data.new")
        )

        // 2. Global 8.9.0 migrated XML: SdkUserCacheV2 has Id=238382096 & PlayerId=284477231,
        //    playerprefs uses pid_main_284477231_* alongside legacy 238382096_*
        val globalXml = """
            <map>
                <string name="SdkUserCacheV2%231">%7B%22Id%22%3A238382096%2C%22PlayerId%22%3A284477231%7D</string>
                <string name="last_account_id">238382096</string>
                <string name="cloudSaveId">GPV2_238382096</string>
                <int name="238382096_gems" value="500000" />
                <int name="pid_main_284477231_gems" value="1000" />
                <string name="pid_main_284477231_c0_unlock">True</string>
                <string name="pid_main_284477231_cloudSaveId">GPV2_238382096</string>
                <int name="pid_main_284477231_has_item_data" value="1" />
            </map>
        """.trimIndent()
        val globalNodes = SoulKnightFormatSyncer.parsePrefsNodes(globalXml.toByteArray())
        assertEquals("pid_main_284477231", SoulKnightFormatSyncer.detectActiveAccountHint(globalNodes, "238382096"))
        val globalObserved = SoulKnightFormatSyncer.collectObservedUids(globalNodes, thinkingDataLoginId = "238382096")
        assertTrue("pid_main_284477231" in globalObserved)

        // 3. Fallback when SDK cache is absent: matches via pid_main_<id>_cloudSaveId
        val fallbackXml = """
            <map>
                <string name="cloudSaveId">GPV2_238382096</string>
                <string name="pid_main_284477231_cloudSaveId">GPV2_238382096</string>
                <int name="pid_main_284477231_gems" value="1000" />
            </map>
        """.trimIndent()
        val fallbackNodes = SoulKnightFormatSyncer.parsePrefsNodes(fallbackXml.toByteArray())
        assertEquals("pid_main_284477231", SoulKnightFormatSyncer.detectActiveAccountHint(fallbackNodes))

        // 4. Unmigrated VN 8.9.0 XML: SdkUserCacheV2 has PlayerId=284477223, but playerprefs has NO pid_* keys
        val vnXml = """
            <map>
                <string name="SdkUserCacheV2%231">%7B%22Id%22%3A238382089%2C%22PlayerId%22%3A284477223%7D</string>
                <string name="last_account_id">238382089</string>
                <string name="cloudSaveId">GP_VNM_238382089</string>
                <int name="238382089_gems" value="499650" />
                <string name="238382089_c0_unlock">True</string>
            </map>
        """.trimIndent()
        val vnNodes = SoulKnightFormatSyncer.parsePrefsNodes(vnXml.toByteArray())
        assertEquals("238382089", SoulKnightFormatSyncer.detectActiveAccountHint(vnNodes, "238382089"))

        // 5. Prefs sync + checkPrefsScope + QuickSelectionGuard all work cleanly for pid_main_284477231
        val gameBefore = Json.parseToJsonElement(
            """{"heroUnlock":{"Knight":true,"AiGirl":false},"skinLock":{"AiGirl":[{"Key":9,"Value":12000},{"Key":10,"Value":-19}]},"heroSkillUnlock":{"AiGirl":[{"Key":0,"Value":true},{"Key":1,"Value":false}]},"petUnlock":{"Cat":false,"MuscleReindeer":false},"gems":1000,"lastGems":1000,"varGems":0,"cumulativeGems":1500}"""
        ).jsonObject
        val gameAfter = Json.parseToJsonElement(
            """{"heroUnlock":{"Knight":true,"AiGirl":true},"skinLock":{"AiGirl":[{"Key":9,"Value":1},{"Key":10,"Value":-19}]},"heroSkillUnlock":{"AiGirl":[{"Key":0,"Value":true},{"Key":1,"Value":true}]},"petUnlock":{"Cat":true,"MuscleReindeer":false},"gems":500000,"lastGems":500000,"varGems":0,"cumulativeGems":500000}"""
        ).jsonObject
        val plan = QuickModPlan.cloudSafeDefaults()
        val updates = SoulKnightFormatSyncer.collectGameUpdates(
            source = gameAfter,
            targetPrefixes = listOf("pid_main_284477231_"),
            nodes = globalNodes,
            scope = GamePrefsScope.Quick(plan, gameBefore)
        )
        assertEquals("500000", updates["pid_main_284477231_gems"]?.newValue)
        assertEquals("True", updates["pid_main_284477231_c1_unlock"]?.newValue)
        assertEquals("1", updates["pid_main_284477231_c1_skin9"]?.newValue)
        assertFalse("pid_main_284477231_c1_skin10" in updates)
        assertEquals("1", updates["pid_main_284477231_c_AiGirl_skill_1_unlock"]?.newValue)
        assertEquals("True", updates["pid_main_284477231_p0_unlock"]?.newValue)
        assertFalse("pid_main_284477231_p1_unlock" in updates)

        val patchedXml = SoulKnightFormatSyncer.applySurgicalXmlPatches(globalXml, updates)
        checkPrefsScope("pid_main_284477231", globalXml.toByteArray(), patchedXml.toByteArray())

        val guard = QuickSelectionGuard(plan, "pid_main_284477231", listOf("Knight", "AiGirl"), null)
        for ((k, op) in updates) {
            assertTrue("Guard rejected $k", guard.permits(ValueChange(k, null, op.newValue), created = false))
        }
    }
}
