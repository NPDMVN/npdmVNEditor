package com.dmedit.core.shell

import com.dmedit.core.model.BackupArchiveInfo
import java.io.File
import java.security.MessageDigest

internal fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256")
    .digest(this).joinToString("") { "%02x".format(it) }

internal fun QuickModTargets.allExisting() = listOfNotNull(
    gameFile, itemFile, weaponEvolutionFile, statisticFile, seasonFile,
    escapeSeasonFile, monsriseFile, miscFile, prefsFile
).distinct()

internal fun QuickModTargets.archiveName(path: String): String =
    (if (path == prefsFile) "shared_prefs/" else "files/") + File(path).name

/** Check the on-disk archive, not just the manifest returned by its writer. */
internal fun verifyQuickBackup(
    archive: BackupArchiveInfo,
    expected: Map<String, String>,
    readVerified: (String) -> ByteArray
) {
    val manifest = checkNotNull(archive.manifest)
    check(manifest.schemaVersion == 2 && !manifest.sanitized && expected.isNotEmpty())
    check(archive.entryNames.sorted() == expected.keys.sorted() &&
        manifest.entries.map { it.archivePath }.sorted() == expected.keys.sorted()) {
        bi("Gói .skdb không đủ tệp.", "The .skdb file list is incomplete.")
    }
    for (entry in manifest.entries) {
        val path = entry.archivePath
        val bytes = readVerified(path)
        check(entry.targetRelativePath == path.substringAfter('/') &&
            entry.isSharedPrefs == path.startsWith("shared_prefs/") &&
            entry.sizeBytes == bytes.size.toLong() &&
            entry.sha256 == expected.getValue(path) && bytes.sha256() == entry.sha256) {
            bi("Bản sao không khớp với $path.", "Backup mismatch for $path.")
        }
    }
}

internal fun QuickModPlan.requestedFiles(scan: QuickModScanResult): List<Pair<String, String?>> {
    val t = scan.targets
    val create = autoCreateMissingModeFiles && scan.selectedUid.isNotBlank()
    return buildList {
        if (touchesGameData) add("game.data" to t.gameFile)
        if (touchesItemData) add("item_data" to t.itemFile)
        if (fullWeaponEvolutions) add("weapon_evolution_data" to t.weaponEvolutionFile)
        if (touchesStatisticData) add("statistic" to t.statisticFile)
        if (touchesSeasonData) add("season_data" to t.seasonFile)
        if (touchesEscapeSeasonData && (!create || t.escapeSeasonFile != null))
            add("escape_season_data" to t.escapeSeasonFile)
        if (touchesMonsriseData && (!create || t.monsriseFile != null))
            add("monsrise_data" to t.monsriseFile)
        if (fullKillEffects && (!create || t.miscFile != null))
            add("misc_data" to t.miscFile)
    }
}

internal fun QuickModPlan.needsPrefs(scan: QuickModScanResult): Boolean {
    val t = scan.targets
    return (touchesGameData && t.gameFile != null) ||
        (autoCreateMissingModeFiles && scan.selectedUid.isNotBlank() && (
            (touchesEscapeSeasonData && t.escapeSeasonFile == null) ||
            (touchesMonsriseData && t.monsriseFile == null) ||
            (fullKillEffects && t.miscFile == null)))
}

internal fun QuickModPlan.skippedGroups(scan: QuickModScanResult, lang: AppLanguage = AppLocaleHolder.current) =
    requestedFiles(scan).filter { it.second == null }.map { (name, _) ->
        val group = buildList {
            fun addIf(enabled: Boolean, vi: String, en: String) {
                if (enabled) add(bi(vi, en, lang))
            }
            when (name) {
                "game.data" -> {
                    addIf(unlockHeroes, "Nhân vật", "Heroes")
                    addIf(maxHeroLevels, "Cấp nhân vật", "Hero levels")
                    addIf(unlockSkins, "Trang phục", "Skins")
                    addIf(unlockSkills, "Kỹ năng", "Skills")
                    addIf(unlockPets, "Thú cưng", "Pets")
                    addIf(enableRebornCard, "Thẻ hồi sinh", "Revival card")
                    addIf(maxRoomObjects, "Phòng khách", "Lobby items")
                    addIf(editGems, "Đá quý", "Gems")
                    addIf(unlockAllGameModes, "Tiến độ sảnh", "Lobby progress")
                }
                "item_data" -> {
                    addIf(editFishChips, "Cá khô", "Fish Chips")
                    addIf(fullMaterials, "Nguyên liệu", "Materials")
                    addIf(fullSeeds, "Hạt giống", "Seeds")
                    addIf(fullBlueprints, "Bản vẽ", "Blueprints")
                    addIf(fullTickets, "Phiếu đổi", "Tickets")
                    addIf(unlockGardenAndMoto, "Vườn và xe", "Garden and bike")
                    addIf(fullMythicWeapons, "Vũ khí Thần thoại", "Mythic weapons")
                    addIf(fullJewelry, "Trang sức", "Jewelry")
                }
                "weapon_evolution_data" -> add(bi("Tiến hóa vũ khí", "Weapon evolution", lang))
                "statistic" -> {
                    addIf(unlockAllForgeWeapons, "Bàn rèn và sổ tay", "Forge and cellar")
                    addIf(unlockAllGameModes, "Chế độ chơi", "Game modes")
                }
                "season_data" -> {
                    addIf(editSeasonCoins, "Xu mùa giải", "Season coins")
                    addIf(fullSeasonChipsAndSkills, "Chip và kỹ năng", "Chips and skills")
                    addIf(unlockAllGameModes, "Tiến độ mùa giải", "Season progress")
                }
                "escape_season_data" -> {
                    addIf(editEscapeMoney, "Tiền sắt", "Iron money")
                    addIf(expandEscapeStorage, "Kho Đảo Điên", "Escape storage")
                    addIf(unlockEscapeMapsAndBase, "Bản đồ và căn cứ", "Maps and base")
                    addIf(unlockEscapeCraftBlueprints, "Bản vẽ chế tạo", "Craft blueprints")
                }
                "monsrise_data" -> add(bi("Đấu trường Quái vật", "Monster Rise", lang))
                "misc_data" -> add(bi("Hiệu ứng kết liễu", "Kill effects", lang))
            }
        }.joinToString()
        bi("$group — thiếu tệp $name", "$group — missing $name", lang)
    }

internal fun applySummary(count: Int, skipped: List<String>, lang: AppLanguage = AppLocaleHolder.current): String {
    val title = when {
        count == 0 -> bi("Chưa áp dụng mục nào.", "No changes applied.", lang)
        skipped.isNotEmpty() -> bi("Áp dụng một phần · Đã ghi $count tệp.", "Partially applied · Wrote $count file(s).", lang)
        else -> bi("✓ Đã sửa và kiểm chứng $count tệp.", "✓ Updated and verified $count file(s).", lang)
    }
    return if (skipped.isEmpty()) title else title + bi(" Bỏ qua", " Skipped", lang) +
        skipped.joinToString(separator = "\n• ", prefix = "\n• ")
}

/** Legacy archives have no manifest, so only v2 can establish package identity. */
fun BackupArchiveInfo.requireMatchingGame(profileId: String, activePackage: String) {
    val data = manifest ?: return
    require(data.gameProfileId == profileId && data.packageName == activePackage && activePackage.isNotBlank()) {
        bi("Gói sao lưu không khớp bản game đang chọn ($activePackage).",
            "This backup does not match the selected game ($activePackage).")
    }
}
