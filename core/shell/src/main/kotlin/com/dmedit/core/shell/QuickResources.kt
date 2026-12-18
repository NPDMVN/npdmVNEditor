package com.dmedit.core.shell

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

const val FISH_CHIPS_ITEM = "material_fish"
internal const val FISH_CHIPS_PATH = "$.materials.$FISH_CHIPS_ITEM"

/** An empty inventory omits the entry. An unreadable inventory has no known balance. */
internal fun JsonObject.inventoryFishChips(): Long? {
    val materials = this["materials"] as? JsonObject ?: return null
    val value = materials[FISH_CHIPS_ITEM] ?: return 0L
    return (value as? JsonPrimitive)?.longOrNull
}

internal val QuickModPlan.fishChipsTarget: Long?
    get() = if (editFishChips) checkNotNull(fishChipsValue).coerceIn(0L, SoulKnightQuickPatchEngine.MAX_FISH_CHIPS) else null

internal fun ShardPatch.applyGameCurrencies(plan: QuickModPlan) {
    if (plan.editGems) {
        val gems = checkNotNull(plan.gemsValue).coerceIn(0L, SoulKnightQuickPatchEngine.MAX_GEMS)
        val total = (original["cumulativeGems"] as? JsonPrimitive)?.longOrNull ?: 0L
        set("$.gems", JsonPrimitive(gems))
        set("$.lastGems", JsonPrimitive(gems))
        set("$.varGems", JsonPrimitive(0))
        set("$.cumulativeGems", JsonPrimitive(maxOf(total, gems)))
    }
}

// Both ticket IDs are stored under materials, even in older preset packs.
internal val ticketMaterials = setOf("material_ticket", "material_ticket_bossrush")
internal fun isBulkMaterial(key: String) =
    !key.equals(FISH_CHIPS_ITEM, ignoreCase = true) && key.lowercase() !in ticketMaterials

internal fun ShardPatch.applyTicketMaterials(plan: QuickModPlan, preset: JsonObject?) {
    if (!plan.fullTickets || preset == null) return
    val current = original["materials"] as? JsonObject
    val qty = plan.ticketQty.coerceIn(1, 99_999)
    val targets = ticketMaterials.filter { it in preset }.associateWith { key ->
        val previous = (current?.get(key) as? JsonPrimitive)?.intOrNull ?: 0
        JsonPrimitive(maxOf(previous, qty))
    }
    if (targets.isNotEmpty()) merge("$.materials", JsonObject(targets), overwriteExisting = true)
    if ("material_ticket_bossrush" in targets) set("$.got_bossrush_ticket", JsonPrimitive(true))
}

internal fun ShardPatch.applyMaterials(plan: QuickModPlan, preset: JsonObject?) {
    // This is an explicit currency edit, independent of the bulk materials switch and preset.
    plan.fishChipsTarget?.let { target ->
        check("materials" !in original || original["materials"] is JsonObject) {
            bi("Không đọc được kho nguyên liệu.", "Cannot read the materials inventory.")
        }
        set(FISH_CHIPS_PATH, JsonPrimitive(target))
    }
    if (!plan.fullMaterials || preset == null) return
    val materials = original["materials"] as? JsonObject
    val qty = plan.materialQty.coerceIn(1, 999_999)
    val scaled = preset.filterKeys(::isBulkMaterial).mapValues { (key, _) ->
        val current = (materials?.get(key) as? JsonPrimitive)?.intOrNull ?: 0
        val target = when {
            key.startsWith("material_tape_") || key.startsWith("material_zongzi_leaf_") -> 1
            key.startsWith("material_c") || key.startsWith("material_skill_") ||
                key.startsWith("material_skin_fragment_") || key.startsWith("material_mech_fragment_") -> 20
            key == "material_jewelry_fragment" -> minOf(qty, 99)
            else -> qty
        }
        JsonPrimitive(maxOf(current, target))
    }
    if (scaled.isNotEmpty()) merge("$.materials", JsonObject(scaled), overwriteExisting = true)
}
