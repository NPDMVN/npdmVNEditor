package com.dmedit.core.shell

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Soul Knight 8.9.0 (80900) server-verified items listed in Luban `anticheat_tbanticheatitem`
 * and enforced by `ItemOwnershipAntiCheatData` / `AntiCheatClient.VerifyItemOwnershipAsync`.
 */
object SoulKnightOwnershipProtection {
    const val PROTECTED_ITEM_COUNT = 6

    val protectedHeroSkins: Map<String, Set<Int>> = mapOf(
        "AiGirl" to setOf(10) // c_37_s_10
    )

    val protectedPets: Set<String> = setOf(
        "MuscleReindeer" // pet_58
    )

    val protectedKillEffects: Set<Int> = setOf(
        9, // customization_kill_effect_9 (Christmas Reunion)
        10 // customization_kill_effect_10 (Snowfall Surprise)
    )

    val protectedWeaponSkins: Set<String> = setOf(
        "weapon_012_s_1",
        "weapon_300_s_1"
    )

    fun isProtectedHeroSkin(heroKey: String, skinKey: Int): Boolean =
        protectedHeroSkins.entries.any { (hero, skins) ->
            hero.equals(heroKey, ignoreCase = true) && skinKey in skins
        }

    fun isProtectedPet(petKey: String): Boolean =
        protectedPets.any { it.equals(petKey, ignoreCase = true) }

    fun isProtectedKillEffect(effectId: Int): Boolean =
        effectId in protectedKillEffects

    fun isProtectedWeaponSkin(skinId: String): Boolean =
        protectedWeaponSkins.any { it.equals(skinId, ignoreCase = true) }

    fun filterWeaponEvolutions(preset: JsonObject, skipProtected: Boolean): JsonObject {
        if (!skipProtected) return preset
        val filtered = LinkedHashMap<String, JsonObject>(preset.size)
        for ((weaponId, raw) in preset) {
            val obj = raw as? JsonObject ?: continue
            val level = (obj["Level"] as? JsonPrimitive)?.intOrNull ?: 0
            val skins = (obj["UnlockedSkins"] as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.content }
            val allowedSkins = skins.filterNot(::isProtectedWeaponSkin)
            if (allowedSkins.size == skins.size) {
                filtered[weaponId] = obj
            } else if (allowedSkins.isNotEmpty()) {
                val curIdx = (obj["CurrentSkinIndex"] as? JsonPrimitive)?.intOrNull ?: 1
                val safeIdx = curIdx.coerceIn(1, allowedSkins.size)
                filtered[weaponId] = JsonObject(
                    obj + mapOf(
                        "CurrentSkinIndex" to JsonPrimitive(safeIdx),
                        "UnlockedSkins" to JsonArray(allowedSkins.map(::JsonPrimitive))
                    )
                )
            } else if (level > 0) {
                // Keep weapon evolution level while omitting protected weapon skin(s) (e.g. weapon_300).
                filtered[weaponId] = JsonObject(
                    obj + mapOf(
                        "CurrentSkinIndex" to JsonPrimitive(0),
                        "UnlockedSkins" to JsonArray(emptyList())
                    )
                )
            }
            // If level == 0 and all skins are protected (e.g. weapon_012), omit entry completely.
        }
        return JsonObject(filtered)
    }

    fun filterKillEffects(preset: JsonArray, skipProtected: Boolean): JsonArray {
        if (!skipProtected) return preset
        return JsonArray(
            preset.filter { el ->
                val id = (el as? JsonPrimitive)?.intOrNull
                id == null || !isProtectedKillEffect(id)
            }
        )
    }

    fun detectProtectedItemsInSave(
        game: JsonObject?,
        weaponEvolution: JsonObject?,
        misc: JsonObject?
    ): List<String> {
        val found = mutableListOf<String>()

        val skinLock = game?.get("skinLock") as? JsonObject
        skinLock?.forEach { (heroKey, arrEl) ->
            val arr = arrEl as? JsonArray ?: return@forEach
            for (entryEl in arr) {
                val obj = entryEl as? JsonObject ?: continue
                val skinKey = (obj["Key"] as? JsonPrimitive)?.intOrNull ?: continue
                val value = (obj["Value"] as? JsonPrimitive)?.intOrNull ?: continue
                if (value == 1 && isProtectedHeroSkin(heroKey, skinKey)) {
                    found += "$heroKey Skin #$skinKey (c_37_s_10)"
                }
            }
        }

        val petUnlock = game?.get("petUnlock") as? JsonObject
        petUnlock?.forEach { (petKey, el) ->
            if ((el as? JsonPrimitive)?.booleanOrNull == true && isProtectedPet(petKey)) {
                found += "$petKey (pet_58)"
            }
        }

        val weapons = weaponEvolution?.get("weapons") as? JsonObject
        weapons?.values?.forEach { raw ->
            val obj = raw as? JsonObject ?: return@forEach
            val skins = obj["UnlockedSkins"] as? JsonArray ?: return@forEach
            for (s in skins) {
                val id = (s as? JsonPrimitive)?.content ?: continue
                if (isProtectedWeaponSkin(id)) found += id
            }
        }

        val killIds = misc?.get("unlockedKillEffectIds") as? JsonArray
        killIds?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
            ?.filter(::isProtectedKillEffect)
            ?.distinct()
            ?.sorted()
            ?.forEach { id -> found += "customization_kill_effect_$id" }

        return found
    }
}
