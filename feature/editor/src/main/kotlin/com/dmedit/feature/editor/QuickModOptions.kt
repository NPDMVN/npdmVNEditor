package com.dmedit.feature.editor

import androidx.compose.runtime.Immutable
import com.dmedit.core.shell.FISH_CHIPS_ITEM
import com.dmedit.core.shell.QuickModPlan
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal fun Map<String, JsonElement>.withoutFishChips() =
    filterKeys { !it.equals(FISH_CHIPS_ITEM, ignoreCase = true) }

internal fun batchMaterials(materials: JsonObject, value: JsonElement) =
    JsonObject(materials.mapValues { (key, old) -> if (key.equals(FISH_CHIPS_ITEM, true)) old else value })

internal fun parseCurrencyInput(raw: String, maximum: Long): Long? {
    val digits = raw.filter { it.isDigit() }
    if (digits.isEmpty()) return null
    return (digits.toLongOrNull() ?: maximum).coerceIn(0L, maximum)
}

@Immutable
internal data class HeroesAndRoomOptions(
    val unlockHeroes: Boolean,
    val maxHeroLevels: Boolean,
    val heroLevelTarget: Int,
    val unlockSkins: Boolean,
    val skipRestrictedSkins: Boolean,
    val gemSkinsOnly: Boolean,
    val selectedHeroes: Set<String>,
    val unlockSkills: Boolean,
    val unlockPets: Boolean,
    val enableRebornCard: Boolean,
    val maxRoomObjects: Boolean,
    val skipProtectedOwnershipItems: Boolean
)

internal fun QuickModPlan.heroesAndRoomOptions() = HeroesAndRoomOptions(
    unlockHeroes, maxHeroLevels, heroLevelTarget, unlockSkins, skipRestrictedSkins, gemSkinsOnly, selectedHeroes, unlockSkills, unlockPets, enableRebornCard, maxRoomObjects, skipProtectedOwnershipItems
)

@Immutable
internal data class CurrenciesOptions(
    val editGems: Boolean,
    val gemsValue: Long?,
    val editFishChips: Boolean,
    val fishChipsValue: Long?,
    val editSeasonCoins: Boolean,
    val seasonCoinsValue: Long?,
    val editEscapeMoney: Boolean,
    val escapeMoneyValue: Long?
)

internal fun QuickModPlan.currenciesOptions() = CurrenciesOptions(
    editGems, gemsValue, editFishChips, fishChipsValue, editSeasonCoins, seasonCoinsValue, editEscapeMoney, escapeMoneyValue
)

@Immutable
internal data class InventoryAndGearOptions(
    val fullMaterials: Boolean,
    val materialQty: Int,
    val fullSeeds: Boolean,
    val seedQty: Int,
    val fullBlueprints: Boolean,
    val fullTickets: Boolean,
    val ticketQty: Int,
    val unlockGardenAndMoto: Boolean,
    val fullMythicWeapons: Boolean,
    val fullJewelry: Boolean
)

internal fun QuickModPlan.inventoryAndGearOptions() = InventoryAndGearOptions(
    fullMaterials, materialQty, fullSeeds, seedQty, fullBlueprints, fullTickets, ticketQty, unlockGardenAndMoto, fullMythicWeapons, fullJewelry
)

@Immutable
internal data class WeaponsAndModesOptions(
    val fullWeaponEvolutions: Boolean,
    val unlockAllForgeWeapons: Boolean,
    val fullSeasonChipsAndSkills: Boolean,
    val expandEscapeStorage: Boolean,
    val fullMonsterRise: Boolean,
    val fullKillEffects: Boolean,
    val unlockAllGameModes: Boolean,
    val unlockEscapeMapsAndBase: Boolean,
    val unlockEscapeCraftBlueprints: Boolean,
    val autoCreateMissingModeFiles: Boolean,
    val skipProtectedOwnershipItems: Boolean
)

internal fun QuickModPlan.weaponsAndModesOptions() = WeaponsAndModesOptions(
    fullWeaponEvolutions, unlockAllForgeWeapons, fullSeasonChipsAndSkills, expandEscapeStorage, fullMonsterRise, fullKillEffects, unlockAllGameModes, unlockEscapeMapsAndBase, unlockEscapeCraftBlueprints, autoCreateMissingModeFiles, skipProtectedOwnershipItems
)
