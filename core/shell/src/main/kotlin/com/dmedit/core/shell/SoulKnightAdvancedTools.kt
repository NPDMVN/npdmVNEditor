package com.dmedit.core.shell

import android.content.Context
import com.dmedit.core.model.DataFormat
import com.dmedit.core.model.GameProfile
import com.dmedit.core.nativebridge.RustCoreEngine
import dagger.hilt.android.qualifiers.ApplicationContext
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
import javax.inject.Inject
import javax.inject.Singleton

enum class HealthSeverity { OK, WARNING, CRITICAL }

data class SaveHealthItem(
    val title: String,
    val detail: String,
    val severity: HealthSeverity,
    val autoFixable: Boolean = false
)

data class SaveHealthReport(
    val uid: String,
    val items: List<SaveHealthItem>
) {
    val criticalCount: Int get() = items.count { it.severity == HealthSeverity.CRITICAL }
    val warningCount: Int get() = items.count { it.severity == HealthSeverity.WARNING }
    val hasFixableIssues: Boolean get() = items.any { it.autoFixable && it.severity != HealthSeverity.OK }
}

data class SaveHealthRepairResult(
    val fixedFilesCount: Int,
    val summaryLines: List<String>,
    val rollbackSession: QuickRollbackSession? = null
)

data class UidCloneResult(
    val copiedFilesCount: Int,
    val syncedPrefsKeys: Int,
    val sourceUid: String,
    val targetUid: String,
    val logs: List<String>,
    val rollbackSession: QuickRollbackSession? = null
)

data class PresetExtractResult(
    val extractedGroups: Int,
    val totalEntries: Int,
    val details: List<String>,
    val overrideInfo: PresetOverrideInfo
)

