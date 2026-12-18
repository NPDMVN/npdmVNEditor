package com.dmedit.core.shell

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class QuickResourcesTest {
    private val cloud = QuickModPlan.cloudSafeDefaults()
    private val legacyMaterials = Json.parseToJsonElement(
        """{"material_fish":500,"material_wood":500,"material_iron":500,"material_tape_rock":1}"""
    ).jsonObject
    private val gamePath = "game_123_.data"
    private val itemPath = "item_data_123_.data.new"
    private val prefsPath = "playerprefs.xml"
    private val scan = QuickModScanResult(
        selectedUid = "123", targets = QuickModTargets(gameFile = gamePath, itemFile = itemPath, prefsFile = prefsPath)
    )
    private val xml = """<map>
        <int name="123_furniture_fish_chips" value="5" />
        <int name="456_furniture_fish_chips" value="7" />
        <int name="123_gems" value="20" />
        <int name="123_var_gems" value="9" />
        <int name="123_cumulative_gems" value="900000" />
    </map>"""

    private fun mirror(plan: QuickModPlan, game: JsonObject, source: String = xml): String {
        val nodes = SoulKnightFormatSyncer.parsePrefsNodes(source.toByteArray())
        val updates = SoulKnightFormatSyncer.collectGameUpdates(
            game, listOf("123_"), nodes, GamePrefsScope.Quick(plan, game)
        )
        return SoulKnightFormatSyncer.applySurgicalXmlPatches(source, updates)
    }

    @Test fun vnCloudWithExplicit500EditsInventoryEvenWhenBothLegacyFieldsAlreadySay500() = runTest {
        val plan = cloud.copy(editFishChips = true, fishChipsValue = 500, materialQty = 999)
        val game = ShardPatch("""{"fishChip":500,"gems":500000}""")
        val source = """<map>
            <string name="last_account_id">VNM_123</string>
            <int name="123_furniture_fish_chips" value="500" />
            <int name="456_furniture_fish_chips" value="0" />
        </map>"""
        val uid = SoulKnightFormatSyncer.detectActiveAccountHint(SoulKnightFormatSyncer.parsePrefsNodes(source.toByteArray()))
        assertEquals("123", uid)
        game.applyGameCurrencies(plan)
        assertEquals(JsonPrimitive(500), game.result()["fishChip"])
        val prefs = prefsValues(mirror(plan, game.result(), source).toByteArray())
        assertEquals("500", prefs["123_furniture_fish_chips"]?.second)
        assertEquals("0", prefs["456_furniture_fish_chips"]?.second)
        for (suffix in listOf(".data", ".data.new", ".data.rij")) {
            val path = "item_data_123_$suffix"
            val target = scan.copy(packageName = "com.ChillyRoom.DungeonShooter.vn", detectedActiveUid = "123",
                targets = scan.targets.copy(itemFile = path))
            val item = ShardPatch("""{"cumulativeFishCount":0,"materials":{"material_wood":999}}""")
            assertEquals(0L, item.original.inventoryFishChips())
            item.applyMaterials(plan, JsonObject(mapOf("material_fish" to JsonPrimitive(999))))
            val draft = SaveDraft(target) { item.original.toString().toByteArray() }
            draft.putJson(path, item.result().toString().toByteArray(), item.original, item.result())
            val preview = QuickPreview(draft, plan, emptyList())
            assertEquals(500L, preview.fishChipsTarget)
            assertEquals(listOf(ValueChange("$.materials.material_fish", null, "500")), preview.files.single().changes)
            assertEquals(500L, Json.parseToJsonElement(draft.read(path).decodeToString()).jsonObject.inventoryFishChips())
        }
    }

    @Test fun rescanDistinguishesZeroFromUnreadableInventory() {
        assertNull(ShardPatch("""{"fishChip":500}""").original.inventoryFishChips())
        assertNull(ShardPatch("""{"materials":{"material_fish":"invalid"}}""").original.inventoryFishChips())
        assertEquals(0L, ShardPatch("""{"materials":{}}""").original.inventoryFishChips())
        assertEquals(0L, ShardPatch("""{"materials":{"material_fish":0}}""").original.inventoryFishChips())
        assertThrows(IllegalStateException::class.java) {
            ShardPatch("""{"materials":[]}""").applyMaterials(cloud.copy(editFishChips = true), null)
        }
    }

    @Test fun guestGemKeysDoNotAppearAsAccounts() {
        val source = """<map>
            <int name="LOCALlast_gems" value="0" />
            <int name="last_gems" value="0" />
            <int name="var_gems" value="0" />
            <int name="cumulative_gems" value="0" />
            <int name="123_last_gems" value="1000" />
            <int name="456_gems" value="200" />
        </map>"""
        val nodes = SoulKnightFormatSyncer.parsePrefsNodes(source.toByteArray())
        assertEquals(listOf("123", "456"), SoulKnightFormatSyncer.collectObservedUids(nodes))
    }

    @Test fun cloudKeepsAllFishValuesEvenWhenFilesDisagree() = runTest {
        val game = ShardPatch("""{"fishChip":500,"gems":20}""")
        val item = ShardPatch("""{"materials":{"material_fish":8,"material_iron":950}}""")
        val draft = SaveDraft(scan) { path ->
            when (path) {
                gamePath -> game.original.toString()
                itemPath -> item.original.toString()
                else -> xml
            }.toByteArray()
        }
        assertFalse(cloud.editFishChips)
        assertEquals(50L, cloud.fishChipsValue)
        game.applyGameCurrencies(cloud)
        item.applyMaterials(cloud, legacyMaterials)
        val output = mirror(cloud, game.result())
        val prefs = prefsValues(output.toByteArray())
        assertEquals(JsonPrimitive(500), game.result()["fishChip"])
        assertEquals("5", prefs["123_furniture_fish_chips"]?.second)
        assertEquals("7", prefs["456_furniture_fish_chips"]?.second)
        assertEquals("500000", prefs["123_gems"]?.second)
        assertEquals("900000", prefs["123_cumulative_gems"]?.second)
        assertEquals("0", prefs["123_var_gems"]?.second)
        val materials = item.result().getValue("materials").jsonObject
        assertEquals(JsonPrimitive(8), materials["material_fish"])
        assertEquals(JsonPrimitive(500), materials["material_wood"])
        assertEquals(JsonPrimitive(950), materials["material_iron"])
        assertEquals(JsonPrimitive(1), materials["material_tape_rock"])
        for ((path, patch) in listOf(gamePath to game, itemPath to item)) {
            draft.putJson(path, patch.result().toString().toByteArray(), patch.original, patch.result())
        }
        draft.put(prefsPath, output.toByteArray())
        val preview = QuickPreview(draft, cloud, emptyList())
        assertNull(preview.fishChipsTarget)
        assertEquals(3, preview.files.size)
        assertFalse(preview.files.any { file -> file.changes.any { "fish" in it.field } })
    }

    @Test fun presetsNeverCreateMissingFishKeys() {
        for (plan in listOf(QuickModPlan.noIapSafeDefaults(), cloud, QuickModPlan().copy(materialQty = 999))) {
            val item = ShardPatch("{}")
            item.applyMaterials(plan, legacyMaterials)
            val materials = item.result().getValue("materials").jsonObject
            assertFalse("material_fish" in materials)
            assertEquals(JsonPrimitive(plan.materialQty), materials["material_wood"])
            val game = ShardPatch("{}")
            game.applyGameCurrencies(plan)
            assertFalse("fishChip" in game.result())
            assertFalse("fish_chips" in mirror(plan, JsonObject(mapOf("fishChip" to JsonPrimitive(500))), "<map></map>"))
        }
    }

    @Test fun changingMaterialsOrDisablingAgainDoesNotLeakPreviousInput() {
        val plan = cloud.copy(editFishChips = true, fishChipsValue = 999).copy(editFishChips = false, editGems = false)
        val game = ShardPatch("""{"fishChip":15,"gems":200}""")
        game.applyGameCurrencies(plan)
        assertEquals(game.original, game.result())
        assertEquals(xml, mirror(plan, game.result()))
        val item = ShardPatch("{}")
        item.applyMaterials(plan, JsonObject(mapOf("material_fish" to JsonPrimitive(500))))
        assertEquals(item.original, item.result())
    }

    @Test fun explicitValueIsIndependentOfTheMaterialQuantityAndOtherAccounts() = runTest {
        val plan = cloud.copy(editFishChips = true, editGems = false, materialQty = 999)
        val game = ShardPatch("""{"fishChip":500,"gems":9999}""")
        game.applyGameCurrencies(plan)
        assertEquals(game.original, game.result())
        assertEquals(xml, mirror(plan, game.result()))
        val item = ShardPatch("""{"materials":{"material_fish":123}}""")
        item.applyMaterials(plan, legacyMaterials)
        assertEquals(50L, item.result().inventoryFishChips())
        assertEquals(JsonPrimitive(999), item.result()["materials"]!!.jsonObject["material_wood"])
        val draft = SaveDraft(scan) { item.original.toString().toByteArray() }
        draft.putJson(itemPath, item.result().toString().toByteArray(), item.original, item.result())
        assertEquals(50L, QuickPreview(draft, plan, emptyList()).fishChipsTarget)
        val noItems = scan.copy(targets = scan.targets.copy(itemFile = null))
        assertNull(QuickPreview(SaveDraft(noItems) { null }, plan, emptyList()).fishChipsTarget)
        assertTrue(plan.skippedGroups(noItems, AppLanguage.VI).any { "Cá khô" in it && "item_data" in it })
    }

    @Test fun explicitZeroIsIndependentOfAllMaterialPresets() {
        val item = ShardPatch("""{"materials":{"material_fish":12,"material_wood":42}}""")
        item.applyMaterials(cloud.copy(editFishChips = true, fishChipsValue = 0, fullMaterials = false), null)
        assertEquals(0L, item.result().inventoryFishChips())
        assertEquals(JsonPrimitive(42), item.result()["materials"]!!.jsonObject["material_wood"])
    }

    @Test fun evenTheRequestedValueIsBlockedInTheWrongFile() = runTest {
        val plan = cloud.copy(editFishChips = true, fishChipsValue = 500)
        for (json in listOf("""{"fishChip":500}""", """{"materials":{"material_fish":500}}""", """{"cumulativeFishCount":500}""")) {
            val wrong = SaveDraft(scan) { "{}".toByteArray() }
            wrong.putJson(gamePath, json.toByteArray(), "{}", json)
            assertThrows(IllegalStateException::class.java) { QuickPreview(wrong, plan, emptyList()) }
        }
        val wrong = SaveDraft(scan) { xml.toByteArray() }
        wrong.put(prefsPath, xml.replace("""value="5" """, """value="500" """).toByteArray())
        assertThrows(IllegalStateException::class.java) { QuickPreview(wrong, plan, emptyList()) }
        Unit
    }

    @Test fun blocksAnUnexpectedFishChangeBeforeConfirmation() = runTest {
        val game = SaveDraft(scan) { "{}".toByteArray() }
        game.putJson(gamePath, byteArrayOf(1), "{}", """{"fishChip":500}""")
        val items = SaveDraft(scan) { "{}".toByteArray() }
        items.putJson(itemPath, byteArrayOf(2), "{}", """{"materials":{"material_fish":500}}""")
        val prefs = SaveDraft(scan) { xml.toByteArray() }
        prefs.put(prefsPath, xml.replace("value=\"5\"", "value=\"500\"").toByteArray())
        for (draft in listOf(game, items, prefs)) {
            for (plan in listOf(cloud, cloud.copy(editFishChips = true, fishChipsValue = 50))) {
                assertThrows(IllegalStateException::class.java) { QuickPreview(draft, plan, emptyList()) }
            }
        }
        val other = SaveDraft(scan) { xml.toByteArray() }
        other.put(prefsPath, xml.replace("value=\"7\"", "value=\"50\"").toByteArray())
        assertThrows(IllegalStateException::class.java) {
            QuickPreview(other, cloud.copy(editFishChips = true), emptyList())
        }
        Unit
    }
}
