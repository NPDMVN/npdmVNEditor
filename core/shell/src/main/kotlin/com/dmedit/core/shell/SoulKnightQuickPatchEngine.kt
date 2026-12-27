package com.dmedit.core.shell

import android.content.Context
import android.content.Intent
import com.dmedit.core.model.GameProfile
import com.dmedit.core.nativebridge.RustCoreEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class HeroOption(
    val key: String,
    val displayName: String,
    val nameEn: String = key
) {
    fun localizedName(lang: AppLanguage): String = if (lang == AppLanguage.EN) nameEn else displayName
}

data class QuickModTargets(
    val gameFile: String? = null,
    val prefsFile: String? = null,
    val itemFile: String? = null,
    val weaponEvolutionFile: String? = null,
    val statisticFile: String? = null,
    val seasonFile: String? = null,
    val escapeSeasonFile: String? = null,
    val monsriseFile: String? = null,
    val miscFile: String? = null
)

data class PresetCounts(
    val materials: Int = 149,
    val seeds: Int = 47,
    val blueprints: Int = 294,
    val tickets: Int = 229,
    val mythicWeapons: Int = 28,
    val jewelry: Int = 15,
    val weaponEvolutions: Int = 190,
    val forgeWeapons: Int = 1083,
    val seasonChips: Int = 20,
    val monsters: Int = 25,
    val emblems: Int = 35,
    val monsterStages: Int = 28,
    val killEffects: Int = 11,
    val escapeScenes: Int = 6,
    val escapeBeacons: Int = 4,
    val escapeHeroes: Int = 41,
    val escapeNpcs: Int = 2,
    val escapeBuildings: Int = 7,
    val escapeUpgrades: Int = 22,
    val escapeCraftBlueprints: Int = 83
)

data class QuickModScanResult(
    val hasRoot: Boolean = false,
    val rootMessage: String = "",
    val packageName: String = "",
    val filesDir: String = "",
    val availableUids: List<String> = emptyList(),
    val selectedUid: String = "",
    val detectedActiveUid: String = "",
    val preferModernFormat: Boolean = true,
    val targets: QuickModTargets = QuickModTargets(),
    val availableHeroes: List<HeroOption> = emptyList(),
    val availablePetsCount: Int = 59,
    val defaultShadowFiles: List<String> = emptyList(),
    val presetCounts: PresetCounts = PresetCounts(),
    val installedPackages: List<String> = emptyList(),
    // The picker must stay usable even if the selected game hasn't created its save yet.
    val selectedPackage: String = packageName,
    val localFishChips: Long? = null,
    val installedGameVersion: InstalledGameVersion? = null
)

data class CloudSafetyReport(
    val highRiskWarnings: List<String> = emptyList(),
    val mediumWarnings: List<String> = emptyList(),
    val protections: List<String> = emptyList()
) {
    val hasHighRisk: Boolean get() = highRiskWarnings.isNotEmpty()
    val hasAnyWarning: Boolean get() = highRiskWarnings.isNotEmpty() || mediumWarnings.isNotEmpty()
}

data class QuickModPlan(
    // Nhóm 1: game.data + playerprefs.xml
    val unlockHeroes: Boolean = true,
    val maxHeroLevels: Boolean = true,
    val heroLevelTarget: Int = 7,
    val unlockSkins: Boolean = true,
    val skipRestrictedSkins: Boolean = false,
    val gemSkinsOnly: Boolean = false,
    val selectedHeroes: Set<String> = emptySet(),
    val unlockSkills: Boolean = true,
    val unlockPets: Boolean = true,
    val enableRebornCard: Boolean = true,
    val maxRoomObjects: Boolean = true,

    // Nhóm 2: Tiền tệ
    val editGems: Boolean = true,
    val gemsValue: Long? = 500_000L,
    val editFishChips: Boolean = false,
    val fishChipsValue: Long? = 50L,
    val editSeasonCoins: Boolean = true,
    val seasonCoinsValue: Long? = 100_000L,
    val editEscapeMoney: Boolean = false,
    val escapeMoneyValue: Long? = 500_000L,

    // Nhóm 3: item_data_<UID>_.data(.new)
    val fullMaterials: Boolean = true,
    val materialQty: Int = 500,
    val fullSeeds: Boolean = true,
    val seedQty: Int = 99,
    val fullBlueprints: Boolean = true,
    val fullTickets: Boolean = true,
    val ticketQty: Int = 99,
    val unlockGardenAndMoto: Boolean = true,
    val fullMythicWeapons: Boolean = true,
    val fullJewelry: Boolean = true,

    // Nhóm 4: Các shard chuyên biệt & Màn chơi / Chế độ
    val fullWeaponEvolutions: Boolean = true,
    val unlockAllForgeWeapons: Boolean = true,
    val fullSeasonChipsAndSkills: Boolean = true,
    val expandEscapeStorage: Boolean = false,
    val fullMonsterRise: Boolean = true,
    val fullKillEffects: Boolean = true,
    val unlockAllGameModes: Boolean = true,
    val unlockEscapeMapsAndBase: Boolean = true,
    val unlockEscapeCraftBlueprints: Boolean = true,

    // Tùy chọn an toàn & tự động hóa
    val skipProtectedOwnershipItems: Boolean = true,
    val autoCreateMissingModeFiles: Boolean = true,
    val autoCreateSkdbBackup: Boolean = true
) {
    val hasMissingCurrency: Boolean
        get() = (editGems && gemsValue == null) || (editFishChips && fishChipsValue == null) ||
            (editSeasonCoins && seasonCoinsValue == null) || (editEscapeMoney && escapeMoneyValue == null)

    val touchesGameData: Boolean
        get() = unlockHeroes || maxHeroLevels || unlockSkins || unlockSkills ||
            unlockPets || enableRebornCard || maxRoomObjects || editGems ||
            unlockAllGameModes

    val touchesItemData: Boolean
        get() = editFishChips || fullMaterials || fullSeeds || fullBlueprints || fullTickets ||
            unlockGardenAndMoto || fullMythicWeapons || fullJewelry

    val touchesStatisticData: Boolean
        get() = unlockAllForgeWeapons || unlockAllGameModes

    val touchesSeasonData: Boolean
        get() = editSeasonCoins || fullSeasonChipsAndSkills || unlockAllGameModes

    val touchesEscapeSeasonData: Boolean
        get() = editEscapeMoney || expandEscapeStorage || unlockEscapeMapsAndBase || unlockEscapeCraftBlueprints

    val touchesMonsriseData: Boolean
        get() = fullMonsterRise

    val selectedCount: Int
        get() {
            var count = 0
            if (unlockHeroes) count++
            if (maxHeroLevels) count++
            if (unlockSkins) count++
            if (unlockSkills) count++
            if (unlockPets) count++
            if (enableRebornCard) count++
            if (maxRoomObjects) count++
            if (editGems) count++
            if (editFishChips) count++
            if (editSeasonCoins) count++
            if (editEscapeMoney) count++
            if (fullMaterials) count++
            if (fullSeeds) count++
            if (fullBlueprints) count++
            if (fullTickets) count++
            if (unlockGardenAndMoto) count++
            if (fullMythicWeapons) count++
            if (fullJewelry) count++
            if (fullWeaponEvolutions) count++
            if (unlockAllForgeWeapons) count++
            if (fullSeasonChipsAndSkills) count++
            if (expandEscapeStorage) count++
            if (fullMonsterRise) count++
            if (fullKillEffects) count++
            if (unlockAllGameModes) count++
            if (unlockEscapeMapsAndBase) count++
            if (unlockEscapeCraftBlueprints) count++
            return count
        }

    fun evaluateCloudSafety(lang: AppLanguage = AppLocaleHolder.current): CloudSafetyReport {
        val high = mutableListOf<String>()
        val med = mutableListOf<String>()

        if (editFishChips) {
            high += bi(
                "Cá khô là tiền nạp. Editor chỉ ghi tệp trên máy. Số dư trong game có thể khác. Nên giữ nguyên Cá khô nếu dùng Cloud.",
                "Fish Chips are a paid currency. The editor only changes local files. Your in-game balance may differ. Leave Fish Chips unchanged if you use Cloud Save.",
                lang
            )
        }
        if (editGems && gemsValue != null && gemsValue > 2_000_000L) {
            med += bi(
                "Đá quý ($gemsValue) khá cao — khuyến nghị giữ ≤ 500.000–2.000.000 cho mỗi lần tải Cloud.",
                "Gems ($gemsValue) is quite high — recommended ≤ 500,000–2,000,000 per Cloud upload.",
                lang
            )
        }
        if (editSeasonCoins && seasonCoinsValue != null && seasonCoinsValue > 500_000L) {
            med += bi(
                "Xu Mùa giải ($seasonCoinsValue) khá cao — khuyến nghị giữ ≤ 100.000–500.000.",
                "Season Coins ($seasonCoinsValue) is quite high — recommended ≤ 100,000–500,000.",
                lang
            )
        }
        if (editEscapeMoney && escapeMoneyValue != null && escapeMoneyValue > 1_000_000L) {
            med += bi(
                "Tiền Sắt Đảo Điên ($escapeMoneyValue) khá cao — khuyến nghị giữ ≤ 1.000.000.",
                "Escape Iron Money ($escapeMoneyValue) is quite high — recommended ≤ 1,000,000.",
                lang
            )
        }
        if (fullMaterials && materialQty > 999) {
            med += bi(
                "Số lượng nguyên liệu (x$materialQty) cao hơn mức thông thường — khuyến nghị x200 hoặc x500.",
                "Material quantity (x$materialQty) is higher than usual — recommended x200 or x500.",
                lang
            )
        }
        val touchesProtected890 = !skipProtectedOwnershipItems && (
            (unlockSkins && !gemSkinsOnly) || unlockPets || fullKillEffects || fullWeaponEvolutions
        )
        if (touchesProtected890) {
            val groups = buildList {
                if (unlockSkins && !gemSkinsOnly) add(bi("Skin nhân vật (c_37_s_10)", "Hero Skin (c_37_s_10)", lang))
                if (unlockPets) add(bi("Thú cưng (MuscleReindeer)", "Pet (MuscleReindeer)", lang))
                if (fullKillEffects) add(bi("Hiệu ứng kết liễu #9–10", "Kill Effects #9–10", lang))
                if (fullWeaponEvolutions) add(bi("Skin vũ khí (weapon_012_s_1, weapon_300_s_1)", "Weapon Skins (weapon_012_s_1, weapon_300_s_1)", lang))
            }
            high += bi(
                "Kiểm tra quyền sở hữu 8.9.0: 6 vật phẩm sự kiện Thời Trang Rực Rỡ (${groups.joinToString(", ")}) bị máy chủ xác thực trực tuyến — ghi vào save vẫn bị khóa và dễ báo lệch save. Khuyến nghị bật lại 'Bỏ qua 6 vật phẩm kiểm tra quyền sở hữu 8.9.0'.",
                "8.9.0 Ownership Check: 6 Shining Wardrobe items (${groups.joinToString(", ")}) are server-verified — local save edits stay locked and may flag save discrepancy. Keep 'Skip 6 8.9.0 server-verified items' enabled.",
                lang
            )
        }
        if (unlockHeroes || (unlockSkins && !gemSkinsOnly)) {
            med += bi(
                "Lưu ý: ChillyRoom kiểm tra độc lập phía server (đặc biệt tướng/skin trả phí IAP). Để an toàn tối đa cho nick chính, hãy chọn preset 'No-IAP (Nick chính)' và luôn giữ sao lưu .skdb.",
                "Note: ChillyRoom runs server-side validation (especially for paid IAP heroes/skins). For main accounts, prefer the 'No-IAP (Main Acc)' preset and always keep a .skdb backup.",
                lang
            )
        }

        val protections = buildList {
            add(
                bi(
                    "Tự khóa đúng tài khoản (UID) — không sửa nhầm dữ liệu mặc định",
                    "Locked strictly to your Account UID — never edits default files",
                    lang
                )
            )
            if (skipProtectedOwnershipItems) {
                add(
                    bi(
                        "Tự bỏ qua 6 vật phẩm kiểm tra quyền sở hữu 8.9.0 (c_37_s_10, MuscleReindeer, 2 hiệu ứng kết liễu, 2 skin vũ khí)",
                        "Auto-skips all 6 Soul Knight 8.9.0 server-verified items (c_37_s_10, MuscleReindeer, 2 kill effects, 2 weapon skins)",
                        lang
                    )
                )
            }
            add(
                bi(
                    "Giữ chỉ số hợp lệ chuẩn game (tướng tối đa Lv.7, trang sức bền 100)",
                    "Keeps legitimate game limits (max Hero Lv.7, Jewelry durability 100)",
                    lang
                )
            )
            add(
                bi(
                    "Tự đồng bộ dữ liệu, kiểm tra lỗi file trước khi ghi & tạo bản hoàn tác",
                    "Auto-syncs data, verifies file integrity before saving & keeps rollback backup",
                    lang
                )
            )
            add(
                bi(
                    "Tác giả (Nguyễn Phan Đức Mạnh) không chịu trách nhiệm nếu tài khoản bị ban",
                    "Author (Nguyễn Phan Đức Mạnh) is not responsible for any account bans",
                    lang
                )
            )
        }

        return CloudSafetyReport(
            highRiskWarnings = high,
            mediumWarnings = med,
            protections = protections
        )
    }

    companion object {
        /**
         * Highest-safety profile for main accounts synced to Cloud:
         * avoids real-money IAP heroes/skills/paid skins/Fish Chips;
         * unlocks gem-purchasable skins (Value > 1), farmable resources, forge table & game modes.
         */
        fun noIapSafeDefaults(): QuickModPlan = QuickModPlan(
            unlockHeroes = false,
            maxHeroLevels = true,
            heroLevelTarget = 7,
            unlockSkins = true,
            skipRestrictedSkins = true,
            gemSkinsOnly = true,
            selectedHeroes = emptySet(),
            unlockSkills = false,
            unlockPets = false,
            enableRebornCard = false,
            maxRoomObjects = true,
            editGems = true,
            gemsValue = 300_000L,
            editFishChips = false,
            fishChipsValue = 50L,
            editSeasonCoins = true,
            seasonCoinsValue = 80_000L,
            editEscapeMoney = false,
            escapeMoneyValue = 300_000L,
            fullMaterials = true,
            materialQty = 200,
            fullSeeds = true,
            seedQty = 50,
            fullBlueprints = true,
            fullTickets = true,
            ticketQty = 50,
            unlockGardenAndMoto = true,
            fullMythicWeapons = true,
            fullJewelry = true,
            fullWeaponEvolutions = true,
            unlockAllForgeWeapons = true,
            fullSeasonChipsAndSkills = true,
            expandEscapeStorage = false,
            fullMonsterRise = true,
            fullKillEffects = false,
            unlockAllGameModes = true,
            unlockEscapeMapsAndBase = true,
            unlockEscapeCraftBlueprints = true,
            skipProtectedOwnershipItems = true,
            autoCreateMissingModeFiles = true,
            autoCreateSkdbBackup = true
        )

        fun offlineDefaults(): QuickModPlan = QuickModPlan(
            editEscapeMoney = true,
            expandEscapeStorage = true,
            skipProtectedOwnershipItems = false
        )

        fun cloudSafeDefaults(): QuickModPlan = QuickModPlan(
            unlockHeroes = true,
            maxHeroLevels = true,
            heroLevelTarget = 7,
            unlockSkins = true,
            skipRestrictedSkins = false,
            gemSkinsOnly = false,
            selectedHeroes = emptySet(),
            unlockSkills = true,
            unlockPets = true,
            enableRebornCard = true,
            maxRoomObjects = true,
            editGems = true,
            gemsValue = 500_000L,
            editFishChips = false,
            fishChipsValue = 50L,
            editSeasonCoins = true,
            seasonCoinsValue = 100_000L,
            editEscapeMoney = false,
            escapeMoneyValue = 500_000L,
            fullMaterials = true,
            materialQty = 500,
            fullSeeds = true,
            seedQty = 99,
            fullBlueprints = true,
            fullTickets = true,
            ticketQty = 99,
            unlockGardenAndMoto = true,
            fullMythicWeapons = true,
            fullJewelry = true,
            fullWeaponEvolutions = true,
            unlockAllForgeWeapons = true,
            fullSeasonChipsAndSkills = true,
            expandEscapeStorage = false,
            fullMonsterRise = true,
            fullKillEffects = true,
            unlockAllGameModes = true,
            unlockEscapeMapsAndBase = true,
            unlockEscapeCraftBlueprints = true,
            skipProtectedOwnershipItems = true,
            autoCreateMissingModeFiles = true,
            autoCreateSkdbBackup = true
        )
    }
}