@Singleton
class SoulKnightAdvancedTools @Inject constructor(
    @ApplicationContext private val context: Context,
    private val rootBackend: AndroidRootBackend,
    private val profileRepository: ProfileRepository,
    private val rustCore: RustCoreEngine,
    private val formatSyncer: SoulKnightFormatSyncer,
    private val quickEngine: SoulKnightQuickPatchEngine
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val uidShardRegex = Regex("^([a-z0-9_]+)_([0-9]+|[0-9a-f]{16})_(\\.data(?:\\.(?:new|rij))?)$", RegexOption.IGNORE_CASE)

    // =========================================================================
    // 1. SAVE HEALTH CHECK & 1-TAP STRUCTURAL REPAIR
    // =========================================================================
    suspend fun auditSaveHealth(scan: QuickModScanResult): SaveHealthReport = withContext(Dispatchers.IO) {
        val lang = AppLocaleHolder.current
        val items = mutableListOf<SaveHealthItem>()
        if (!scan.hasRoot) {
            items += SaveHealthItem(
                bi("Quyền Root", "Root Access", lang),
                bi("Chưa có quyền Root để kiểm tra dữ liệu.", "Root access is required to inspect save files.", lang),
                HealthSeverity.CRITICAL
            )
            return@withContext SaveHealthReport(scan.selectedUid, items)
        }
        val bundle = loadSoulKnightBundle() ?: run {
            items += SaveHealthItem(
                "Profile",
                bi("Không tìm thấy profile Soul Knight.", "Built-in Soul Knight profile not found.", lang),
                HealthSeverity.CRITICAL
            )
            return@withContext SaveHealthReport(scan.selectedUid, items)
        }
        val profile = bundle.profile
        val uid = scan.selectedUid
        val prefix = if (uid.isBlank()) "" else "${uid}_"
        val t = scan.targets

        // Check 1: Default no-UID shadow files alongside logged-in UID
        if (uid.isNotBlank() && scan.defaultShadowFiles.isNotEmpty()) {
            val preview = "${scan.defaultShadowFiles.take(4).joinToString(", ")}${if (scan.defaultShadowFiles.size > 4) "…" else ""}"
            items += SaveHealthItem(
                title = bi(
                    "Phát hiện ${scan.defaultShadowFiles.size} file mặc định không UID",
                    "Detected ${scan.defaultShadowFiles.size} default no-UID shadow file(s)",
                    lang
                ),
                detail = bi(
                    "Tồn tại song song với UID $uid: $preview. App đã tự khóa tránh chạm vào các file này — lưu ý không sửa tay chúng!",
                    "Coexisting alongside UID $uid: $preview. Quick Mod strictly locks away from these files — avoid editing them manually!",
                    lang
                ),
                severity = HealthSeverity.WARNING,
                autoFixable = false
            )
        } else if (uid.isNotBlank()) {
            items += SaveHealthItem(
                title = bi("Khóa đúng UID $uid", "Locked strictly to UID $uid", lang),
                detail = bi("Không có tệp shard mặc định không UID gây nhầm lẫn.", "No conflicting default no-UID shard files found.", lang),
                severity = HealthSeverity.OK
            )
        }

        // Check 2: game.data & playerprefs.xml structural & parity checks
        val prefsMap = formatSyncer.readPrefsSnapshot(profile, scan.packageName)?.second.orEmpty()
        var gameObj: JsonObject? = null
        if (t.gameFile != null) {
            runCatching {
                val raw = rootBackend.readBytes(t.gameFile).getOrThrow()
                val text = rustCore.decryptBytes(profile, "sk_xor", raw).toString(Charsets.UTF_8)
                gameObj = json.parseToJsonElement(text) as? JsonObject
            }.onFailure { err ->
                items += SaveHealthItem(
                    title = bi("game.data lỗi giải mã", "Failed to decrypt game.data", lang),
                    detail = err.message ?: bi("Không đọc được game.data", "Unable to read game.data", lang),
                    severity = HealthSeverity.CRITICAL
                )
            }
        }

        gameObj?.let { g ->
            val gems = (g["gems"] as? JsonPrimitive)?.longOrNull ?: 0L
            val lastGems = (g["lastGems"] as? JsonPrimitive)?.longOrNull ?: gems
            val varGems = (g["varGems"] as? JsonPrimitive)?.longOrNull ?: 0L
            val cumGems = (g["cumulativeGems"] as? JsonPrimitive)?.longOrNull ?: 0L
            val fishChips = (g["fishChip"] as? JsonPrimitive)?.longOrNull ?: 0L

            val prefsGems = prefsMap["${prefix}gems"]?.toLongOrNull()
            val prefsLast = prefsMap["${prefix}last_gems"]?.toLongOrNull()
            val prefsVar = prefsMap["${prefix}var_gems"]?.toLongOrNull() ?: 0L
            val prefsCum = prefsMap["${prefix}cumulative_gems"]?.toLongOrNull() ?: 0L

            val gemIssues = mutableListOf<String>()
            if (gems != lastGems) gemIssues += "gems ($gems) ≠ lastGems ($lastGems)"
            if (varGems != 0L) gemIssues += "varGems = $varGems (expected 0)"
            if (cumGems < gems) gemIssues += "cumulativeGems ($cumGems) < gems ($gems)"
            if (prefsGems != null && prefsGems != gems) gemIssues += "playerprefs gems ($prefsGems) ≠ game.data ($gems)"
            if (prefsLast != null && prefsLast != gems) gemIssues += "playerprefs last_gems ($prefsLast) ≠ $gems"
            if (prefsVar != 0L) gemIssues += "playerprefs var_gems = $prefsVar"
            if (prefsCum > 0L && prefsCum < gems) gemIssues += "playerprefs cumulative_gems ($prefsCum) < $gems"

            if (gemIssues.isNotEmpty()) {
                items += SaveHealthItem(
                    title = bi(
                        "Lệch đồng bộ Đá quý (game.data ↔ playerprefs.xml)",
                        "Gems sync mismatch (game.data ↔ playerprefs.xml)",
                        lang
                    ),
                    detail = gemIssues.joinToString("; "),
                    severity = HealthSeverity.CRITICAL,
                    autoFixable = true
                )
            } else {
                items += SaveHealthItem(
                    title = bi("Đồng bộ Đá quý chuẩn ($gems Gems)", "Gems synced cleanly ($gems Gems)", lang),
                    detail = bi(
                        "gems == lastGems, varGems == 0, cumulativeGems ≥ gems khớp cả 2 nơi.",
                        "gems == lastGems, varGems == 0, and cumulativeGems ≥ gems match in both files.",
                        lang
                    ),
                    severity = HealthSeverity.OK
                )
            }

            if (fishChips > 100L) {
                items += SaveHealthItem(
                    title = bi("Cá khô (Fish Chips) = $fishChips", "Fish Chips = $fishChips", lang),
                    detail = bi(
                        "Cá khô cao bất thường so với tài khoản chưa nạp có thể bị máy chủ đối chiếu biên lai IAP khi tải Cloud.",
                        "Unusually high Fish Chips without real-money receipts may trigger IAP checks on Cloud upload.",
                        lang
                    ),
                    severity = HealthSeverity.WARNING,
                    autoFixable = false
                )
            }

            val heroLevels = g["heroLevel"] as? JsonObject
            val overMaxHeroes = heroLevels?.entries?.filter { (_, v) -> ((v as? JsonPrimitive)?.intOrNull ?: 0) > 7 }.orEmpty()
            if (overMaxHeroes.isNotEmpty()) {
                items += SaveHealthItem(
                    title = bi(
                        "${overMaxHeroes.size} nhân vật vượt trần cấp Lv.7",
                        "${overMaxHeroes.size} hero(es) exceed legit Lv.7 cap",
                        lang
                    ),
                    detail = bi(
                        "Trần hợp lệ của Soul Knight là Lv.7 — có thể bấm sửa tự động để hạ về đúng Lv.7.",
                        "Legitimate max hero level in Soul Knight is Lv.7 — tap Auto-Repair to clamp back to Lv.7.",
                        lang
                    ),
                    severity = HealthSeverity.CRITICAL,
                    autoFixable = true
                )
            } else {
                items += SaveHealthItem(
                    title = bi("Cấp độ nhân vật hợp lệ (≤ Lv.7)", "Hero levels valid (≤ Lv.7)", lang),
                    detail = bi("Không có nhân vật nào vượt ngưỡng chuẩn game.", "No heroes exceed legitimate game level caps.", lang),
                    severity = HealthSeverity.OK
                )
            }
        }

        // Check 3: item_data_<UID>_
        if (t.itemFile != null) {
            val isModern = isModernPath(t.itemFile)
            val codec = if (isModern) "sk_aes_v2" else "sk_des_default"
            runCatching {
                val raw = rootBackend.readBytes(t.itemFile).getOrThrow()
                val text = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                val itObj = json.parseToJsonElement(text) as? JsonObject ?: return@runCatching

                val mats = itObj["materials"] as? JsonObject
                val badMats = mats?.keys?.filter { isForbiddenServerMaterial(it) }.orEmpty()
                if (badMats.isNotEmpty()) {
                    items += SaveHealthItem(
                        title = bi(
                            "Có ${badMats.size} vật phẩm BP/sự kiện/chưa phát hành trong kho",
                            "Found ${badMats.size} BP/event/unreleased material(s)",
                            lang
                        ),
                        detail = bi(
                            "Khóa: ${badMats.joinToString(", ")} — nên xóa để tránh lệch kiểm tra máy chủ (BP, xu sự kiện hoặc nguyên liệu Tu Luyện Đại Sư chưa mở bán ở 8.8.1).",
                            "Keys: ${badMats.joinToString(", ")} — remove to avoid server mismatch (BP, event coins, or unreleased 8.8.1 Master Advancement materials).",
                            lang
                        ),
                        severity = HealthSeverity.WARNING,
                        autoFixable = true
                    )
                }

                val jewelry = itObj["jewelryData"] as? JsonObject
                val badDurability = jewelry?.entries?.count { (_, el) ->
                    val dur = ((el as? JsonObject)?.get("durability") as? JsonPrimitive)?.intOrNull ?: 100
                    dur > 100
                } ?: 0
                if (badDurability > 0) {
                    items += SaveHealthItem(
                        title = bi(
                            "$badDurability trang sức có độ bền > 100",
                            "$badDurability jewelry item(s) have durability > 100",
                            lang
                        ),
                        detail = bi(
                            "Độ bền tối đa hợp lệ trong game là 100 — nên chuẩn hóa về 100.",
                            "Legitimate maximum durability is 100 — normalize back to 100.",
                            lang
                        ),
                        severity = HealthSeverity.WARNING,
                        autoFixable = true
                    )
                }

                val mythicArr = itObj["mythicWeapons"] as? JsonArray
                val mythicIds = mythicArr?.mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.intOrNull }.orEmpty()
                val dupMythicCount = mythicIds.size - mythicIds.toSet().size
                val invalidMythicIds = mythicIds.filter { it < 0 || it > 27 }.distinct()
                if (dupMythicCount > 0 || invalidMythicIds.isNotEmpty()) {
                    val reasons = mutableListOf<String>()
                    if (dupMythicCount > 0) reasons += bi("trùng $dupMythicCount bản ghi", "$dupMythicCount duplicate(s)", lang)
                    if (invalidMythicIds.isNotEmpty()) reasons += bi(
                        "ID không tồn tại ở 8.8.1: ${invalidMythicIds.joinToString(", ")}",
                        "invalid 8.8.1 ID(s): ${invalidMythicIds.joinToString(", ")}",
                        lang
                    )
                    items += SaveHealthItem(
                        title = bi(
                            "Danh sách Vũ khí Thần thoại có lỗi (${reasons.joinToString("; ")})",
                            "Mythic Weapons list has issues (${reasons.joinToString("; ")})",
                            lang
                        ),
                        detail = bi(
                            "Soul Knight 8.8.1 có đúng 28 vũ khí Thần thoại (ID 0..27) — nên chuẩn hóa loại trùng và xóa ID ảo.",
                            "Soul Knight 8.8.1 has exactly 28 Mythic Weapons (IDs 0..27) — auto-repair deduplicates and strips phantom IDs.",
                            lang
                        ),
                        severity = HealthSeverity.WARNING,
                        autoFixable = true
                    )
                }

                if (badMats.isEmpty() && badDurability == 0 && dupMythicCount == 0 && invalidMythicIds.isEmpty()) {
                    items += SaveHealthItem(
                        title = bi(
                            "Kho đồ, Thần thoại & Trang sức (${File(t.itemFile).name}) sạch",
                            "Inventory, Mythic & Jewelry (${File(t.itemFile).name}) clean",
                            lang
                        ),
                        detail = bi(
                            "Không có vật phẩm BP/sự kiện/chưa phát hành, 28 Thần thoại chuẩn (0..27), độ bền trang sức ≤ 100.",
                            "No BP/event/unreleased materials, valid Mythic IDs (0..27), and jewelry durability ≤ 100.",
                            lang
                        ),
                        severity = HealthSeverity.OK
                    )
                }
            }.onFailure { err ->
                items += SaveHealthItem(
                    bi("Lỗi đọc item_data", "Failed to read item_data", lang),
                    err.message.orEmpty(),
                    HealthSeverity.CRITICAL
                )
            }
        }

        // Check 4: statistic_<UID>_
        if (t.statisticFile != null) {
            val codec = if (isModernPath(t.statisticFile)) "sk_aes_v2" else "sk_des_statistic"
            runCatching {
                val raw = rootBackend.readBytes(t.statisticFile).getOrThrow()
                val text = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                val statRoot = json.parseToJsonElement(text) as? JsonObject ?: return@runCatching
                val statData = statRoot["StatisticsData"] as? JsonObject
                val levelStat = statData?.get("LevelGameStatisticData") as? JsonObject
                val weaponStat = statData?.get("WeaponGameStatisticData") as? JsonObject
                val highest = levelStat?.get("_highestLevelArrived") as? JsonObject

                val overflowKeys = highest?.entries?.filter { (_, v) -> ((v as? JsonPrimitive)?.longOrNull ?: 0L) > 10_000L }.orEmpty()
                val missingType = (weaponStat != null && !weaponStat.containsKey("\$type")) ||
                    (levelStat != null && !levelStat.containsKey("\$type"))

                if (overflowKeys.isNotEmpty() || missingType) {
                    val reasons = mutableListOf<String>()
                    if (overflowKeys.isNotEmpty()) reasons += bi(
                        "${overflowKeys.size} chỉ số tầng tràn số (> 10.000)",
                        "${overflowKeys.size} floor stat(s) overflow (> 10,000)",
                        lang
                    )
                    if (missingType) reasons += bi(
                        "thiếu trường \$type chuẩn Newtonsoft.Json",
                        "missing Newtonsoft.Json \$type metadata",
                        lang
                    )
                    items += SaveHealthItem(
                        title = bi("Cấu trúc statistic cần chuẩn hóa", "statistic structure needs repair", lang),
                        detail = reasons.joinToString("; "),
                        severity = HealthSeverity.WARNING,
                        autoFixable = true
                    )
                } else {
                    items += SaveHealthItem(
                        title = bi(
                            "Thống kê & Bàn Rèn (${File(t.statisticFile).name}) chuẩn",
                            "Statistics & Forge Table (${File(t.statisticFile).name}) healthy",
                            lang
                        ),
                        detail = bi(
                            "Không bị tràn số tầng, đầy đủ \$type chuẩn Soul Knight 8.x.",
                            "No floor overflow and valid Soul Knight 8.x \$type metadata.",
                            lang
                        ),
                        severity = HealthSeverity.OK
                    )
                }
            }.onFailure { err ->
                items += SaveHealthItem(
                    bi("Lỗi đọc statistic", "Failed to read statistic", lang),
                    err.message.orEmpty(),
                    HealthSeverity.CRITICAL
                )
            }
        }

        // Check 5: season_data_<UID>_
        if (t.seasonFile != null) {
            val codec = if (isModernPath(t.seasonFile)) "sk_aes_v2" else "sk_des_default"
            runCatching {
                val raw = rootBackend.readBytes(t.seasonFile).getOrThrow()
                val text = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                val sObj = json.parseToJsonElement(text) as? JsonObject ?: return@runCatching
                val coin = (sObj["coin"] as? JsonPrimitive)?.longOrNull ?: 0L
                val cumCoin = (sObj["cumulativeCoinCount"] as? JsonPrimitive)?.longOrNull ?: 0L
                if (cumCoin < coin) {
                    items += SaveHealthItem(
                        title = bi("Lệch tổng Xu Mùa giải tích lũy", "Season Coin cumulative mismatch", lang),
                        detail = "cumulativeCoinCount ($cumCoin) < coin ($coin)",
                        severity = HealthSeverity.WARNING,
                        autoFixable = true
                    )
                } else {
                    items += SaveHealthItem(
                        title = bi("Mùa giải (${File(t.seasonFile).name}) chuẩn", "Season Data (${File(t.seasonFile).name}) healthy", lang),
                        detail = bi(
                            "Xu mùa giải ($coin) ≤ tổng tích lũy ($cumCoin).",
                            "Season coins ($coin) ≤ cumulative total ($cumCoin).",
                            lang
                        ),
                        severity = HealthSeverity.OK
                    )
                }
            }.onFailure { err ->
                items += SaveHealthItem(
                    bi("Lỗi đọc season_data", "Failed to read season_data", lang),
                    err.message.orEmpty(),
                    HealthSeverity.CRITICAL
                )
            }
        }

        // Check 6: escape_season_data_<UID>_
        if (t.escapeSeasonFile != null) {
            val codec = if (isModernPath(t.escapeSeasonFile)) "sk_aes_v2" else "sk_des_default"
            runCatching {
                val raw = rootBackend.readBytes(t.escapeSeasonFile).getOrThrow()
                val text = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                val eObj = json.parseToJsonElement(text) as? JsonObject ?: return@runCatching
                val money = (eObj["money"] as? JsonPrimitive)?.longOrNull ?: 0L
                val totalEarned = (eObj["totalIronMoneyEarned"] as? JsonPrimitive)?.longOrNull ?: 0L
                val nullDeathBox = eObj["deathBox"] !is JsonObject
                val bagSlots = ((eObj["playerBag"] as? JsonObject)?.get("slotCount") as? JsonPrimitive)?.intOrNull ?: 0
                val whSlots = ((eObj["warehouse"] as? JsonObject)?.get("slotCount") as? JsonPrimitive)?.intOrNull ?: 0
                val safeSlots = ((eObj["safeSlots"] as? JsonObject)?.get("slotCount") as? JsonPrimitive)?.intOrNull ?: 0

                val fixableReasons = mutableListOf<String>()
                if (nullDeathBox) fixableReasons += bi("deathBox bị null", "deathBox is null", lang)
                if (totalEarned < money) fixableReasons += "totalIronMoneyEarned ($totalEarned) < money ($money)"

                if (fixableReasons.isNotEmpty()) {
                    items += SaveHealthItem(
                        title = bi("Đảo Điên (${File(t.escapeSeasonFile).name}) cần chuẩn hóa", "Escape Save (${File(t.escapeSeasonFile).name}) needs repair", lang),
                        detail = fixableReasons.joinToString("; "),
                        severity = HealthSeverity.WARNING,
                        autoFixable = true
                    )
                }
                if (bagSlots > 70 || whSlots > 320 || safeSlots > 2) {
                    items += SaveHealthItem(
                        title = bi("Sức chứa Đảo Điên vượt trần chuẩn game", "Escape storage exceeds legit game caps", lang),
                        detail = bi(
                            "Hiện tại: Túi $bagSlots / Kho $whSlots / Két $safeSlots (mức nâng cấp hợp lệ 8.8.1: 70 / 320 / 2). App giữ nguyên để không làm mất vật phẩm đang nằm trong ô thừa.",
                            "Current: Bag $bagSlots / Warehouse $whSlots / Safe $safeSlots (legit 8.8.1 max: 70 / 320 / 2). Kept untouched so stored items are never lost.",
                            lang
                        ),
                        severity = HealthSeverity.WARNING,
                        autoFixable = false
                    )
                }
                if (fixableReasons.isEmpty() && bagSlots <= 70 && whSlots <= 320 && safeSlots <= 2) {
                    items += SaveHealthItem(
                        title = bi("Đảo Điên (${File(t.escapeSeasonFile).name}) chuẩn 8.8.1", "Escape Save (${File(t.escapeSeasonFile).name}) healthy (8.8.1)", lang),
                        detail = bi(
                            "Tiền sắt ($money), deathBox hợp lệ, sức chứa ($bagSlots/$whSlots/$safeSlots) trong trần chuẩn game.",
                            "Iron Money ($money), valid deathBox, and storage ($bagSlots/$whSlots/$safeSlots) within legit caps.",
                            lang
                        ),
                        severity = HealthSeverity.OK
                    )
                }
            }.onFailure { err ->
                items += SaveHealthItem(
                    bi("Lỗi đọc escape_season_data", "Failed to read escape_season_data", lang),
                    err.message.orEmpty(),
                    HealthSeverity.CRITICAL
                )
            }
        }

        SaveHealthReport(uid = uid, items = items)
    }

    suspend fun repairSaveHealth(scan: QuickModScanResult): Result<SaveHealthRepairResult> = withContext(Dispatchers.IO) {
        runCatching {
            check(scan.hasRoot) { "Cần quyền Root để sửa cấu trúc save" }
            val bundle = loadSoulKnightBundle() ?: error("Không tải được profile Soul Knight")
            val profile = bundle.profile
            val t = scan.targets

            rootBackend.forceStopPackage(scan.packageName)
            val rollbacks = mutableListOf<RollbackEntry>()
            val summary = mutableListOf<String>()
            var fixedFiles = 0

            // 1. Repair game.data + re-sync playerprefs.xml
            if (t.gameFile != null) {
                val raw = rootBackend.readBytes(t.gameFile).getOrThrow()
                var doc = rustCore.decryptBytes(profile, "sk_xor", raw).toString(Charsets.UTF_8)
                val g = json.parseToJsonElement(doc) as? JsonObject
                if (g != null) {
                    val gems = (g["gems"] as? JsonPrimitive)?.longOrNull ?: 0L
                    val cum = (g["cumulativeGems"] as? JsonPrimitive)?.longOrNull ?: 0L
                    doc = rustCore.patchJsonPath(doc, "$.lastGems", JsonPrimitive(gems))
                    doc = rustCore.patchJsonPath(doc, "$.varGems", JsonPrimitive(0))
                    doc = rustCore.patchJsonPath(doc, "$.cumulativeGems", JsonPrimitive(maxOf(cum, gems)))

                    val levels = g["heroLevel"] as? JsonObject
                    if (levels != null && levels.values.any { ((it as? JsonPrimitive)?.intOrNull ?: 0) > 7 }) {
                        val clamped = JsonObject(levels.mapValues { (_, el) ->
                            val cur = (el as? JsonPrimitive)?.intOrNull ?: 0
                            JsonPrimitive(cur.coerceIn(0, 7))
                        })
                        doc = rustCore.patchJsonPath(doc, "$.heroLevel", clamped)
                    }

                    val minified = validateAndMinify(doc, "game.data")
                    val encoded = encryptAndVerify(profile, "sk_xor", minified, raw, "game.data")
                    val snap = rootBackend.writeBytesTransactional(t.gameFile, encoded, null, createRollback = true).getOrThrow()
                    if (snap != null) rollbacks += RollbackEntry(t.gameFile, snap.absolutePath)
                    fixedFiles++

                    val sync = formatSyncer.syncGameDataToPlayerPrefs(
                        gameJsonText = minified,
                        profile = profile,
                        packageName = scan.packageName,
                        currentFilePath = t.gameFile,
                        forcedAccountUid = scan.selectedUid
                    ).getOrThrow()
                    sync.rollbackPath?.let { rollbacks += RollbackEntry(sync.prefsPath, it) }
                    if (sync.updatedKeysCount > 0) fixedFiles++
                    summary += "✓ Cân bằng game.data ↔ playerprefs.xml (${sync.updatedKeysCount} khóa)"
                }
            }

            // 2. Repair item_data_<UID>_
            if (t.itemFile != null) {
                val fileName = File(t.itemFile).name
                val codec = if (isModernPath(t.itemFile)) "sk_aes_v2" else "sk_des_default"
                val raw = rootBackend.readBytes(t.itemFile).getOrThrow()
                var doc = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                val itObj = json.parseToJsonElement(doc) as? JsonObject
                var changed = false

                val mats = itObj?.get("materials") as? JsonObject
                if (mats != null && mats.keys.any { isForbiddenServerMaterial(it) }) {
                    val cleaned = JsonObject(mats.filterKeys { !isForbiddenServerMaterial(it) })
                    doc = rustCore.patchJsonPath(doc, "$.materials", cleaned)
                    changed = true
                }
                val jew = itObj?.get("jewelryData") as? JsonObject
                if (jew != null && jew.values.any { (((it as? JsonObject)?.get("durability") as? JsonPrimitive)?.intOrNull ?: 100) > 100 }) {
                    val fixedJew = JsonObject(jew.mapValues { (_, el) ->
                        val o = el as? JsonObject ?: return@mapValues el
                        val d = (o["durability"] as? JsonPrimitive)?.intOrNull ?: 100
                        if (d > 100) JsonObject(o + ("durability" to JsonPrimitive(100))) else o
                    })
                    doc = rustCore.patchJsonPath(doc, "$.jewelryData", fixedJew)
                    changed = true
                }
                val mythicArr = itObj?.get("mythicWeapons") as? JsonArray
                if (mythicArr != null) {
                    val ids = mythicArr.mapNotNull { ((it as? JsonObject)?.get("id") as? JsonPrimitive)?.intOrNull }
                    val hasDupOrBad = (ids.size != ids.toSet().size) || ids.any { it < 0 || it > 27 }
                    if (hasDupOrBad) {
                        val deduped = linkedMapOf<Int, JsonObject>()
                        for (el in mythicArr) {
                            val o = el as? JsonObject ?: continue
                            val id = (o["id"] as? JsonPrimitive)?.intOrNull ?: continue
                            if (id !in 0..27) continue
                            val lvl = ((o["level"] as? JsonPrimitive)?.intOrNull ?: 1).coerceIn(1, 3)
                            val prevLvl = (deduped[id]?.get("level") as? JsonPrimitive)?.intOrNull ?: 0
                            if (lvl >= prevLvl) {
                                deduped[id] = JsonObject(o + ("id" to JsonPrimitive(id)) + ("level" to JsonPrimitive(lvl)))
                            }
                        }
                        doc = rustCore.patchJsonPath(doc, "$.mythicWeapons", JsonArray(deduped.values.toList()))
                        changed = true
                    }
                }

                if (changed) {
                    val minified = validateAndMinify(doc, fileName)
                    val encoded = encryptAndVerify(profile, codec, minified, raw, fileName)
                    val snap = rootBackend.writeBytesTransactional(t.itemFile, encoded, null, createRollback = true).getOrThrow()
                    if (snap != null) rollbacks += RollbackEntry(t.itemFile, snap.absolutePath)
                    fixedFiles++
                    summary += "✓ Đã làm sạch kho đồ (BP/sự kiện/chưa phát hành), chuẩn hóa Thần thoại (0..27) & độ bền Trang sức = 100"
                }
            }

            // 3. Repair statistic_<UID>_
            if (t.statisticFile != null) {
                val fileName = File(t.statisticFile).name
                val codec = if (isModernPath(t.statisticFile)) "sk_aes_v2" else "sk_des_statistic"
                val raw = rootBackend.readBytes(t.statisticFile).getOrThrow()
                var doc = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                val statRoot = json.parseToJsonElement(doc) as? JsonObject
                val statData = statRoot?.get("StatisticsData") as? JsonObject
                var changed = false

                val levelStat = statData?.get("LevelGameStatisticData") as? JsonObject
                if (levelStat != null) {
                    val highest = levelStat["_highestLevelArrived"] as? JsonObject
                    if (highest != null && highest.values.any { ((it as? JsonPrimitive)?.longOrNull ?: 0L) > 10_000L }) {
                        val fixedH = JsonObject(highest.mapValues { (_, el) ->
                            val cur = (el as? JsonPrimitive)?.longOrNull ?: 0L
                            if (cur > 10_000L) JsonPrimitive(20) else el
                        })
                        doc = rustCore.patchJsonPath(doc, "$.StatisticsData.LevelGameStatisticData._highestLevelArrived", fixedH)
                        changed = true
                    }
                    if (!levelStat.containsKey("\$type")) {
                        doc = rustCore.patchJsonPath(doc, "$.StatisticsData.LevelGameStatisticData.\$type", JsonPrimitive("GameStatisticSystem.LevelGameStatisticData"))
                        changed = true
                    }
                }
                val weaponStat = statData?.get("WeaponGameStatisticData") as? JsonObject
                if (weaponStat != null && !weaponStat.containsKey("\$type")) {
                    doc = rustCore.patchJsonPath(doc, "$.StatisticsData.WeaponGameStatisticData.\$type", JsonPrimitive("GameStatisticSystem.WeaponGameStatisticData"))
                    changed = true
                }

                if (changed) {
                    val minified = validateAndMinify(doc, fileName)
                    val encoded = encryptAndVerify(profile, codec, minified, raw, fileName)
                    val snap = rootBackend.writeBytesTransactional(t.statisticFile, encoded, null, createRollback = true).getOrThrow()
                    if (snap != null) rollbacks += RollbackEntry(t.statisticFile, snap.absolutePath)
                    fixedFiles++
                    summary += "✓ Chuẩn hóa chỉ số tầng & \$type trong $fileName"
                }
            }

            // 4. Repair season_data_<UID>_
            if (t.seasonFile != null) {
                val fileName = File(t.seasonFile).name
                val codec = if (isModernPath(t.seasonFile)) "sk_aes_v2" else "sk_des_default"
                val raw = rootBackend.readBytes(t.seasonFile).getOrThrow()
                var doc = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                val sObj = json.parseToJsonElement(doc) as? JsonObject
                if (sObj != null) {
                    val coin = (sObj["coin"] as? JsonPrimitive)?.longOrNull ?: 0L
                    val cumCoin = (sObj["cumulativeCoinCount"] as? JsonPrimitive)?.longOrNull ?: 0L
                    if (cumCoin < coin) {
                        doc = rustCore.patchJsonPath(doc, "$.cumulativeCoinCount", JsonPrimitive(coin))
                        val minified = validateAndMinify(doc, fileName)
                        val encoded = encryptAndVerify(profile, codec, minified, raw, fileName)
                        val snap = rootBackend.writeBytesTransactional(t.seasonFile, encoded, null, createRollback = true).getOrThrow()
                        if (snap != null) rollbacks += RollbackEntry(t.seasonFile, snap.absolutePath)
                        fixedFiles++
                        summary += "✓ Cân bằng cumulativeCoinCount ≥ coin trong $fileName"
                    }
                }
            }

            // 5. Repair escape_season_data_<UID>_
            if (t.escapeSeasonFile != null) {
                val fileName = File(t.escapeSeasonFile).name
                val codec = if (isModernPath(t.escapeSeasonFile)) "sk_aes_v2" else "sk_des_default"
                val raw = rootBackend.readBytes(t.escapeSeasonFile).getOrThrow()
                var doc = rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)
                val eObj = json.parseToJsonElement(doc) as? JsonObject
                if (eObj != null) {
                    var changed = false
                    val money = (eObj["money"] as? JsonPrimitive)?.longOrNull ?: 0L
                    val totalEarned = (eObj["totalIronMoneyEarned"] as? JsonPrimitive)?.longOrNull ?: 0L
                    if (totalEarned < money) {
                        doc = rustCore.patchJsonPath(doc, "$.totalIronMoneyEarned", JsonPrimitive(money))
                        changed = true
                    }
                    if (eObj["deathBox"] !is JsonObject) {
                        doc = rustCore.patchJsonPath(
                            doc,
                            "$.deathBox",
                            json.parseToJsonElement(SoulKnightQuickPatchEngine.DEFAULT_ESCAPE_DEATHBOX_JSON)
                        )
                        changed = true
                    }
                    if (changed) {
                        val minified = validateAndMinify(doc, fileName)
                        val encoded = encryptAndVerify(profile, codec, minified, raw, fileName)
                        val snap = rootBackend.writeBytesTransactional(t.escapeSeasonFile, encoded, null, createRollback = true).getOrThrow()
                        if (snap != null) rollbacks += RollbackEntry(t.escapeSeasonFile, snap.absolutePath)
                        fixedFiles++
                        summary += "✓ Chuẩn hóa deathBox & totalIronMoneyEarned trong $fileName"
                    }
                }
            }

            val session = if (rollbacks.isNotEmpty()) {
                quickEngine.saveRollbackSession(
                    packageName = scan.packageName,
                    uid = scan.selectedUid,
                    summary = "Sửa lỗi sức khỏe Save ($fixedFiles tệp)",
                    entries = rollbacks
                )
            } else null

            SaveHealthRepairResult(
                fixedFilesCount = fixedFiles,
                summaryLines = summary.ifEmpty { listOf("✓ Save đã chuẩn cấu trúc, không cần sửa thêm!") },
                rollbackSession = session
            )
        }
    }

    // =========================================================================
    // 2. CLONE / RE-UID SAVE (LOCAL UID -> TARGET UID OR .SKDB -> TARGET UID)
    // =========================================================================
    suspend fun cloneSaveBetweenUids(
        scan: QuickModScanResult,
        sourceUid: String,
        targetUid: String
    ): Result<UidCloneResult> = withContext(Dispatchers.IO) {
        runCatching {
            check(scan.hasRoot) { "Cần quyền Root để chuyển UID" }
            require(sourceUid.isNotBlank() && targetUid.isNotBlank()) { "Cần chọn cả UID nguồn và UID đích" }
            require(!sourceUid.equals(targetUid, ignoreCase = true)) { "UID nguồn và UID đích phải khác nhau" }

            val bundle = loadSoulKnightBundle() ?: error("Không tải được profile Soul Knight")
            val profile = bundle.profile
            rootBackend.forceStopPackage(scan.packageName)

            val entries = rootBackend.listDirectory(scan.filesDir, profile).getOrThrow()
            val rollbacks = mutableListOf<RollbackEntry>()
            val logs = mutableListOf<String>()
            var copied = 0

            for (entry in entries) {
                if (entry.stat.isDirectory) continue
                val m = uidShardRegex.matchEntire(entry.name) ?: continue
                val base = m.groupValues[1]
                val uid = m.groupValues[2]
                val ext = m.groupValues[3]
                if (!uid.equals(sourceUid, ignoreCase = true)) continue

                val targetName = "${base}_${targetUid}_$ext"
                val targetPath = "${scan.filesDir}/$targetName"
                val existedBefore = rootBackend.exists(targetPath)
                var bytes = rootBackend.readBytes(entry.fullPath).getOrThrow()

                // Update embedded ChillyUid inside setting_<UID>_ if present
                if (base.equals("setting", ignoreCase = true)) {
                    val codec = if (isModernPath(entry.name)) "sk_aes_v2" else "sk_des_default"
                    runCatching {
                        val txt = rustCore.decryptBytes(profile, codec, bytes).toString(Charsets.UTF_8)
                        val patched = rustCore.patchJsonPath(txt, "$.ChillyUid", JsonPrimitive(targetUid))
                        val min = validateAndMinify(patched, targetName)
                        bytes = encryptAndVerify(profile, codec, min, bytes, targetName)
                    }
                }

                val snap = rootBackend.writeBytesTransactional(targetPath, bytes, null, createRollback = existedBefore).getOrThrow()
                if (!existedBefore) {
                    rollbacks += RollbackEntry(targetPath, "", createdNew = true)
                } else if (snap != null) {
                    rollbacks += RollbackEntry(targetPath, snap.absolutePath)
                }
                copied++
                logs += "✓ ${entry.name} → $targetName"
            }

            val prefsRes = formatSyncer.clonePrefsBetweenUids(
                profile = profile,
                packageName = scan.packageName,
                sourceUid = sourceUid,
                targetUid = targetUid,
                preferModern = scan.preferModernFormat,
                sourcePrefsBytesOverride = null
            ).getOrThrow()
            prefsRes.rollbackPath?.let { rollbacks += RollbackEntry(prefsRes.prefsPath, it) }
            logs += "✓ playerprefs.xml: sao chép ${prefsRes.updatedKeysCount} khóa gameplay (đã lọc bỏ token/tài khoản cũ)"

            val session = if (rollbacks.isNotEmpty()) {
                quickEngine.saveRollbackSession(
                    packageName = scan.packageName,
                    uid = targetUid,
                    summary = "Chuyển Save UID $sourceUid → $targetUid ($copied tệp)",
                    entries = rollbacks
                )
            } else null

            UidCloneResult(
                copiedFilesCount = copied,
                syncedPrefsKeys = prefsRes.updatedKeysCount,
                sourceUid = sourceUid,
                targetUid = targetUid,
                logs = logs,
                rollbackSession = session
            )
        }
    }

    suspend fun importSkdbToActiveUid(
        scan: QuickModScanResult,
        skdbArchive: File,
        targetUid: String
    ): Result<UidCloneResult> = withContext(Dispatchers.IO) {
        runCatching {
            check(scan.hasRoot) { "Cần quyền Root để nhập .skdb sang UID" }
            require(targetUid.isNotBlank()) { "Cần UID tài khoản đích đang đăng nhập" }
            require(skdbArchive.exists()) { "Không tìm thấy tệp sao lưu: ${skdbArchive.name}" }

            val bundle = loadSoulKnightBundle() ?: error("Không tải được profile Soul Knight")
            val profile = bundle.profile
            rootBackend.forceStopPackage(scan.packageName)

            val stageDir = File(context.cacheDir, "reuid_stage_${System.nanoTime()}").apply { mkdirs() }
            try {
                val extracted = rustCore.verifyAndExtractToStaging(skdbArchive, null, stageDir)
                val rollbacks = mutableListOf<RollbackEntry>()
                val logs = mutableListOf<String>()
                var copied = 0

                // Auto-detect source UID inside the backup archive
                val detectedSourceUid = extracted
                    .mapNotNull { uidShardRegex.matchEntire(File(it.targetRelativePath).name)?.groupValues?.getOrNull(2) }
                    .groupingBy { it }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key
                    .orEmpty()

                var prefsBytes: ByteArray? = null
                for (item in extracted) {
                    val localFile = File(item.extractedDiskPath)
                    if (!localFile.exists()) continue
                    if (item.isSharedPrefs) {
                        prefsBytes = localFile.readBytes()
                        continue
                    }

                    val name = File(item.targetRelativePath).name
                    val targetName: String? = when {
                        name.equals("game.data", ignoreCase = true) -> "game.data"
                        else -> {
                            val m = uidShardRegex.matchEntire(name)
                            if (m != null && (detectedSourceUid.isEmpty() || m.groupValues[2].equals(detectedSourceUid, ignoreCase = true))) {
                                "${m.groupValues[1]}_${targetUid}_${m.groupValues[3]}"
                            } else {
                                null // Skip unrelated/default shadow files inside archive!
                            }
                        }
                    }

                    if (targetName == null) continue
                    val targetPath = "${scan.filesDir}/$targetName"
                    val existedBefore = rootBackend.exists(targetPath)
                    var bytes = localFile.readBytes()

                    if (targetName.startsWith("setting_", ignoreCase = true)) {
                        val codec = if (isModernPath(targetName)) "sk_aes_v2" else "sk_des_default"
                        runCatching {
                            val txt = rustCore.decryptBytes(profile, codec, bytes).toString(Charsets.UTF_8)
                            val patched = rustCore.patchJsonPath(txt, "$.ChillyUid", JsonPrimitive(targetUid))
                            val min = validateAndMinify(patched, targetName)
                            bytes = encryptAndVerify(profile, codec, min, bytes, targetName)
                        }
                    }

                    val snap = rootBackend.writeBytesTransactional(targetPath, bytes, null, createRollback = existedBefore).getOrThrow()
                    if (!existedBefore) {
                        rollbacks += RollbackEntry(targetPath, "", createdNew = true)
                    } else if (snap != null) {
                        rollbacks += RollbackEntry(targetPath, snap.absolutePath)
                    }
                    copied++
                    logs += "✓ $name → $targetName"
                }

                val prefsRes = formatSyncer.clonePrefsBetweenUids(
                    profile = profile,
                    packageName = scan.packageName,
                    sourceUid = detectedSourceUid,
                    targetUid = targetUid,
                    preferModern = scan.preferModernFormat,
                    sourcePrefsBytesOverride = prefsBytes
                ).getOrThrow()
                prefsRes.rollbackPath?.let { rollbacks += RollbackEntry(prefsRes.prefsPath, it) }
                logs += "✓ playerprefs.xml: nạp ${prefsRes.updatedKeysCount} khóa từ ${skdbArchive.name} sang UID $targetUid (đã lọc bỏ tài khoản cũ)"

                val session = if (rollbacks.isNotEmpty()) {
                    quickEngine.saveRollbackSession(
                        packageName = scan.packageName,
                        uid = targetUid,
                        summary = "Nhập ${skdbArchive.name} → UID $targetUid ($copied tệp)",
                        entries = rollbacks
                    )
                } else null

                UidCloneResult(
                    copiedFilesCount = copied,
                    syncedPrefsKeys = prefsRes.updatedKeysCount,
                    sourceUid = detectedSourceUid.ifBlank { "backup" },
                    targetUid = targetUid,
                    logs = logs,
                    rollbackSession = session
                )
            } finally {
                stageDir.deleteRecursively()
            }
        }
    }

    // =========================================================================
    // 3. LIVE SAVE PRESET EXTRACTOR (AUTO-UPDATE FOR SOUL KNIGHT 8.9 / 9.0+)
    // =========================================================================
    suspend fun extractPresetsFromLiveSave(scan: QuickModScanResult): Result<PresetExtractResult> = withContext(Dispatchers.IO) {
        runCatching {
            check(scan.hasRoot) { "Cần quyền Root để quét dữ liệu save trên máy" }
            val bundle = loadSoulKnightBundle() ?: error("Không tải được profile Soul Knight")
            val profile = bundle.profile
            val t = scan.targets

            val extracted = linkedMapOf<String, JsonElement>()
            val details = mutableListOf<String>()

            // 1. item_data
            t.itemFile?.let { path ->
                val isModern = isModernPath(path)
                val codec = if (isModern) "sk_aes_v2" else "sk_des_default"
                runCatching {
                    val raw = rootBackend.readBytes(path).getOrThrow()
                    val obj = json.parseToJsonElement(rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)) as? JsonObject
                        ?: return@runCatching

                    (obj["materials"] as? JsonObject)?.let { m ->
                        val cleaned = m.entries
                            .filter { (k, _) -> !isForbiddenServerMaterial(k) }
                            .associate { (k, _) ->
                                val qty = when {
                                    k.startsWith("material_tape_") || k.startsWith("material_zongzi_leaf_") -> 1
                                    k.startsWith("material_c") ||
                                        k.startsWith("material_skill_") ||
                                        k.startsWith("material_skin_fragment_") ||
                                        k.startsWith("material_mech_fragment_") -> 20
                                    k == "material_jewelry_fragment" -> 99
                                    else -> 500
                                }
                                k to JsonPrimitive(qty)
                            }
                        if (cleaned.isNotEmpty()) {
                            extracted["materials_all"] = JsonObject(cleaned)
                            details += "Nguyên liệu: ${cleaned.size}"
                        }
                    }

                    (obj["seeds"] as? JsonObject)?.let { s ->
                        if (s.isNotEmpty()) {
                            extracted["seeds_all"] = JsonObject(s.keys.associateWith { JsonPrimitive(99) })
                            details += "Hạt giống: ${s.size}"
                        }
                    }

                    (obj["blueprints"] as? JsonObject)?.let { b ->
                        if (b.isNotEmpty()) {
                            extracted["blueprints_modern"] = JsonObject(b.keys.associateWith { JsonPrimitive(2) })
                            extracted["blueprints_legacy"] = JsonObject(b.keys.associateWith { JsonPrimitive("Researched") })
                            details += "Bản vẽ: ${b.size}"
                        }
                    }

                    (obj["tokenTickets"] as? JsonObject)?.let { tk ->
                        if (tk.isNotEmpty()) {
                            extracted["token_tickets_all"] = JsonObject(tk.keys.associateWith { JsonPrimitive(99) })
                            details += "Phiếu: ${tk.size}"
                        }
                    }

                    (obj["mythicWeapons"] as? JsonArray)?.let { mw ->
                        val norm = mw.mapNotNull { el ->
                            ((el as? JsonObject)?.get("id") as? JsonPrimitive)?.intOrNull
                        }.filter { it >= 0 }
                            .distinct()
                            .sorted()
                            .map { id ->
                                JsonObject(mapOf("id" to JsonPrimitive(id), "level" to JsonPrimitive(3)))
                            }
                        if (norm.isNotEmpty()) {
                            extracted["mythic_weapons_all"] = JsonArray(norm)
                            details += "Vũ khí Thần thoại: ${norm.size}"
                        }
                    }

                    (obj["jewelryData"] as? JsonObject)?.let { jew ->
                        if (jew.isNotEmpty()) {
                            val norm = JsonObject(jew.mapValues { (_, v) ->
                                val o = v as? JsonObject ?: return@mapValues v
                                JsonObject(o + ("durability" to JsonPrimitive(100)))
                            })
                            extracted[if (isModern) "jewelry_modern" else "jewelry_legacy"] = norm
                            details += "Trang sức: ${jew.size}"
                        }
                    }

                    (obj["handStyleIndexList"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.let {
                        extracted["hand_styles_all"] = it
                    }
                }
            }

            // 2. weapon_evolution_data
            t.weaponEvolutionFile?.let { path ->
                val codec = if (isModernPath(path)) "sk_aes_v2" else "sk_des_default"
                runCatching {
                    val raw = rootBackend.readBytes(path).getOrThrow()
                    val obj = json.parseToJsonElement(rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)) as? JsonObject
                    val weapons = obj?.get("weapons") as? JsonObject
                    if (weapons != null && weapons.isNotEmpty()) {
                        extracted["weapon_evolutions_all"] = weapons
                        details += "Vũ khí tiến hóa: ${weapons.size}"
                    }
                }
            }

            // 3. statistic (Forge Table & Cellar weapons from object2ObtainTime + object2PassLevel + _weaponUsedTimes)
            t.statisticFile?.let { path ->
                val codec = if (isModernPath(path)) "sk_aes_v2" else "sk_des_statistic"
                runCatching {
                    val raw = rootBackend.readBytes(path).getOrThrow()
                    val root = json.parseToJsonElement(rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)) as? JsonObject
                    val forgeKeys = linkedSetOf<String>()
                    fun collectWeaponKeys(obj: JsonObject?) {
                        obj?.keys?.forEach { k ->
                            val isSkinSuffix = Regex("_s_\\d+$").containsMatchIn(k)
                            if (k != "Any" && !isSkinSuffix &&
                                (k.startsWith("weapon_") || k.startsWith("ring_") || k.startsWith("transform_weapon_") ||
                                    k in setOf("ArtifactBow", "ArtifactStaff", "ArtifactSword"))
                            ) {
                                forgeKeys += k
                            }
                        }
                    }
                    collectWeaponKeys(root?.get("object2ObtainTime") as? JsonObject)
                    collectWeaponKeys(root?.get("object2PassLevel") as? JsonObject)
                    val used = ((root?.get("StatisticsData") as? JsonObject)?.get("WeaponGameStatisticData") as? JsonObject)
                        ?.get("_weaponUsedTimes") as? JsonObject
                    collectWeaponKeys(used)
                    if (forgeKeys.isNotEmpty()) {
                        extracted["forge_weapons_all"] = JsonObject(forgeKeys.associateWith { JsonPrimitive(8) })
                        details += "Bàn Rèn & Sổ tay vũ khí: ${forgeKeys.size}"
                    }
                }
            }

            // 4. season_data (Chips)
            t.seasonFile?.let { path ->
                val isModern = isModernPath(path)
                val codec = if (isModern) "sk_aes_v2" else "sk_des_default"
                runCatching {
                    val raw = rootBackend.readBytes(path).getOrThrow()
                    val obj = json.parseToJsonElement(rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)) as? JsonObject
                    val chips = obj?.get("chips") as? JsonArray
                    if (chips != null && chips.isNotEmpty()) {
                        val norm = JsonArray(chips.map { el ->
                            val o = el as? JsonObject ?: return@map el
                            JsonObject(o + ("level" to JsonPrimitive(10)) + ("refineLevel" to JsonPrimitive(10)))
                        })
                        extracted[if (isModern) "season_chips_modern" else "season_chips_legacy"] = norm
                        details += "Chip mùa giải: ${chips.size}"
                    }
                }
            }

            // 5. monsrise_data
            t.monsriseFile?.let { path ->
                val codec = if (isModernPath(path)) "sk_aes_v2" else "sk_des_default"
                runCatching {
                    val raw = rootBackend.readBytes(path).getOrThrow()
                    val obj = json.parseToJsonElement(rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)) as? JsonObject
                    (obj?.get("CollectedMonsters") as? JsonObject)?.takeIf { it.isNotEmpty() }?.let { m ->
                        extracted["monsrise_monsters_all"] = JsonObject(m.keys.associateWith { JsonPrimitive(5) })
                        details += "Quái vật: ${m.size}"
                    }
                    (obj?.get("CollectedEmblems") as? JsonObject)?.takeIf { it.isNotEmpty() }?.let { e ->
                        extracted["monsrise_emblems_all"] = JsonObject(e.keys.associateWith { JsonPrimitive(8) })
                        details += "Ấn ký: ${e.size}"
                    }
                    (obj?.get("unlockedContents") as? JsonArray)?.takeIf { it.isNotEmpty() }?.let {
                        extracted["monsrise_unlocked_contents_all"] = it
                    }
                }
            }

            // 6. misc_data
            t.miscFile?.let { path ->
                val codec = if (isModernPath(path)) "sk_aes_v2" else "sk_des_default"
                runCatching {
                    val raw = rootBackend.readBytes(path).getOrThrow()
                    val obj = json.parseToJsonElement(rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)) as? JsonObject
                    (obj?.get("unlockedKillEffectIds") as? JsonArray)?.takeIf { it.isNotEmpty() }?.let {
                        extracted["kill_effects_all"] = it
                        details += "Hiệu ứng kết liễu: ${it.size}"
                    }
                }
            }

            // 7. escape_season_data (Maps, Beacons, Heroes, NPCs, Craft Blueprints, Upgrades)
            t.escapeSeasonFile?.let { path ->
                val codec = if (isModernPath(path)) "sk_aes_v2" else "sk_des_default"
                runCatching {
                    val raw = rootBackend.readBytes(path).getOrThrow()
                    val obj = json.parseToJsonElement(rustCore.decryptBytes(profile, codec, raw).toString(Charsets.UTF_8)) as? JsonObject
                        ?: return@runCatching
                    (obj["visitedEscapeSceneNames"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.let {
                        extracted["escape_scenes_all"] = it
                        details += "Bản đồ Đảo Điên: ${it.size}"
                    }
                    (obj["activatedBeacons"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.let {
                        extracted["escape_beacons_all"] = it
                    }
                    (obj["unlockedHeroes"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.let {
                        extracted["escape_heroes_all"] = it
                    }
                    (obj["rescuedNpcIds"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.let {
                        extracted["escape_npcs_all"] = it
                    }
                    (obj["unlockedCraftBlueprintIds"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.let {
                        extracted["escape_craft_blueprints_all"] = it
                        details += "Bản vẽ chế tạo Đảo Điên: ${it.size}"
                    }
                    (obj["upgradeBlueprints"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.let { arr ->
                        val norm = JsonArray(arr.mapNotNull { el ->
                            val o = el as? JsonObject ?: return@mapNotNull null
                            val id = (o["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                            JsonObject(
                                mapOf(
                                    "id" to JsonPrimitive(id),
                                    "started" to JsonPrimitive(false),
                                    "completed" to JsonPrimitive(true),
                                    "elapsedGameTimeSeconds" to JsonPrimitive(0.0)
                                )
                            )
                        })
                        if (norm.isNotEmpty()) {
                            extracted["escape_upgrade_blueprints_all"] = norm
                        }
                    }
                }
            }

            check(extracted.isNotEmpty()) { "Không trích xuất được vật phẩm mới nào từ save hiện tại" }
            val info = profileRepository.savePresetOverrideMap(profile.id, extracted).getOrThrow()
            PresetExtractResult(
                extractedGroups = extracted.size,
                totalEntries = info.totalEntriesCount,
                details = details,
                overrideInfo = info
            )
        }
    }

    private fun validateAndMinify(doc: String, label: String): String {
        val valRes = rustCore.validateContent(doc, DataFormat.JSON)
        check(valRes.isValid) { "Kiểm tra cấu trúc JSON thất bại cho $label: ${valRes.errorMessage}" }
        return rustCore.minifyJson(doc).getOrThrow()
    }

    private fun encryptAndVerify(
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
            "Kiểm chứng mã hóa ngược thất bại cho $label ($codec)!"
        }
        return encoded
    }

    private suspend fun loadSoulKnightBundle(): LoadedProfileBundle? {
        val list = profileRepository.profiles.value.ifEmpty { profileRepository.loadAllProfiles() }
        return list.firstOrNull { it.profile.id == "chillyroom.soul_knight" }
    }

    private fun isModernPath(path: String): Boolean =
        path.endsWith(".data.new", ignoreCase = true) || path.endsWith(".data.rij", ignoreCase = true)

    companion object {
        private val UNRELEASED_MASTER_MAT_REGEX =
            Regex("^material_c\\d+_(?:master_insight|master_inspiration|mentor_wish)$")

        internal fun isForbiddenServerMaterial(key: String): Boolean =
            key == "material_bp_point" ||
                key.startsWith("material_activity_coin") ||
                key == "material_master_insight" ||
                key == "material_master_enlightenment" ||
                key == "material_mentor_wish" ||
                UNRELEASED_MASTER_MAT_REGEX.matches(key)
    }
}
