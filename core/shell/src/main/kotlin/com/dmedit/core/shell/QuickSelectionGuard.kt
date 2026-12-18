package com.dmedit.core.shell

/** Independent check on the combined JSON/XML diff before it can be confirmed. */
internal class QuickSelectionGuard(
    private val plan: QuickModPlan,
    uid: String,
    private val heroOrder: List<String>,
    private val fishTarget: Long?
) {
    private val prefix = if (uid.isBlank()) "" else "${uid}_"
    private val local = uid.equals("LOCAL", ignoreCase = true)

    fun permits(change: ValueChange, created: Boolean): Boolean = with(plan) {
        val path = change.field
        if (!path.startsWith("$.")) return permitsPreference(path, change.after)
        if (path.equals(FISH_CHIPS_PATH, true)) {
            return path == FISH_CHIPS_PATH && !created && fishTarget != null && change.after == fishTarget.toString()
        }
        if (path == "$.fishChip" || path == "$.cumulativeFishCount") return false
        // New mode files contain mandatory defaults (including zero money and empty containers).
        if (created) return autoCreateMissingModeFiles && prefix.isNotEmpty()
        val field = path.substring(2).substringBefore('.').substringBefore('[')
        when (field) {
            "heroUnlock", "heroLevel", "heroSkillUnlock", "skinLock" -> {
                val hero = path.substringAfter("$field.", "").substringBefore('.').substringBefore('[')
                heroSelected(hero) && when (field) {
                    "heroUnlock" -> unlockHeroes
                    "heroLevel" -> maxHeroLevels
                    "heroSkillUnlock" -> unlockSkills
                    else -> unlockSkins
                }
            }
            "rebornCard" -> enableRebornCard
            "petUnlock" -> unlockPets
            "roomObjectLevel" -> maxRoomObjects
            "gems", "lastGems", "varGems", "cumulativeGems" -> editGems
            "coin", "cumulativeCoinCount" -> editSeasonCoins
            "money", "totalIronMoneyEarned" -> editEscapeMoney
            "materials" -> if (path.substringAfter("$.materials.").lowercase() in ticketMaterials) fullTickets else fullMaterials
            "got_bossrush_ticket", "tokenTickets", "specialTickets" -> fullTickets
            "CollectedMonsters", "CollectedEmblems", "unlockedContents", "pveGameTimes" -> fullMonsterRise
            "playerBag", "warehouse", "safeSlots" -> expandEscapeStorage
            "talismanSlots", "deathBox" -> false
            "hasTutorial", "firstInRoom", "totalIndex", "normalModePassCertificates",
            "event2Count", "passInfo", "recordedEvents" -> unlockAllGameModes
            "StatisticsData" -> if (path.startsWith("$.StatisticsData.LevelGameStatisticData")) unlockAllGameModes
                else unlockAllForgeWeapons || unlockAllGameModes
            else -> true
        }
    }

    private fun heroSelected(hero: String) = plan.selectedHeroes.isEmpty() || hero in plan.selectedHeroes

    private fun permitsPreference(field: String, after: String?): Boolean = with(plan) {
        val key = when {
            field.startsWith(prefix, ignoreCase = true) -> field.drop(prefix.length)
            local && field.startsWith("LOCAL") -> field.drop(5)
            else -> return false
        }
        when (key) {
            "furniture_fish_chips" -> false
            "gems", "var_gems", "last_gems", "cumulative_gems" -> editGems
            "reborn_card" -> enableRebornCard
            "furniture_chest", "furniture_safe_level", "furniture_book_level",
            "furniture_plant_level", "furniture_pet_food_level" -> maxRoomObjects
            "has_tutorial", "first_play", "first_in_room", "game_times", "normal_certificate_0" -> unlockAllGameModes
            "has_monsrise_data" -> autoCreateMissingModeFiles && fullMonsterRise
            "has_escape_season_data" -> autoCreateMissingModeFiles && touchesEscapeSeasonData
            "has_misc_data" -> autoCreateMissingModeFiles && fullKillEffects
            else -> {
                if (pet.matches(key)) return unlockPets
                skill.matchEntire(key)?.let { return unlockSkills && heroSelected(it.groupValues[1]) }
                val match = heroKey.matchEntire(key) ?: return false
                val index = match.groupValues[1].toIntOrNull() ?: return false
                val hero = heroOrder.getOrNull(index) ?: return false
                heroSelected(hero) && when (match.groupValues[2]) {
                    "unlock" -> unlockHeroes
                    "level" -> maxHeroLevels
                    else -> unlockSkins
                }
            }
        }
    }

    private companion object {
        val heroKey = Regex("c([0-9]+)_(unlock|level|skin-?[0-9]+)")
        val skill = Regex("c_(.+)_skill_-?[0-9]+_unlock")
        val pet = Regex("p[0-9]+_unlock")
    }
}
