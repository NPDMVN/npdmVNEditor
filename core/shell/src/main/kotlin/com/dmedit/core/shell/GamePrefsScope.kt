package com.dmedit.core.shell

import kotlinx.serialization.json.*

/** Callers must choose a scope. Only restore/transfer mirrors a complete account. */
internal sealed interface GamePrefsScope {
    data class Quick(val plan: QuickModPlan, val before: JsonObject) : GamePrefsScope
    data class Changed(val before: JsonObject) : GamePrefsScope
    data class Repair(val before: JsonObject) : GamePrefsScope
    data object Restore : GamePrefsScope

    fun select(after: JsonObject): JsonObject = when (this) {
        Restore -> after
        is Changed -> changedFields(before, after)
        is Repair -> buildJsonObject {
            // XML can be stale even when every JSON amount is already correct.
            for (key in listOf("gems", "lastGems", "varGems", "cumulativeGems")) {
                after[key]?.let { put(key, it) }
            }
            changedFields(before, after)["heroLevel"]?.let { put("heroLevel", it) }
        }
        is Quick -> quickFields(plan, before, after)
    }
}

private fun quickFields(plan: QuickModPlan, before: JsonObject, after: JsonObject) = buildJsonObject {
    fun include(vararg names: String) {
        for (name in names) after[name]?.let { put(name, it) }
    }
    fun heroes(field: String) {
        val group = after[field] as? JsonObject ?: return
        val selected = plan.selectedHeroes
        val entries = if (selected.isEmpty()) group else JsonObject(group.filterKeys { it in selected })
        if (field == "skinLock" && (plan.gemSkinsOnly || plan.skipRestrictedSkins || plan.skipProtectedOwnershipItems)) {
            // Restricted, non-gem, and 8.9.0 ownership-protected skins skipped by JSON patch stay untouched in XML.
            put(field, changedPairs(before[field] as? JsonObject, entries))
        } else put(field, entries)
    }
    if (plan.unlockHeroes) heroes("heroUnlock")
    if (plan.maxHeroLevels) heroes("heroLevel")
    if (plan.unlockSkins) heroes("skinLock")
    if (plan.unlockSkills) heroes("heroSkillUnlock")
    if (plan.unlockPets) {
        if (plan.skipProtectedOwnershipItems) {
            val beforePets = before["petUnlock"] as? JsonObject
            val afterPets = after["petUnlock"] as? JsonObject
            if (afterPets != null) {
                put("petUnlock", JsonObject(afterPets.filter { (k, v) -> beforePets?.get(k) != v }))
            }
        } else include("petUnlock")
    }
    if (plan.enableRebornCard) include("rebornCard")
    if (plan.maxRoomObjects) include("roomObjectLevel")
    if (plan.editGems) include("gems", "lastGems", "cumulativeGems")
    if (plan.unlockAllGameModes) include("hasTutorial", "firstInRoom", "totalIndex", "normalModePassCertificates")
}

private fun changedFields(before: JsonObject, after: JsonObject) = buildJsonObject {
    for ((key, value) in after) {
        if (before[key] == value) continue
        val old = before[key] as? JsonObject
        when {
            value !is JsonObject -> put(key, value)
            key == "skinLock" || key == "heroSkillUnlock" -> put(key, changedPairs(old, value))
            else -> put(key, JsonObject(value.filter { (name, item) -> old?.get(name) != item }))
        }
    }
}

// Pair arrays can be reordered by the manual editor. Match their game IDs, not their offsets.
private fun changedPairs(before: JsonObject?, after: JsonObject) = buildJsonObject {
    for ((hero, raw) in after) {
        val entries = raw as? JsonArray ?: continue
        val previous = (before?.get(hero) as? JsonArray).orEmpty()
            .filterIsInstance<JsonObject>().associate { it["Key"] to it["Value"] }
        val changed = entries.filterIsInstance<JsonObject>().filter { previous[it["Key"]] != it["Value"] }
        if (changed.isNotEmpty()) put(hero, JsonArray(changed))
    }
}