data class RollbackEntry(
    val targetPath: String,
    val snapshotPath: String,
    val createdNew: Boolean = false,
    val originalHash: String? = null,
    val appliedHash: String? = null
)

data class QuickRollbackSession(
    val id: String,
    val timestampMs: Long,
    val packageName: String,
    val uid: String,
    val summary: String,
    val entries: List<RollbackEntry>,
    val missingCount: Int = 0
) {
    fun matches(scan: QuickModScanResult) = scan.hasRoot && packageName.isNotBlank() &&
        packageName == scan.packageName && uid.equals(scan.selectedUid, ignoreCase = true) &&
        (scan.detectedActiveUid.isBlank() || uid.equals(scan.detectedActiveUid, ignoreCase = true))
}

data class QuickModApplyResult(
    val updatedFilesCount: Int,
    val logs: List<String>,
    val rollbacks: List<RollbackEntry>,
    val savedSession: QuickRollbackSession? = null,
    val autoBackupPath: String? = null,
    val skipped: List<String> = emptyList()
) {
    val complete get() = updatedFilesCount > 0 && skipped.isEmpty()
    fun summary() = applySummary(updatedFilesCount, skipped)
}

@Singleton
class SoulKnightQuickPatchEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val rootProber: AdaptiveRootProber,
    private val rootBackend: AndroidRootBackend,
    private val profileRepository: ProfileRepository,
    private val rustCore: RustCoreEngine,
    private val formatSyncer: SoulKnightFormatSyncer,
    private val gate: GameWriteGate,
    private val session: SoulKnightSessionStore,
    private val storagePaths: AppStoragePaths
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val pending = MutableStateFlow<List<PendingSave>>(emptyList())
    val pendingSaves = pending.asStateFlow()
    internal val coordinator by lazy {
        SaveCoordinator(rootProber, rootBackend, gate, rollbackStore, defaultShadowShardRegex,
            ::scanTargetState, session::invalidateSnapshot, pending)
    }
    suspend fun recoverPending() = withContext(Dispatchers.IO) { coordinator.recoverPending() }
    private val rollbackStore by lazy {
        QuickRollbackStore(storagePaths.getQuickRollbackDir(), File(context.cacheDir, "rollback"))
    }
    private val defaultShadowShardRegex = Regex(
        "^(?:(?:item_data|season_data|escape_season_data|escape_run_save|statistic|weapon_evolution_data|misc_data|monsrise_data|bp_data|task|pvp_data|setting|mall_reload_data)\\.data(?:\\.(?:new|rij))?|[a-z0-9_]+_LOCAL\\.data(?:\\.(?:new|rij))?)$",
        RegexOption.IGNORE_CASE
    )

    suspend fun scan(
        preferredUid: String? = null,
        packageOverride: String? = null,
        resume: Boolean = false
    ): QuickModScanResult = withContext(Dispatchers.IO) {
        session.scanLock.withLock {
            val env = session.environment(refresh = true)
            val root = env.root
            val pkg = packageOverride?.takeIf { it in env.installed } ?: env.pkg.takeIf { it in env.installed }
            fun unavailable(reason: String) = QuickModScanResult(
                hasRoot = root.hasRoot, rootMessage = reason, installedPackages = env.installed,
                selectedPackage = pkg.orEmpty()
            ).also { session.publish(it, null) }
            if (!root.hasRoot) return@withLock unavailable(root.diagnosticMessage)
            if (pkg == null) return@withLock unavailable(bi("Chưa cài Soul Knight.", "Soul Knight is not installed."))
            val source = if (pkg == env.pkg) env else env.copy(pkg = pkg,
                filesDir = rootBackend.resolveGameFilesDir(root.activeUserId, pkg, env.bundle.profile))
            val previous = session.active.value
            val cached = session.snapshot
            val snapshot = runCatching { session.targets(source, resume) }.getOrElse { error ->
                return@withLock unavailable(error.message.orEmpty())
            }
            val pin = if (resume && previous.packageName == source.pkg) session.manualUid else preferredUid
            val result = resolveTarget(source, snapshot.names, snapshot.accounts.summary, pin,
                if (resume && previous.packageName == source.pkg) previous.detectedActiveUid else null)
            val counts = loadCurrentPresetCounts()
            val gameVer = context.installedGameVersion(source.pkg, env.bundle.profile)
            val enriched = if (cached === snapshot && result.targets == previous.targets && result.selectedUid == previous.selectedUid) {
                result.copy(availableHeroes = previous.availableHeroes, availablePetsCount = previous.availablePetsCount,
                    presetCounts = counts, localFishChips = previous.localFishChips, installedGameVersion = gameVer)
            } else {
                val catalog = profileRepository.loadItemCatalog(env.bundle, "catalogs/items_vi_en.json")
                val fish = async { readInventoryFish(env.bundle.profile, result.targets.itemFile) }
                result.withGameDetails(env.bundle.profile, catalog)
                    .copy(presetCounts = counts, localFishChips = fish.await(), installedGameVersion = gameVer)
            }
            session.publish(enriched, pin)
            enriched
        }
    }

    /** Commit/recovery always reread XML and mtime order. UI metadata never authorizes a write. */
    internal suspend fun scanTargetState(preferredUid: String?, packageOverride: String?): QuickModScanResult {
        val env = session.environment()
        val pkg = packageOverride ?: env.pkg
        val root = rootProber.probe()
        val profile = env.bundle.profile
        check(root.hasRoot && pkg in profile.packages) { accountChanged() }
        val dir = rootBackend.resolveGameFilesDir(root.activeUserId, pkg, profile)
        val names = rootBackend.listFileNamesByMtimeFast(dir)
        val prefs = formatSyncer.accountSnapshot(profile, pkg)
        return resolveTarget(env.copy(root = root, pkg = pkg, filesDir = dir), names, prefs.summary, preferredUid)
            .copy(installedGameVersion = context.installedGameVersion(pkg, profile))
    }

    private fun resolveTarget(
        env: SoulKnightEnvironment, filesByMtimeDesc: List<String>, prefsSummary: PrefsAccountSummary,
        preferredUid: String?, previousActive: String? = null
    ): QuickModScanResult {
        val filesDir = env.filesDir
        val fileNames = filesByMtimeDesc.toSet()
        val uidResolution = resolveUidSelection(
            activeUidHint = prefsSummary.activeUidHint,
            observedUids = prefsSummary.observedUids,
            fileNames = fileNames,
            filesByMtimeDesc = filesByMtimeDesc,
            preferredUid = preferredUid, previousActive = previousActive
        )
        val availableUids = uidResolution.availableUids
        val detectedActiveUid = uidResolution.detectedActiveUid
        val chosenUid = uidResolution.chosenUid

        val hasModernForUid = fileNames.any { name ->
            val lower = name.lowercase()
            (lower.endsWith(".data.new") || lower.endsWith(".data.rij")) &&
                (chosenUid.isBlank() || lower.contains("_${chosenUid.lowercase()}_."))
        }
        val preferModern = prefsSummary.isModernEnabledForUid(chosenUid) || hasModernForUid

        val targets = resolveTargetsForUid(
            filesDir = filesDir,
            fileNames = fileNames,
            prefsPath = prefsSummary.prefsPath,
            uid = chosenUid,
            preferModern = preferModern
        )

        val defaultShadowFiles = if (chosenUid.isNotBlank()) {
            fileNames.filter { defaultShadowShardRegex.matches(it) }.sorted()
        } else {
            emptyList()
        }

        return QuickModScanResult(
            hasRoot = true,
            rootMessage = env.root.diagnosticMessage,
            packageName = env.pkg,
            installedPackages = env.installed,
            filesDir = filesDir,
            availableUids = availableUids,
            selectedUid = chosenUid,
            detectedActiveUid = detectedActiveUid,
            preferModernFormat = preferModern,
            targets = targets,
            defaultShadowFiles = defaultShadowFiles
        )
    }

    suspend fun previewPlan(
        scan: QuickModScanResult, plan: QuickModPlan
    ): Result<QuickPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val batch = coordinator.draft(scan)
            check(scan.packageName.isNotEmpty() && scan.filesDir.isNotEmpty()) { accountChanged() }
            check(scan.hasRoot) { bi("Chưa có quyền Root để áp dụng sửa nhanh", "Root access is required to apply Quick Mod") }
            scan.installedGameVersion.requireWritable()
            check(scan.detectedActiveUid.isBlank() || scan.selectedUid.equals(scan.detectedActiveUid, true)) {
                accountChanged()
            }
            check(!plan.hasMissingCurrency) {
                bi("Hãy nhập số hoặc bỏ chọn ô tiền tệ đang trống.", "Enter an amount or uncheck the empty currency.")
            }
            check(plan.selectedCount > 0) { bi("Hãy chọn ít nhất 1 mục trước khi áp dụng", "Select at least 1 option before applying") }

            val bundle = loadSoulKnightBundle() ?: error(bi("Không tải được profile Soul Knight", "Unable to load Soul Knight profile"))
            val profile = bundle.profile
            val presets = profileRepository.loadPresetPack(bundle, SOUL_KNIGHT_PRESET_PATH)
            check(presets.isNotEmpty()) { bi("Không tải được gói tài nguyên $SOUL_KNIGHT_PRESET_PATH", "Unable to load preset pack $SOUL_KNIGHT_PRESET_PATH") }

            val skipped = plan.skippedGroups(scan)
            val createdPrefsFlags = linkedMapOf<String, Int>()
            val t = scan.targets
            val heroFilter = plan.selectedHeroes
            val hasHeroFilter = heroFilter.isNotEmpty()

            suspend fun patchGame(batch: SaveDraft, flags: MutableMap<String, Int>) {
                // Step 1: game.data + automatic playerprefs.xml mirror sync
                if (plan.touchesGameData) {
                    val gamePath = t.gameFile
                    if (gamePath != null) {

                        val raw = batch.read(gamePath)
                        val source = rustCore.decryptBytes(profile, "sk_xor", raw).toString(Charsets.UTF_8)
                        val patch = ShardPatch(source)
                        val parsedGame = patch.original

                        if (plan.unlockHeroes) {
                            if (hasHeroFilter) {
                                val curHeroes = parsedGame.get("heroUnlock") as? JsonObject
                                if (curHeroes != null) {
                                    val patched = JsonObject(curHeroes.mapValues { (k, v) ->
                                        if (k in heroFilter) JsonPrimitive(true) else v
                                    })
                                    patch.set("$.heroUnlock", patched)
                                }
                            } else {
                                patch.setAll("$.heroUnlock", JsonPrimitive(true))
                            }

                        }
                        if (plan.maxHeroLevels) {
                            val lvl = plan.heroLevelTarget.coerceIn(1, 7) // True Soul Knight max level = 7
                            val curLevels = parsedGame.get("heroLevel") as? JsonObject
                            if (curLevels != null) {
                                val patchedLevels = JsonObject(curLevels.mapValues { (k, el) ->
                                    val cur = (el as? JsonPrimitive)?.intOrNull ?: 0
                                    if (!hasHeroFilter || k in heroFilter) {
                                        JsonPrimitive(maxOf(cur, lvl).coerceAtMost(7))
                                    } else {
                                        el
                                    }
                                })
                                patch.set("$.heroLevel", patchedLevels)
                            } else if (!hasHeroFilter) {
                                patch.setAll("$.heroLevel", JsonPrimitive(lvl))
                            }

                        }
                        if (plan.unlockSkins) {
                            val skinLockObj = parsedGame.get("skinLock") as? JsonObject
                            if (skinLockObj != null) {
                                val patchedSkinLock = JsonObject(skinLockObj.mapValues { (heroKey, arrEl) ->
                                    if (hasHeroFilter && heroKey !in heroFilter) return@mapValues arrEl
                                    val arr = arrEl as? JsonArray ?: return@mapValues arrEl
                                    JsonArray(arr.map { entryEl ->
                                        val obj = entryEl as? JsonObject ?: return@map entryEl
                                        val skinKey = (obj["Key"] as? JsonPrimitive)?.intOrNull
                                        val curVal = (obj["Value"] as? JsonPrimitive)?.intOrNull
                                        if (plan.skipProtectedOwnershipItems && skinKey != null &&
                                            SoulKnightOwnershipProtection.isProtectedHeroSkin(heroKey, skinKey)
                                        ) {
                                            return@map obj
                                        }
                                        val shouldUnlock = when {
                                            plan.gemSkinsOnly -> curVal != null && curVal > 1
                                            plan.skipRestrictedSkins -> curVal != null && curVal != 0 && curVal > -6
                                            else -> "Value" in obj
                                        }
                                        if (shouldUnlock) JsonObject(obj + ("Value" to JsonPrimitive(1))) else obj
                                    })
                                })
                                patch.set("$.skinLock", patchedSkinLock)
                            } else if (!plan.gemSkinsOnly && !plan.skipRestrictedSkins && !plan.skipProtectedOwnershipItems && !hasHeroFilter) {
                                patch.setPairs("$.skinLock", JsonPrimitive(1))
                            }
                        }
                        if (plan.unlockSkills) {
                            if (hasHeroFilter) {
                                val skillObj = parsedGame.get("heroSkillUnlock") as? JsonObject
                                if (skillObj != null) {
                                    val filteredSkills = JsonObject(skillObj.mapValues { (heroKey, arrEl) ->
                                        if (heroKey !in heroFilter) return@mapValues arrEl
                                        val arr = arrEl as? JsonArray ?: return@mapValues arrEl
                                        JsonArray(arr.map { entryEl ->
                                            val obj = entryEl as? JsonObject ?: return@map entryEl
                                            if ("Value" in obj) JsonObject(obj + ("Value" to JsonPrimitive(true))) else obj
                                        })
                                    })
                                    patch.set("$.heroSkillUnlock", filteredSkills)
                                }

                            } else {
                                patch.setPairs("$.heroSkillUnlock", JsonPrimitive(true))

                            }
                        }
                        if (plan.unlockPets) {
                            val petObj = parsedGame.get("petUnlock") as? JsonObject
                            if (plan.skipProtectedOwnershipItems && petObj != null) {
                                val safePets = JsonObject(petObj.mapValues { (petKey, existingVal) ->
                                    if (SoulKnightOwnershipProtection.isProtectedPet(petKey)) existingVal else JsonPrimitive(true)
                                })
                                patch.set("$.petUnlock", safePets)
                            } else {
                                patch.setAll("$.petUnlock", JsonPrimitive(true))
                            }

                        }
                        if (plan.enableRebornCard) {
                            patch.set("$.rebornCard", JsonPrimitive(true))

                        }
                        if (plan.maxRoomObjects) {
                            presets["room_objects_max"]?.let { p ->
                                patch.merge("$.roomObjectLevel", p, overwriteExisting = true)

                            }
                        }
                        patch.applyGameCurrencies(plan)
                        if (plan.unlockAllGameModes) {
                            val curTut = (parsedGame.get("hasTutorial") as? JsonPrimitive)?.intOrNull ?: 0
                            val curFirstRoom = (parsedGame.get("firstInRoom") as? JsonPrimitive)?.intOrNull ?: 0
                            val curTotalIdx = (parsedGame.get("totalIndex") as? JsonPrimitive)?.intOrNull ?: 0
                            patch.set("$.hasTutorial", JsonPrimitive(maxOf(curTut, 1)))
                            patch.set("$.firstInRoom", JsonPrimitive(maxOf(curFirstRoom, 20)))
                            patch.set("$.totalIndex", JsonPrimitive(maxOf(curTotalIdx, 15)))
                        }

                        val minified = validateAndMinifyJson(patch.result().toString(), "game.data")
                        val encoded = encryptAndVerifyRoundTrip(profile, "sk_xor", minified, raw, "game.data")
                        batch.putJson(gamePath, encoded, patch.original, patch.result())

                        formatSyncer.syncGameDataToPlayerPrefs(
                            gameJsonText = minified,
                            profile = profile,
                            packageName = scan.packageName,
                            currentFilePath = gamePath,
                            forcedAccountUid = scan.selectedUid,
                            scope = GamePrefsScope.Quick(plan, parsedGame),
                            readPrefs = batch::read,
                            writePrefs = { path, bytes -> batch.put(path, bytes) }
                        ).getOrThrow()

                    }
                }
            }

            suspend fun patchItems(batch: SaveDraft, flags: MutableMap<String, Int>) {
                // Step 2: item_data_<UID>_.data(.new)
                if (plan.touchesItemData) {
                    val itemPath = t.itemFile
                    if (itemPath != null) {
                        val fileName = File(itemPath).name
                        val isModern = isModernPath(itemPath)
                        val codec = if (isModern) "sk_aes_v2" else "sk_des_default"

                        val raw = batch.read(itemPath)
                        val source = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                        val patch = ShardPatch(source)
                        val parsedItem = patch.original

                        patch.applyMaterials(plan, presets["materials_all"] as? JsonObject)
                        if (plan.fullSeeds) {
                            val baseSeeds = presets["seeds_all"] as? JsonObject
                            val curSeeds = parsedItem.get("seeds") as? JsonObject
                            if (baseSeeds != null) {
                                val qty = plan.seedQty.coerceIn(1, 99_999)
                                val scaled = JsonObject(baseSeeds.mapValues { (k, _) ->
                                    val cur = (curSeeds?.get(k) as? JsonPrimitive)?.intOrNull ?: 0
                                    JsonPrimitive(maxOf(cur, qty))
                                })
                                patch.merge("$.seeds", scaled, overwriteExisting = true)

                            }
                        }
                        if (plan.fullBlueprints) {
                            val bpKey = if (isModern) "blueprints_modern" else "blueprints_legacy"
                            presets[bpKey]?.let { p ->
                                patch.merge("$.blueprints", p, overwriteExisting = true)

                            }
                        }
                        if (plan.fullTickets) {
                            patch.applyTicketMaterials(plan, presets["materials_all"] as? JsonObject)
                            val baseTickets = presets["token_tickets_all"] as? JsonObject
                            val curTickets = parsedItem.get("tokenTickets") as? JsonObject
                            if (baseTickets != null) {
                                val qty = plan.ticketQty.coerceIn(1, 99_999)
                                val scaled = JsonObject(baseTickets.mapValues { (k, _) ->
                                    val cur = (curTickets?.get(k) as? JsonPrimitive)?.intOrNull ?: 0
                                    JsonPrimitive(maxOf(cur, qty))
                                })
                                patch.merge("$.tokenTickets", scaled, overwriteExisting = true)
                            }
                            presets["special_tickets_all"]?.let { p ->
                                patch.merge("$.specialTickets", p, overwriteExisting = false)
                            }

                        }
                        if (plan.unlockGardenAndMoto) {
                            presets["item_unlock_all"]?.let { p ->
                                patch.merge("$.itemUnlock", p, overwriteExisting = false)
                            }
                            presets["hand_styles_all"]?.let { p ->
                                patch.merge("$.handStyleIndexList", p, overwriteExisting = false)
                            }

                        }
                        if (plan.fullMythicWeapons) {
                            val mythicPreset = presets["mythic_weapons_all"] as? JsonArray
                            if (mythicPreset != null) {
                                val cleanedMythics = normalizeAndMergeMythicWeapons(
                                    existing = parsedItem.get("mythicWeapons") as? JsonArray,
                                    preset = mythicPreset
                                )
                                patch.set("$.mythicWeapons", cleanedMythics)

                            }
                        }
                        if (plan.fullJewelry) {
                            val jKey = if (isModern) "jewelry_modern" else "jewelry_legacy"
                            presets[jKey]?.let { p ->
                                patch.merge("$.jewelryData", p, overwriteExisting = true)

                            }
                        }
                        val minified = validateAndMinifyJson(patch.result().toString(), fileName)
                        val encoded = encryptAndVerifyRoundTrip(profile, codec, minified, raw, fileName)
                        batch.putJson(itemPath, encoded, patch.original, patch.result())
                    }
                }
            }

            suspend fun patchEvolution(batch: SaveDraft, flags: MutableMap<String, Int>) {
                // Step 3: weapon_evolution_data_<UID>_.data(.new)
                if (plan.fullWeaponEvolutions) {
                    val wePath = t.weaponEvolutionFile
                    if (wePath != null) {
                        val fileName = File(wePath).name
                        val codec = if (isModernPath(wePath)) "sk_aes_v2" else "sk_des_default"

                        val raw = batch.read(wePath)
                        val source = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                        val patch = ShardPatch(source)
                        val wePreset = presets["weapon_evolutions_all"] as? JsonObject
                        wePreset?.let { p ->
                            val filtered = SoulKnightOwnershipProtection.filterWeaponEvolutions(
                                preset = p,
                                skipProtected = plan.skipProtectedOwnershipItems
                            )
                            patch.merge("$.weapons", filtered, overwriteExisting = true)
                        }
                        val minified = validateAndMinifyJson(patch.result().toString(), fileName)
                        val encoded = encryptAndVerifyRoundTrip(profile, codec, minified, raw, fileName)
                        batch.putJson(wePath, encoded, patch.original, patch.result())
                    }
                }
            }

            suspend fun patchStatistics(batch: SaveDraft, flags: MutableMap<String, Int>) {
                // Step 4: statistic_<UID>_.data(.new) -> Forge Table + Game Mode / Lobby / Tier Unlocks
                if (plan.touchesStatisticData) {
                    val statPath = t.statisticFile
                    if (statPath != null) {
                        val fileName = File(statPath).name
                        val codec = if (isModernPath(statPath)) "sk_aes_v2" else "sk_des_statistic"

                        val raw = batch.read(statPath)
                        val source = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                        val patch = ShardPatch(source)
                        val parsedRoot = patch.original
                        if (plan.unlockAllForgeWeapons) {
                            val preset = requireNotNull(presets["forge_weapons_all"] as? JsonObject)
                            val result = parsedRoot.withForgeWeapons(preset)
                            patch.set("$.object2ObtainTime", result.getValue("object2ObtainTime"))
                            patch.set("$.StatisticsData", result.getValue("StatisticsData"))
                        }

                        if (plan.unlockAllGameModes) {
                            patch.applyModeProgress(presets)
                        }

                        val minified = validateAndMinifyJson(patch.result().toString(), fileName)
                        val encoded = encryptAndVerifyRoundTrip(profile, codec, minified, raw, fileName)
                        batch.putJson(statPath, encoded, patch.original, patch.result())
                    }
                }
            }

            suspend fun patchSeason(batch: SaveDraft, flags: MutableMap<String, Int>) {
                // Step 5: season_data_<UID>_.data(.new)
                if (plan.touchesSeasonData) {
                    val seasonPath = t.seasonFile
                    if (seasonPath != null) {
                        val fileName = File(seasonPath).name
                        val isModern = isModernPath(seasonPath)
                        val codec = if (isModern) "sk_aes_v2" else "sk_des_default"

                        val raw = batch.read(seasonPath)
                        val source = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                        val patch = ShardPatch(source)
                        val parsedSeason = patch.original

                        if (plan.editSeasonCoins) {
                            val c = checkNotNull(plan.seasonCoinsValue).coerceIn(0L, 99_999_999L)
                            val existingCum = (parsedSeason.get("cumulativeCoinCount") as? JsonPrimitive)?.longOrNull ?: 0L
                            patch.set("$.coin", JsonPrimitive(c))
                            patch.set("$.cumulativeCoinCount", JsonPrimitive(maxOf(existingCum, c)))

                        }
                        if (plan.fullSeasonChipsAndSkills) {
                            val chipKey = if (isModern) "season_chips_modern" else "season_chips_legacy"
                            val chipPreset = presets[chipKey]
                            chipPreset?.let { p ->
                                patch.merge("$.chips",
                                    p,
                                    overwriteExisting = true,
                                    dedupeKey = "chipName"
                                )
                            }
                            for (skillField in listOf(
                                "$.hasUnlockTroop2SkillHaste",
                                "$.hasUnlockTroop2SkillFrostBurst",
                                "$.hasUnlockTroop2SkillShield",
                                "$.hasUnlockTroop2SkillPowerUp",
                                "$.hasUnlockTroop2SkillBonus"
                            )) {
                                patch.set(skillField, JsonPrimitive(true))
                            }

                        }
                        if (plan.unlockAllGameModes) {
                            val curMecha = (parsedSeason.get("mechaUnlockProgress") as? JsonPrimitive)?.intOrNull ?: 0
                            val curTroopDiff = (parsedSeason.get("troop2UnlockedDifficulty") as? JsonPrimitive)?.intOrNull ?: 0
                            patch.set("$.mechaUnlockProgress", JsonPrimitive(maxOf(curMecha, 1)))
                            patch.set("$.troop2UnlockedDifficulty", JsonPrimitive(maxOf(curTroopDiff, 3)))

                        }

                        val minified = validateAndMinifyJson(patch.result().toString(), fileName)
                        val encoded = encryptAndVerifyRoundTrip(profile, codec, minified, raw, fileName)
                        batch.putJson(seasonPath, encoded, patch.original, patch.result())
                    }
                }
            }

            suspend fun patchEscape(batch: SaveDraft, flags: MutableMap<String, Int>) {
                // Step 6: escape_season_data_<UID>_.data(.new)
                if (plan.touchesEscapeSeasonData) {
                    val existingEscPath = t.escapeSeasonFile
                    val shouldAutoCreate = existingEscPath == null && plan.autoCreateMissingModeFiles && scan.selectedUid.isNotBlank()
                    val escPath = existingEscPath ?: if (shouldAutoCreate) {
                        val ext = if (scan.preferModernFormat) ".data.new" else ".data"
                        "${scan.filesDir}/escape_season_data_${scan.selectedUid}_$ext"
                    } else null

                    if (escPath != null) {
                        val fileName = File(escPath).name
                        val isModern = isModernPath(escPath)
                        val codec = if (isModern) "sk_aes_v2" else "sk_des_default"

                        val raw = if (shouldAutoCreate) ByteArray(0) else batch.read(escPath)
                        val source = if (shouldAutoCreate) {
                            MINIMAL_ESCAPE_TEMPLATE
                        } else {
                            rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                        }
                        val patch = ShardPatch(source)
                        val parsedEsc = patch.original

                        if (plan.editEscapeMoney) {
                            val m = checkNotNull(plan.escapeMoneyValue).coerceIn(0L, 99_999_999L)
                            val existingEarned = (parsedEsc.get("totalIronMoneyEarned") as? JsonPrimitive)?.longOrNull ?: 0L
                            patch.set("$.money", JsonPrimitive(m))
                            patch.set("$.totalIronMoneyEarned", JsonPrimitive(maxOf(existingEarned, m)))

                        }
                        if (plan.expandEscapeStorage) {
                            // Never shrink an already larger container to avoid losing items stored in higher slot indices
                            val curBag = ((parsedEsc.get("playerBag") as? JsonObject)?.get("slotCount") as? JsonPrimitive)?.intOrNull ?: 0
                            val curWarehouse = ((parsedEsc.get("warehouse") as? JsonObject)?.get("slotCount") as? JsonPrimitive)?.intOrNull ?: 0
                            val curSafe = ((parsedEsc.get("safeSlots") as? JsonObject)?.get("slotCount") as? JsonPrimitive)?.intOrNull ?: 0
                            val targetBag = maxOf(curBag, 70)
                            val targetWarehouse = maxOf(curWarehouse, 320)
                            val targetSafe = maxOf(curSafe, 2)
                            patch.set("$.playerBag.slotCount", JsonPrimitive(targetBag))
                            patch.set("$.warehouse.slotCount", JsonPrimitive(targetWarehouse))
                            patch.set("$.safeSlots.slotCount", JsonPrimitive(targetSafe))

                        }
                        if (plan.unlockEscapeMapsAndBase) {
                            patch.set("$.hasEscapedTutorial", JsonPrimitive(true))
                            val escScenes = presets["escape_scenes_all"]
                            escScenes?.let { p ->
                                patch.merge("$.visitedEscapeSceneNames", p, overwriteExisting = false)
                            }
                            val escBeacons = presets["escape_beacons_all"]
                            escBeacons?.let { p ->
                                patch.merge("$.activatedBeacons", p, overwriteExisting = false)
                            }
                            val escHeroesKey = if (isModern) "escape_heroes_all" else "escape_heroes_legacy"
                            val escHeroes = presets[escHeroesKey] ?: presets["escape_heroes_all"]
                            escHeroes?.let { p ->
                                patch.merge("$.unlockedHeroes", p, overwriteExisting = false)
                                patch.merge("$.rescuedHeroes", p, overwriteExisting = false)
                            }
                            val escNpcs = presets["escape_npcs_all"]
                            escNpcs?.let { p ->
                                patch.merge("$.rescuedNpcIds", p, overwriteExisting = false)
                            }
                            val presetBuildings = presets["escape_buildings_max"] as? JsonArray
                            if (presetBuildings != null) {
                                val curBuildings = (parsedEsc.get("buildings") as? JsonArray)
                                    ?.mapNotNull { it as? JsonObject }
                                    ?.associateBy { (it["buildingName"] as? JsonPrimitive)?.content.orEmpty() }
                                    .orEmpty()
                                val smartBuildings = JsonArray(presetBuildings.map { el ->
                                    val obj = el as? JsonObject ?: return@map el
                                    val bName = (obj["buildingName"] as? JsonPrimitive)?.content.orEmpty()
                                    val wantLvl = (obj["level"] as? JsonPrimitive)?.intOrNull ?: 1
                                    val curLvl = (curBuildings[bName]?.get("level") as? JsonPrimitive)?.intOrNull ?: 0
                                    JsonObject(obj + ("level" to JsonPrimitive(maxOf(curLvl, wantLvl))) + ("initialized" to JsonPrimitive(true)))
                                })
                                patch.merge("$.buildings", smartBuildings, overwriteExisting = true, dedupeKey = "buildingName")
                            }
                            val escUpgrades = presets["escape_upgrade_blueprints_all"]
                            escUpgrades?.let { p ->
                                patch.merge("$.upgradeBlueprints", p, overwriteExisting = true, dedupeKey = "id")
                            }

                        }
                        if (plan.unlockEscapeCraftBlueprints) {
                            val craftBps = presets["escape_craft_blueprints_all"]
                            craftBps?.let { p ->
                                patch.merge("$.unlockedCraftBlueprintIds", p, overwriteExisting = false)

                            }
                        }

                        val minified = validateAndMinifyJson(patch.result().toString(), fileName)
                        val encoded = encryptAndVerifyRoundTrip(profile, codec, minified, raw, fileName)
                        batch.putJson(escPath, encoded, patch.original.takeUnless { shouldAutoCreate }, patch.result())
                        if (shouldAutoCreate) {
                            flags["${scan.selectedUid}_has_escape_season_data"] = 1
                        }

                    }
                }
            }

            suspend fun patchMonsters(batch: SaveDraft, flags: MutableMap<String, Int>) {
                // Step 7: monsrise_data_<UID>_.data(.new)
                if (plan.touchesMonsriseData) {
                    val existingMonsPath = t.monsriseFile
                    val shouldAutoCreate = existingMonsPath == null && plan.autoCreateMissingModeFiles && scan.selectedUid.isNotBlank()
                    val monsPath = existingMonsPath ?: if (shouldAutoCreate) {
                        val ext = if (scan.preferModernFormat) ".data.new" else ".data"
                        "${scan.filesDir}/monsrise_data_${scan.selectedUid}_$ext"
                    } else null

                    if (monsPath != null) {
                        val fileName = File(monsPath).name
                        val codec = if (isModernPath(monsPath)) "sk_aes_v2" else "sk_des_default"

                        val raw = if (shouldAutoCreate) ByteArray(0) else batch.read(monsPath)
                        val source = if (shouldAutoCreate) {
                            MINIMAL_MONSRISE_TEMPLATE
                        } else {
                            rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                        }
                        val patch = ShardPatch(source)
                        val parsedMons = patch.original

                        if (plan.fullMonsterRise) {
                            val monsPreset = presets["monsrise_monsters_all"]
                            monsPreset?.let { p ->
                                patch.merge("$.CollectedMonsters", p, overwriteExisting = true)
                            }
                            val embPreset = presets["monsrise_emblems_all"]
                            embPreset?.let { p ->
                                patch.merge("$.CollectedEmblems", p, overwriteExisting = true)
                            }

                            val stagesPreset = presets["monsrise_unlocked_contents_all"]
                            stagesPreset?.let { p ->
                                patch.merge("$.unlockedContents", p, overwriteExisting = false)
                            }
                            val curPve = (parsedMons.get("pveGameTimes") as? JsonPrimitive)?.intOrNull ?: 0
                            patch.set("$.pveGameTimes", JsonPrimitive(maxOf(curPve, 1)))

                        }

                        val minified = validateAndMinifyJson(patch.result().toString(), fileName)
                        val encoded = encryptAndVerifyRoundTrip(profile, codec, minified, raw, fileName)
                        batch.putJson(monsPath, encoded, patch.original.takeUnless { shouldAutoCreate }, patch.result())
                        if (shouldAutoCreate) {
                            flags["${scan.selectedUid}_has_monsrise_data"] = 1
                        }

                    }
                }
            }

            suspend fun patchMisc(batch: SaveDraft, flags: MutableMap<String, Int>) {
                // Step 8: misc_data_<UID>_.data(.new) -> 11 Kill Effects
                if (plan.fullKillEffects) {
                    val existingMiscPath = t.miscFile
                    val shouldAutoCreate = existingMiscPath == null && plan.autoCreateMissingModeFiles && scan.selectedUid.isNotBlank()
                    val miscPath = existingMiscPath ?: if (shouldAutoCreate) {
                        val ext = if (scan.preferModernFormat) ".data.new" else ".data"
                        "${scan.filesDir}/misc_data_${scan.selectedUid}_$ext"
                    } else null

                    if (miscPath != null) {
                        val fileName = File(miscPath).name
                        val codec = if (isModernPath(miscPath)) "sk_aes_v2" else "sk_des_default"

                        val raw = if (shouldAutoCreate) ByteArray(0) else batch.read(miscPath)
                        val source = if (shouldAutoCreate) {
                            MINIMAL_MISC_TEMPLATE
                        } else {
                            rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                        }
                        val patch = ShardPatch(source)
                        val kePreset = presets["kill_effects_all"] as? JsonArray
                        kePreset?.let { p ->
                            val filtered = SoulKnightOwnershipProtection.filterKillEffects(
                                preset = p,
                                skipProtected = plan.skipProtectedOwnershipItems
                            )
                            patch.merge("$.unlockedKillEffectIds", filtered, overwriteExisting = false)
                        }
                        val minified = validateAndMinifyJson(patch.result().toString(), fileName)
                        val encoded = encryptAndVerifyRoundTrip(profile, codec, minified, raw, fileName)
                        batch.putJson(miscPath, encoded, patch.original.takeUnless { shouldAutoCreate }, patch.result())
                        if (shouldAutoCreate) {
                            flags["${scan.selectedUid}_has_misc_data"] = 1
                        }

                    }
                }
            }

            // Each task owns its draft and flags. No shared map mutations, no writes before confirmation.
            val workers = listOf(
                ::patchGame, ::patchItems, ::patchEvolution, ::patchStatistics,
                ::patchSeason, ::patchEscape, ::patchMonsters, ::patchMisc
            )
            val parts = coroutineScope {
                workers.map { worker ->
                    async(Dispatchers.Default) {
                        val part = coordinator.draft(scan)
                        val flags = linkedMapOf<String, Int>()
                        worker(part, flags)
                        part to flags
                    }
                }.awaitAll()
            }
            for ((part, flags) in parts) {
                batch.append(part)
                createdPrefsFlags.putAll(flags)
            }

            // Step 9: Enable playerprefs flags for any auto-created mode files
            if (createdPrefsFlags.isNotEmpty()) {
                formatSyncer.setPrefsIntFlags(profile, scan.packageName, createdPrefsFlags, readPrefs = batch::read) { path, bytes ->
                    batch.put(path, bytes)
                }.getOrThrow()
            }

            if (plan.autoCreateSkdbBackup && batch.files.isNotEmpty()) {
                t.allExisting().forEach { batch.read(it) }
            }
            QuickPreview(batch, plan, skipped)
        }
    }

    suspend fun applyPreview(preview: QuickPreview): Result<QuickModApplyResult> = withContext(Dispatchers.IO) {
        runCatching {
            val env = session.environment(refresh = true)
            check(preview.packageName == env.pkg && env.pkg in env.installed) { accountChanged() }
            val draft = preview.draft
            val profile = checkNotNull(loadSoulKnightBundle()).profile
            val count = preview.files.size
            val summary = applySummary(count, preview.skipped)
            var path: String? = null
            val backup: ((Map<String, RollbackEntry>, String) -> Unit)? =
                if (preview.backup) { originals, id ->
                    path = createQuickSkdbBackup(draft.scan, profile, originals, id)
                } else null
            val session = coordinator.commit(draft, summary.substringBefore('\n'), backup = backup)
            QuickModApplyResult(count, listOf(summary), session?.entries.orEmpty(), session, path, preview.skipped)
        }
    }

    suspend fun loadRollbackHistory(): List<QuickRollbackSession> = withContext(Dispatchers.IO) {
        // Leave a malformed index intact. Mutating operations always use the strict loader.
        runCatching { rollbackStore.load(forDisplay = true) }.getOrDefault(emptyList())
    }

    suspend fun liveTarget(profile: GameProfile, pkg: String): QuickModScanResult = withContext(Dispatchers.IO) {
        require(pkg in profile.packages) { accountChanged() }
        scanTargetState(null, pkg).also { check(it.hasRoot && it.packageName == pkg) { accountChanged() } }
    }

    internal suspend fun syncStagedGame(draft: SaveDraft, profile: GameProfile, manual: Boolean = false) {
        val target = draft.scan
        val games = draft.files.filter {
            val name = File(it.path).name
            name.equals("game.data", true) || matchUidShardFile(name)?.first.equals("game", true)
        }
        if (games.isEmpty()) return
        check(games.size == 1) { accountChanged() }
        val path = games.single().path
        val text = rustCore.decryptBytes(profile, "sk_xor", draft.read(path)).toString(Charsets.UTF_8)
        val scope = if (manual) {
            val original = checkNotNull(draft.original(path)) { staleSaveMessage() }
            val before = rustCore.decryptBytes(profile, "sk_xor", original).toString(Charsets.UTF_8)
            GamePrefsScope.Changed(json.parseToJsonElement(before) as JsonObject)
        } else GamePrefsScope.Restore
        formatSyncer.syncGameDataToPlayerPrefs(text, profile, target.packageName, path, target.selectedUid,
            scope = scope, readPrefs = draft::read, writePrefs = { p, bytes -> draft.put(p, bytes) }).getOrThrow()
    }

    suspend fun switchToClassicFormat(profile: GameProfile, target: QuickModScanResult, path: String) =
        withContext(Dispatchers.IO) {
            runCatching {
                val draft = coordinator.draft(target)
                val result = formatSyncer.switchToClassicFormat(draft, profile, target.packageName, path).getOrThrow()
                coordinator.commit(draft, bi("Chuyển định dạng cũ", "Switch to classic format"), retain = false)
                result
            }
        }

    suspend fun restoreLatestMovedNewFormat(profile: GameProfile, target: QuickModScanResult, path: String) =
        withContext(Dispatchers.IO) {
            runCatching {
                val draft = coordinator.draft(target)
                val result = formatSyncer.restoreLatestMovedNewFormat(draft, profile, target.packageName, path).getOrThrow()
                coordinator.commit(draft, bi("Khôi phục định dạng mới", "Restore modern format"))
                result
            }
        }

    suspend fun saveManual(
        profile: GameProfile, target: QuickModScanResult, path: String, original: ByteArray, bytes: ByteArray,
        forceStop: Boolean, retain: Boolean
    ): QuickRollbackSession? = withContext(Dispatchers.IO) {
        val draft = coordinator.draft(target)
        check(draft.read(path).contentEquals(original)) { staleSaveMessage() }
        draft.put(path, bytes)
        val sk = profile.id == "chillyroom.soul_knight"
        if (sk) syncStagedGame(draft, profile, manual = true)
        coordinator.commit(draft, bi("Sửa thủ công", "Manual edit") + " · " + File(path).name,
            soulKnight = sk, forceStop = forceStop, retain = retain)
    }

    suspend fun previewRestore(profile: GameProfile, target: QuickModScanResult, files: Map<String, ByteArray>): RestorePreview =
        withContext(Dispatchers.IO) {
            target.installedGameVersion.requireWritable()
            val sk = profile.id == "chillyroom.soul_knight"
            check(sk)
            coordinator.validateRestorePaths(target, files.keys)
            val draft = coordinator.draft(target)
            val uid = target.selectedUid
            for ((path, bytes) in files) {
                if (sk && path == target.targets.prefsFile && uid.isNotBlank()) {
                    val nodes = SoulKnightFormatSyncer.parsePrefsNodes(bytes)
                    check(nodes.keys.any { it.startsWith("${uid}_", true) }) { accountChanged() }
                    formatSyncer.clonePrefsBetweenUids(profile, target.packageName, uid, uid,
                        target.preferModernFormat, bytes, readPrefs = draft::read,
                        writePrefs = { p, xml -> draft.put(p, xml) }).getOrThrow()
                } else draft.put(path, bytes)
            }
            if (sk) syncStagedGame(draft, profile)
            RestorePreview(draft, files.keys)
        }

    suspend fun applyRestore(preview: RestorePreview): Int = withContext(Dispatchers.IO) {
            val env = session.environment(refresh = true)
            check(env.pkg == preview.packageName && env.pkg in env.installed) { accountChanged() }
            coordinator.commit(preview.draft, bi("Khôi phục .skdb", "Restore .skdb"))
            preview.draft.files.size
        }

    suspend fun undoManual(profile: GameProfile, pkg: String, id: String) = withContext(Dispatchers.IO) {
        val target = liveTarget(profile, pkg)
        val current = rollbackStore.load().single { it.id == id }
        if (profile.id == "chillyroom.soul_knight") {
            rollbackSession(current, target).getOrThrow()
        } else {
            check(current.matches(target)) { accountChanged() }
            val draft = coordinator.draft(target)
            restoreOriginals(current.entries, draft::read) { path, bytes -> draft.put(path, bytes) }
            coordinator.commit(draft, current.summary, soulKnight = false, retain = false, undo = current)
        }
        Unit
    }

    suspend fun rollbackSession(
        session: QuickRollbackSession,
        selected: QuickModScanResult
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val current = rollbackStore.load().singleOrNull { it.id == session.id }
            check(current != null && current.missingCount == 0) {
                bi("Thiếu hoặc hỏng bản gốc. Hãy tìm bản .skdb trong Sao lưu.",
                    "Missing or damaged original. Look for a .skdb in Backups.")
            }
            check(current == session && current.matches(selected)) { accountChanged() }
            val live = scanTargetState(null, session.packageName)
            check(current.matches(live) && live.filesDir == selected.filesDir &&
                live.detectedActiveUid.equals(selected.detectedActiveUid, ignoreCase = true)) { accountChanged() }
            for (entry in current.entries) {
                val file = File(entry.targetPath)
                val shard = matchUidShardFile(file.name)
                check(file.name !in setOf("", ".", "..") &&
                    (file.parent == live.filesDir || entry.targetPath == live.targets.prefsFile) &&
                    (shard == null || shard.second.equals(current.uid, ignoreCase = true)) &&
                    (current.uid.isBlank() || !defaultShadowShardRegex.matches(file.name))) {
                    accountChanged()
                }
                if (entry.appliedHash == null) {
                    // v1.3.2 did not record content hashes. Refuse a newer target even for old sessions.
                    val stat = rootProber.buildToolCommand("stat", "-c %Y ${ShellEscaper.quote(entry.targetPath)}")
                    val modified = rootProber.execRoot(stat).stdout.firstOrNull()?.trim()?.toLongOrNull()
                    check(modified != null && modified <= current.timestampMs / 1000) {
                        bi("Tệp đã thay đổi hoặc không xác định được thời điểm sửa. Hãy kiểm tra bản .skdb.",
                            "The file changed or its timestamp is unavailable. Review your .skdb.")
                    }
                }
            }
            val draft = coordinator.draft(live)
            restoreOriginals(current.entries, draft::read) { path, bytes -> draft.put(path, bytes) }
            coordinator.commit(draft, current.summary, retain = false, undo = current)
            draft.files.size
        }
    }

    private fun accountChanged() = bi(
        "Tài khoản hoặc tệp đích đã thay đổi. Hãy quét lại và chọn đúng UID.",
        "The account or target changed. Rescan and select the correct UID."
    )

    suspend fun launchGame(packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (packageName.isBlank()) return@withContext false
        val direct = runCatching {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return@runCatching false
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            true
        }.getOrDefault(false)
        if (direct) return@withContext true
        rootProber.execRoot("monkey -p ${ShellEscaper.quote(packageName)} -c android.intent.category.LAUNCHER 1").isSuccess
    }

    private fun createQuickSkdbBackup(
        scan: QuickModScanResult,
        profile: GameProfile,
        originals: Map<String, RollbackEntry>,
        id: String
    ): String {
        val targets = scan.targets
        val paths = targets.allExisting()
        check(paths.isNotEmpty() && originals.keys == paths.toSet())
        val expected = paths.associate { targets.archiveName(it) to originals.getValue(it).originalHash!! }
        check(expected.size == paths.size)
        val gameFiles = paths.filterNot { it == targets.prefsFile }.associate {
            File(it).name to File(originals.getValue(it).snapshotPath)
        }
        val prefs = targets.prefsFile
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val uidTag = scan.selectedUid.ifBlank { "guest" }
        val dir = storagePaths.getBackupsDir()
        val file = File(dir, "auto_UID_${uidTag}_${ts}_${id.takeLast(12)}${RustCoreEngine.SKDB_EXTENSION}")
        dir.requireBackupSpace(originals.values.sumOf { File(it.snapshotPath).length() }, originals.size)
        val pending = File(dir, "$id.pending")
        try {
            rustCore.createBackupFromStaging(
                targetFile = pending,
                profile = profile,
                packageName = scan.packageName,
                stagedGameFiles = gameFiles,
                sharedPrefsFileName = prefs?.let { File(it).name },
                stagedSharedPrefsFile = prefs?.let { File(originals.getValue(it).snapshotPath) },
                sanitizeAccountData = false,
                appVersion = context.editorVersion()
            )
            val info = rustCore.inspectBackup(pending)
            check(info.manifest?.packageName == scan.packageName && info.manifest?.gameProfileId == profile.id)
            verifyQuickBackup(info, expected) { rustCore.verifyAndReadEntry(pending, it) }
            check(!file.exists() && pending.renameTo(file)) {
                bi("Không lưu được gói .skdb.", "Could not save the .skdb archive.")
            }
            return file.absolutePath
        } finally {
            pending.delete()
        }
    }

    private suspend fun readInventoryFish(profile: GameProfile, path: String?): Long? {
        if (path == null) return null
        return runCatching {
            val codec = if (isModernPath(path)) "sk_aes_v2" else "sk_des_default"
            val raw = rootBackend.readBytes(path).getOrThrow()
            val text = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
            (json.parseToJsonElement(text) as? JsonObject)?.inventoryFishChips()
        }.getOrNull()
    }

    private suspend fun QuickModScanResult.withGameDetails(
        profile: GameProfile,
        catalog: com.dmedit.core.model.ItemCatalog?
    ): QuickModScanResult {
        val gamePath = targets.gameFile
        val parsed = if (gamePath != null) {
            runCatching {
                val raw = rootBackend.readBytes(gamePath).getOrThrow()
                val text = rustCore.decryptBytes(profile, "sk_xor", raw).toString(Charsets.UTF_8)
                json.parseToJsonElement(text) as? JsonObject
            }.getOrNull()
        } else {
            null
        }
        val liveKeys = (parsed?.get("heroUnlock") as? JsonObject)?.keys?.toList().orEmpty()
        val livePetsCount = (parsed?.get("petUnlock") as? JsonObject)?.size?.takeIf { it > 0 } ?: 59
        val keys = liveKeys.ifEmpty {
            catalog?.items?.filterValues { it.category == "hero" }?.keys?.toList().orEmpty()
        }
        val heroes = keys.map { key ->
            val item = catalog?.items?.get(key)
            HeroOption(
                key = key,
                displayName = item?.nameVi ?: key,
                nameEn = item?.nameEn ?: key
            )
        }
        return copy(availableHeroes = heroes, availablePetsCount = livePetsCount)
    }

    suspend fun loadCurrentPresetCounts(): PresetCounts = withContext(Dispatchers.IO) {
        val bundle = profileRepository.getSoulKnightBundle()
        val revision = profileRepository.presetRevision.value
        val presets = profileRepository.loadPresetPack(bundle, SOUL_KNIGHT_PRESET_PATH)
        session.counts.get(bundle.profile.id, revision) { computePresetCounts(presets) } ?: PresetCounts()
    }

    private fun computePresetCounts(presets: Map<String, JsonElement>): PresetCounts {
        fun objSize(key: String, fallback: Int): Int = (presets[key] as? JsonObject)?.size ?: fallback
        fun arrSize(key: String, fallback: Int): Int = (presets[key] as? JsonArray)?.size ?: fallback
        return PresetCounts(
            materials = (presets["materials_all"] as? JsonObject)?.keys?.count(::isBulkMaterial) ?: 149,
            seeds = objSize("seeds_all", 47),
            blueprints = objSize("blueprints_modern", 294),
            tickets = objSize("token_tickets_all", 229),
            mythicWeapons = arrSize("mythic_weapons_all", 28),
            jewelry = objSize("jewelry_modern", 15),
            weaponEvolutions = objSize("weapon_evolutions_all", 190),
            forgeWeapons = objSize("forge_weapons_all", 1083),
            seasonChips = arrSize("season_chips_modern", 20),
            monsters = objSize("monsrise_monsters_all", 25),
            emblems = objSize("monsrise_emblems_all", 35),
            monsterStages = arrSize("monsrise_unlocked_contents_all", 28),
            killEffects = arrSize("kill_effects_all", 11),
            escapeScenes = arrSize("escape_scenes_all", 6),
            escapeBeacons = arrSize("escape_beacons_all", 4),
            escapeHeroes = arrSize("escape_heroes_all", 41),
            escapeNpcs = arrSize("escape_npcs_all", 2),
            escapeBuildings = arrSize("escape_buildings_max", 7),
            escapeUpgrades = arrSize("escape_upgrade_blueprints_all", 22),
            escapeCraftBlueprints = arrSize("escape_craft_blueprints_all", 83)
        )
    }

    companion object {
        const val SOUL_KNIGHT_PRESET_PATH = "presets/full_resources_80900.json"
        const val MAX_GEMS = 2_000_000_000L
        const val MAX_FISH_CHIPS = 999_999L
        const val MAX_SEASON_COINS = 99_999_999L
        const val MAX_ESCAPE_MONEY = 99_999_999L
        const val DEFAULT_ESCAPE_DEATHBOX_JSON =
            """{"hasDeathBox":false,"sceneName":"","x":0.0,"y":0.0,"z":0.0,"items":{"slotCount":0,"slots":[]}}"""

        private val pidUidShardFileRegex = Regex(
            "^([a-z0-9_]+)_(pid_[a-z0-9]+_[0-9]+)_(\\.data(?:\\.(?:new|rij))?)$",
            RegexOption.IGNORE_CASE
        )

        private val uidShardFileRegex = Regex(
            "^([a-z0-9_]+)_([0-9]+|[0-9a-z][0-9a-z-]{5,63})_(\\.data(?:\\.(?:new|rij))?)$",
            RegexOption.IGNORE_CASE
        )

        internal data class UidResolution(
            val availableUids: List<String>,
            val detectedActiveUid: String,
            val chosenUid: String
        )

        fun matchUidShardFile(name: String): Triple<String, String, String>? {
            val m = pidUidShardFileRegex.matchEntire(name)
                ?: uidShardFileRegex.matchEntire(name)
                ?: return null
            val base = m.groupValues[1]
            val uid = m.groupValues[2]
            val ext = m.groupValues[3]
            if (uid.equals("LOCAL", ignoreCase = true)) return null
            if (uid.none { it.isDigit() }) return null
            return Triple(base, uid, ext)
        }

        internal fun resolveUidSelection(
            activeUidHint: String?,
            observedUids: List<String>,
            fileNames: Set<String>,
            filesByMtimeDesc: List<String>,
            preferredUid: String?,
            previousActive: String? = null
        ): UidResolution {
            val uidByLower = linkedMapOf<String, String>()
            fun addUid(raw: String?) {
                val normalized = SoulKnightFormatSyncer.normalizeUidValue(raw) ?: return
                uidByLower.putIfAbsent(normalized.lowercase(), normalized)
            }

            val normalizedHint = SoulKnightFormatSyncer.normalizeUidValue(activeUidHint)
            addUid(normalizedHint)

            var recentFileUid: String? = null
            filesByMtimeDesc.forEach { name ->
                matchUidShardFile(name)?.second?.let { uid ->
                    addUid(uid)
                    if (recentFileUid == null) recentFileUid = uidByLower[uid.lowercase()]
                }
            }

            observedUids.forEach { addUid(it) }
            fileNames.forEach { name ->
                matchUidShardFile(name)?.second?.let { addUid(it) }
            }

            val availableUids = if (uidByLower.isEmpty()) listOf("") else uidByLower.values.toList()
            val detectedActiveUid = normalizedHint?.let { uidByLower[it.lowercase()] ?: it }
                ?: recentFileUid
                ?: ""

            val switched = previousActive != null && !detectedActiveUid.equals(previousActive, true)
            val matchedPreferred = preferredUid?.takeUnless { switched }?.let { pref ->
                if (pref.isBlank()) {
                    "".takeIf { "" in availableUids }
                } else {
                    uidByLower[pref.lowercase()]
                }
            }

            val chosenUid = when {
                matchedPreferred != null -> matchedPreferred
                detectedActiveUid.isNotBlank() && availableUids.any { it.equals(detectedActiveUid, ignoreCase = true) } ->
                    availableUids.first { it.equals(detectedActiveUid, ignoreCase = true) }
                availableUids.any { it.isNotBlank() } -> availableUids.first { it.isNotBlank() }
                else -> ""
            }

            return UidResolution(
                availableUids = availableUids,
                detectedActiveUid = detectedActiveUid,
                chosenUid = chosenUid
            )
        }

        internal const val MINIMAL_ESCAPE_TEMPLATE =
            """{"version":1,"maxRaidSessionId":1,"money":0,"playerBag":{"slotCount":30,"slots":[]},"safeSlots":{"slotCount":1,"slots":[]},"weaponSlots":{"slotCount":2,"slots":[]},"consumableSlots":{"slotCount":3,"slots":[]},"bagSlots":{"slotCount":1,"slots":[]},"armorSlots":{"slotCount":1,"slots":[]},"talismanSlots":{"slotCount":1,"slots":[]},"warehouse":{"slotCount":120,"slots":[]},"deathBox":{"hasDeathBox":false,"sceneName":"","x":0.0,"y":0.0,"z":0.0,"items":{"slotCount":0,"slots":[]}},"buildings":[],"upgradeBlueprints":[],"unlockedCraftBlueprintIds":[],"pendingCraftBlueprintItemIds":[],"unlockedHeroes":[],"rescuedHeroes":[],"rescuedNpcIds":[],"achievedNodeKeys":[],"markedItemIds":[],"activatedBeacons":[],"submittedBeacons":[],"builtBridgeKeys":[],"visitedEscapeSceneNames":[],"firstKilledEnemySpawnerKeys":[],"explorerTreasureMapLastClaimDay":-1,"hasEscapedTutorial":true,"selectedHeroInitialized":true,"selectedHero":0,"selectedSkin":0,"selectedSkill":0,"recentSkinByHero":{},"hasPendingHeroLoss":false,"pendingHeroLossHero":-1,"totalIronMoneyEarned":0,"escapeGoldCupClaimedRewardLevel":0,"hasPlayedEndScene":false}"""
        internal const val MINIMAL_MONSRISE_TEMPLATE =
            """{"version":1,"lastCharacterIdx":0,"lastCharacterSkinIdx":0,"maxClearLevel":0,"lastLevelIndex":0,"unlockedContents":[],"pveGameTimes":1,"usingTeamIdx":0,"monsterTeams":[],"weeklyExchangeTimeRecord":{},"weeklyExchangeRecords":[],"monsterShopUniqueSeed":100000,"monsterChestOpenTimesTotal":0,"monsterChestOpenTimesDaily":0,"CollectedMonsters":{},"replayList":[],"CollectedEmblems":{}}"""
        internal const val MINIMAL_MISC_TEMPLATE =
            """{"returningEventStartTimestamp":0,"returningEventCurrentDay":0,"returningEventLastUnlockDate":"","isReturnPlayerInit":false,"returnPlayerTrailHero":-1,"returnPlayerTrailHeroStartTimestamp":0,"returnPlayerFactorCount":0,"returnPlayerRewardList":[],"returnPlayerRewardList790":[],"returnPlayerSelectSkinName":"","lastCheckInDay":0,"lastPopupGameFinishDay":0,"currentReturnCount":0,"hasGetFactorJuly":false,"hasGetFactorAugust":false,"unlockedKillEffectIds":[],"equippedKillEffectIdByScene":[]}"""

        /**
         * Deduplicates existing mythic weapon entries by `id`, removes out-of-range phantom IDs
         * (e.g., corrupted ID 28 or duplicates from older presets), and merges all valid preset entries.
         */
        internal fun normalizeAndMergeMythicWeapons(
            existing: JsonArray?,
            preset: JsonArray
        ): JsonArray {
            val validPresetIds = preset.mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.intOrNull }.toSet()
            val maxValidId = validPresetIds.maxOrNull()?.coerceAtLeast(27) ?: 27
            val byId = linkedMapOf<Int, JsonObject>()
            existing?.forEach { el ->
                val obj = el as? JsonObject ?: return@forEach
                val id = (obj["id"] as? JsonPrimitive)?.intOrNull ?: return@forEach
                if (id !in 0..maxValidId) return@forEach
                val lvl = ((obj["level"] as? JsonPrimitive)?.intOrNull ?: 1).coerceIn(1, 3)
                val prevLvl = (byId[id]?.get("level") as? JsonPrimitive)?.intOrNull ?: 0
                if (lvl >= prevLvl) {
                    byId[id] = JsonObject(obj + ("id" to JsonPrimitive(id)) + ("level" to JsonPrimitive(lvl)))
                }
            }
            preset.forEach { el ->
                val obj = el as? JsonObject ?: return@forEach
                val id = (obj["id"] as? JsonPrimitive)?.intOrNull ?: return@forEach
                if (id < 0) return@forEach
                val targetLvl = ((obj["level"] as? JsonPrimitive)?.intOrNull ?: 3).coerceIn(1, 3)
                val curObj = byId[id]
                val curLvl = (curObj?.get("level") as? JsonPrimitive)?.intOrNull ?: 0
                val mergedLvl = maxOf(curLvl, targetLvl)
                byId[id] = if (curObj != null) {
                    JsonObject(curObj + ("id" to JsonPrimitive(id)) + ("level" to JsonPrimitive(mergedLvl)))
                } else {
                    JsonObject(obj + ("id" to JsonPrimitive(id)) + ("level" to JsonPrimitive(mergedLvl)))
                }
            }
            return JsonArray(byId.entries.sortedBy { it.key }.map { it.value })
        }
    }

    private fun validateAndMinifyJson(doc: String, label: String): String {
        val valRes = rustCore.validateContent(doc, com.dmedit.core.model.DataFormat.JSON)
        check(valRes.isValid) { bi("Kiểm tra cấu trúc JSON thất bại cho $label: ${valRes.errorMessage}", "JSON validation failed for $label: ${valRes.errorMessage}") }
        return rustCore.minifyJson(doc).getOrThrow()
    }

    private fun encryptAndVerifyRoundTrip(
        profile: GameProfile,
        codec: String,
        minifiedJson: String,
        originalRaw: ByteArray,
        label: String
    ): ByteArray {
        val plainBytes = minifiedJson.toByteArray(Charsets.UTF_8)
        val encoded = rustCore.encryptBytes(profile, codec, plainBytes, originalRaw)
        val decodedCheck = rustCore.decryptBytes(profile, codec, encoded)
        check(decodedCheck.contentEquals(plainBytes)) {
            bi(
                "Kiểm chứng mã hóa ngược thất bại cho $label ($codec) — đã hủy ghi để bảo vệ save!",
                "Round-trip encryption verification failed for $label ($codec) — write aborted to protect your save!"
            )
        }
        return encoded
    }

    private suspend fun loadSoulKnightBundle(): LoadedProfileBundle? {
        return profileRepository.getSoulKnightBundle()
    }

    private fun resolveTargetsForUid(
        filesDir: String,
        fileNames: Set<String>,
        prefsPath: String?,
        uid: String,
        preferModern: Boolean
    ): QuickModTargets {
        fun pickShard(base: String): String? {
            val candidates = buildList {
                if (uid.isNotBlank()) {
                    if (preferModern) {
                        add("${base}_${uid}_.data.new")
                        add("${base}_${uid}_.data.rij")
                        add("${base}_${uid}_.data")
                    } else {
                        add("${base}_${uid}_.data")
                        add("${base}_${uid}_.data.new")
                        add("${base}_${uid}_.data.rij")
                    }
                } else {
                    if (preferModern) {
                        add("$base.data.new")
                        add("$base.data.rij")
                        add("$base.data")
                    } else {
                        add("$base.data")
                        add("$base.data.new")
                        add("$base.data.rij")
                    }
                }
            }
            val found = candidates.firstOrNull { c -> fileNames.any { it.equals(c, ignoreCase = true) } }
                ?.let { matched -> fileNames.first { it.equals(matched, ignoreCase = true) } }
            return found?.let { "$filesDir/$it" }
        }

        val gameFile = (if (uid.isNotBlank()) {
            fileNames.firstOrNull { it.equals("game_${uid}_.data", ignoreCase = true) }
        } else null)
            ?.let { "$filesDir/$it" }
            ?: fileNames.firstOrNull { it.equals("game.data", ignoreCase = true) }
                ?.let { "$filesDir/$it" }

        return QuickModTargets(
            gameFile = gameFile,
            prefsFile = prefsPath,
            itemFile = pickShard("item_data"),
            weaponEvolutionFile = pickShard("weapon_evolution_data"),
            statisticFile = pickShard("statistic"),
            seasonFile = pickShard("season_data"),
            escapeSeasonFile = pickShard("escape_season_data"),
            monsriseFile = pickShard("monsrise_data"),
            miscFile = pickShard("misc_data")
        )
    }

    private fun isModernPath(path: String): Boolean =
        path.endsWith(".data.new", ignoreCase = true) || path.endsWith(".data.rij", ignoreCase = true)
}
