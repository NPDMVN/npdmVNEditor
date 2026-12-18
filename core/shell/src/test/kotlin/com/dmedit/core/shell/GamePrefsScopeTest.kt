package com.dmedit.core.shell

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class GamePrefsScopeTest {
    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject
    private val original = obj("""{
        "heroUnlock":{"A":false,"B":false}, "heroLevel":{"A":1,"B":2},
        "petUnlock":{"cat":false,"dog":false}, "rebornCard":false,
        "roomObjectLevel":{"Chest":1,"Safe":2}, "gems":99,"fishChip":500,
        "skinLock":{"B":[{"Key":3,"Value":2},{"Key":4,"Value":-7}]},
        "heroSkillUnlock":{"B":[{"Key":1,"Value":false},{"Key":2,"Value":false}]}
    }""")
    private val xml = """<map>
        <int name="123_furniture_fish_chips" value="5"/>
        <int name="123_gems" value="77"/>
        <int name="123_c0_level" value="7"/>
        <int name="123_c1_level" value="6"/>
        <int name="123_c1_skin4" value="1"/>
        <int name="123_c_B_skill_1_unlock" value="1"/>
        <int name="123_p0_unlock" value="1"/>
        <int name="123_furniture_chest" value="5"/>
        <int name="456_c1_level" value="4"/>
    </map>"""
    private val nodes = SoulKnightFormatSyncer.parsePrefsNodes(xml.toByteArray())
    private fun updates(after: JsonObject, scope: GamePrefsScope) =
        SoulKnightFormatSyncer.collectGameUpdates(after, listOf("123_"), nodes, scope).mapValues { it.value.newValue }
    private val disabled = QuickModPlan(
        unlockHeroes = false, maxHeroLevels = false, unlockSkins = false, unlockSkills = false,
        unlockPets = false, enableRebornCard = false, maxRoomObjects = false, editGems = false,
        editSeasonCoins = false, fullMaterials = false, fullSeeds = false, fullTickets = false,
        fullBlueprints = false, unlockGardenAndMoto = false, fullMythicWeapons = false, fullJewelry = false,
        fullWeaponEvolutions = false, unlockAllForgeWeapons = false, fullSeasonChipsAndSkills = false,
        fullMonsterRise = false, fullKillEffects = false, unlockAllGameModes = false,
        unlockEscapeMapsAndBase = false, unlockEscapeCraftBlueprints = false
    )

    @Test fun repairCorrectsXmlAloneWithoutTouchingOtherAccountOrFish() {
        val game = JsonObject(original + obj("""{"lastGems":99,"varGems":0,"cumulativeGems":129}"""))
        val scope = GamePrefsScope.Repair(game)
        val stale = SoulKnightFormatSyncer.parsePrefsNodes("""<map>
            <int name="123_gems" value="77"/><int name="123_var_gems" value="8"/>
            <int name="123_last_gems" value="22"/><int name="123_cumulative_gems" value="1200"/>
            <int name="456_gems" value="54"/><int name="123_furniture_fish_chips" value="5"/>
        </map>""".toByteArray())
        val changes = SoulKnightFormatSyncer.collectGameUpdates(game, listOf("123_"), stale, scope)
        assertEquals(mapOf("123_gems" to "99", "123_last_gems" to "99", "123_var_gems" to "0"),
            changes.mapValues { it.value.newValue })
    }

    @Test fun repairIncludesOnlyClampedHeroesAndGems() {
        val before = JsonObject(original + obj("""{"lastGems":2,"heroLevel":{"A":1,"B":9}}"""))
        val after = JsonObject(before + obj("""{"lastGems":99,"heroLevel":{"A":1,"B":7}}"""))
        assertEquals(mapOf("123_c1_level" to "7", "123_gems" to "99", "123_last_gems" to "99",
            "123_cumulative_gems" to "99"), updates(after, GamePrefsScope.Repair(before)))
    }

    @Test fun offlineDefaultsCoverEveryOptionExceptFish() {
        val plan = QuickModPlan.offlineDefaults()
        assertFalse(plan.hasMissingCurrency)
        assertFalse(plan.editFishChips)
        assertEquals(26, plan.selectedCount)
        assertEquals(listOf(500000L, 100000L, 500000L),
            listOf(plan.gemsValue, plan.seasonCoinsValue, plan.escapeMoneyValue))
        assertEquals(listOf(500, 99, 99), listOf(plan.materialQty, plan.seedQty, plan.ticketQty))
    }

    @Test fun manualCardChangeCannotCopyStaleCurrencyOrUnrelatedGameplayValues() {
        val scope = GamePrefsScope.Changed(original)
        val after = JsonObject(original + ("rebornCard" to JsonPrimitive(true)))
        assertEquals(mapOf("123_reborn_card" to "1"), updates(after, scope))
        assertTrue(updates(original, scope).isEmpty())
        val explicit = JsonObject(original + ("fishChip" to JsonPrimitive(0)))
        assertEquals(mapOf("123_furniture_fish_chips" to "0"), updates(explicit, scope))
        assertEquals("500", updates(original, GamePrefsScope.Restore)["123_furniture_fish_chips"])
    }

    @Test fun manualPairsUseStableIdsAndOriginalPetIndices() {
        val after = JsonObject(original + obj("""{
            "heroSkillUnlock":{"B":[{"Key":2,"Value":true},{"Key":1,"Value":false}]},
            "petUnlock":{"cat":false,"dog":true},
            "roomObjectLevel":{"Chest":1,"Safe":5}
        }"""))
        assertEquals(mapOf("123_c_B_skill_2_unlock" to "1", "123_p1_unlock" to "True",
            "123_furniture_safe_level" to "5"), updates(after, GamePrefsScope.Changed(original)))
    }

    @Test fun quickGemsAndSelectedHeroStayInScopeEvenWithStaleXml() {
        val gems = ShardPatch(original.toString())
        val gemsOnly = disabled.copy(editGems = true)
        gems.applyGameCurrencies(gemsOnly)
        assertEquals(setOf("123_gems", "123_last_gems", "123_cumulative_gems"),
            updates(gems.result(), GamePrefsScope.Quick(gemsOnly, original)).keys)
        val plan = disabled.copy(maxHeroLevels = true, selectedHeroes = setOf("B"))
        val after = JsonObject(original + obj("""{"heroLevel":{"A":1,"B":7}}"""))
        assertEquals(mapOf("123_c1_level" to "7"), updates(after, GamePrefsScope.Quick(plan, original)))
    }

    @Test fun noIapSkipsUnchangedRestrictedSkinsInXml() {
        val plan = disabled.copy(unlockSkins = true, gemSkinsOnly = true)
        val after = JsonObject(original + obj("""{"skinLock":{"B":[{"Key":3,"Value":1},{"Key":4,"Value":-7}]}}"""))
        assertEquals(mapOf("123_c1_skin3" to "1"), updates(after, GamePrefsScope.Quick(plan, original)))
    }

    @Test fun fishOnlyNeedsTheSelectedInventoryAndNeverChangesPreferences() {
        val plan = disabled.copy(editFishChips = true, fishChipsValue = 500)
        val target = QuickModScanResult(selectedUid = "123", targets = QuickModTargets(itemFile = "item_data_123_.data"))
        assertEquals(1, plan.selectedCount)
        assertTrue(plan.touchesItemData)
        assertFalse(plan.touchesGameData)
        assertFalse(plan.needsPrefs(target))
        assertEquals(listOf("item_data" to "item_data_123_.data"), plan.requestedFiles(target))
        assertTrue(updates(original, GamePrefsScope.Quick(plan, original)).isEmpty())
    }

    @Test fun modesDoNotRequestMonsterOrInventoryFilesAndGuardRejectsUnselectedFields() {
        val modes = disabled.copy(unlockAllGameModes = true)
        assertEquals(1, modes.selectedCount)
        assertFalse(modes.touchesItemData)
        assertFalse(modes.touchesMonsriseData)
        val guard = QuickSelectionGuard(modes, "123", listOf("A", "B"), null)
        for (field in listOf("$.materials.material_ticket_bossrush", "$.specialTickets.hopper_ticket",
                "$.got_bossrush_ticket", "$.roomObjectLevel.Book", "$.unlockedContents[1]", "$.money",
                "123_furniture_chest", "123_has_monsrise_data", "456_game_times", "123_c1_level")) {
            assertFalse(field, guard.permits(ValueChange(field, "0", "1"), false))
        }
        assertTrue(guard.permits(ValueChange("123_game_times", "0", "15"), false))
        val hero = QuickSelectionGuard(disabled.copy(maxHeroLevels = true, selectedHeroes = setOf("B")),
            "123", listOf("A", "B"), null)
        assertFalse(hero.permits(ValueChange("123_c0_level", "6", "7"), false))
        assertTrue(hero.permits(ValueChange("123_c1_level", "6", "7"), false))
    }

    @Test fun modesMirrorActualCertificateAndRepairOldXmlWithoutInventingOne() {
        val modes = disabled.copy(unlockAllGameModes = true)
        val scope = GamePrefsScope.Quick(modes, original)
        val key = "123_normal_certificate_0"
        val after = obj("""{"normalModePassCertificates":[{"gameMode":"Normal","difficulty":"Tier0",
            "isBadass":false,"characterIdx":7,"weaponNames":["test + 1"]}]}""")
        assertFalse(key in updates(original, scope))
        assertFalse(key in updates(after, GamePrefsScope.Quick(disabled, original)))
        val encoded = updates(after, scope).getValue(key)
        val actual = obj(java.net.URLDecoder.decode(encoded, "UTF-8"))
        assertEquals(obj("""{"gameMode":0,"difficulty":0,"isBadass":false,"characterIdx":7,
            "weaponNames":["test + 1"]}"""), actual)
        val wrong = """<map><string name="$key">%7B%22difficulty%22%3A3%7D</string></map>"""
        fun mirror(xml: String) = SoulKnightFormatSyncer.collectGameUpdates(
            after, listOf("123_"), SoulKnightFormatSyncer.parsePrefsNodes(xml.toByteArray()), scope)
        val corrected = SoulKnightFormatSyncer.applySurgicalXmlPatches(wrong, mirror(wrong))
        assertTrue(corrected.contains(encoded))
        assertTrue(mirror(corrected).isEmpty())
        assertNull(normalCertificateForPrefs(obj("""{"gameMode":"Normal","difficulty":"Tier9"}""")))
    }

    @Test fun modeStatisticsCannotLeakIntoOtherSelections() {
        for (field in listOf("$.event2Count.room_unlock_badass", "$.StatisticsData.LevelGameStatisticData",
                "$.recordedEvents[1]", "$.passInfo.pass_bossrush_level")) {
            val edit = ValueChange(field, "0", "1")
            assertFalse(QuickSelectionGuard(disabled.copy(unlockAllForgeWeapons = true), "123", emptyList(), null)
                .permits(edit, false))
            assertTrue(QuickSelectionGuard(disabled.copy(unlockAllGameModes = true), "123", emptyList(), null)
                .permits(edit, false))
        }
    }

    @Test fun materialQuantityNeverLeaksIntoTicketsAndExistingCountsAreNotReduced() {
        val preset = obj("""{"material_ticket":500,"material_ticket_bossrush":500,"material_wood":500}""")
        val items = ShardPatch("""{"materials":{"material_ticket_bossrush":120}}""")
        val plan = disabled.copy(fullMaterials = true, materialQty = 500, ticketQty = 50)
        items.applyMaterials(plan, preset)
        items.applyTicketMaterials(plan, preset)
        assertEquals(obj("""{"material_ticket_bossrush":120,"material_wood":500}"""), items.result()["materials"])
        assertFalse("got_bossrush_ticket" in items.result())
        items.applyTicketMaterials(plan.copy(fullTickets = true), preset)
        assertEquals(obj("""{"material_ticket":50,"material_ticket_bossrush":120,"material_wood":500}"""),
            items.result()["materials"])
    }
}
