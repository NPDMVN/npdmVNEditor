use crate::codec::{decrypt_with_profile, encrypt_with_profile, match_file_rule};
use crate::error::{DmeditError, Result};
use crate::model::GameProfile;
use crate::plist_sync::{
    inspect_plist, list_plist_entries, normalize_uid_value, patch_plist_single_key,
    sanitize_plist_for_share, set_plist_int_flags, sync_game_data_to_plist, IosPlistSummary,
    PlistEntryView, PlistSyncOptions,
};
use crate::sanitizer::sanitize_json_text;
use regex::Regex;
use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};
use std::collections::{BTreeMap, BTreeSet, HashSet};
use std::io::{Cursor, Read, Write};
use zip::write::SimpleFileOptions;
use zip::{CompressionMethod, ZipArchive, ZipWriter};

pub const SUPPORTED_GAME_VERSION: &str = "8.9.0";
pub const MAX_GEMS: i64 = 99_999_999;
pub const MAX_FISH_CHIPS: i64 = 999_999;
pub const MAX_SEASON_COINS: i64 = 99_999_999;
pub const MAX_ESCAPE_MONEY: i64 = 99_999_999;
pub const FISH_CHIPS_ITEM: &str = "material_fish";

// Anti-Zip-Bomb & mobile Safari RAM guardrails
pub const MAX_ARCHIVE_INPUT_BYTES: usize = 150 * 1024 * 1024;
pub const MAX_ARCHIVE_ENTRIES: usize = 8_000;
pub const MAX_ENTRY_UNCOMPRESSED_BYTES: usize = 32 * 1024 * 1024;
pub const MAX_TOTAL_UNCOMPRESSED_BYTES: usize = 200 * 1024 * 1024;
const INITIAL_ENTRY_CAPACITY_CAP: usize = 1024 * 1024;

const MINIMAL_ESCAPE_TEMPLATE: &str = r#"{"version":1,"maxRaidSessionId":0,"money":0,"playerBag":{"slotCount":0,"slots":[]},"safeSlots":{"slotCount":0,"slots":[]},"weaponSlots":{"slotCount":0,"slots":[]},"consumableSlots":{"slotCount":0,"slots":[]},"bagSlots":{"slotCount":0,"slots":[]},"armorSlots":{"slotCount":0,"slots":[]},"talismanSlots":{"slotCount":0,"slots":[]},"warehouse":{"slotCount":64,"slots":[]},"deathBox":{"hasDeathBox":false,"sceneName":null,"x":0.0,"y":0.0,"z":0.0,"items":{"slotCount":0,"slots":[]}},"selectedHero":"Knight","selectedSkin":0,"selectedSkill":0,"selectedHeroInitialized":false,"recentSkinByHero":{},"visitedEscapeSceneNames":[],"hasEscapedTutorial":false,"activatedBeacons":[],"submittedBeacons":[],"unlockedHeroes":[],"rescuedHeroes":[],"rescuedNpcIds":[],"buildings":[],"upgradeBlueprints":[],"markedItemIds":[],"firstKilledEnemySpawnerKeys":[],"builtBridgeKeys":[],"achievedNodeKeys":[],"hasPendingHeroLoss":false,"pendingHeroLossHero":"None","hasPlayedEndScene":false,"totalIronMoneyEarned":0,"escapeGoldCupClaimedRewardLevel":0,"explorerTreasureMapLastClaimDay":0,"unlockedCraftBlueprintIds":[],"pendingCraftBlueprintItemIds":[]}"#;
const MINIMAL_MONSRISE_TEMPLATE: &str = r#"{"version":1,"lastCharacterIdx":0,"lastCharacterSkinIdx":0,"maxClearLevel":0,"lastLevelIndex":0,"unlockedContents":[],"battleSaveData":null,"pveGameTimes":0,"usingTeamIdx":0,"monsterTeams":[],"weeklyExchangeTimeRecord":{"lastRecord":0},"weeklyExchangeRecords":[],"monsterShopUniqueSeed":0,"monsterChestOpenTimesTotal":0,"monsterChestOpenTimesDaily":0,"CollectedMonsters":{},"replayList":[],"CollectedEmblems":{}}"#;
const MINIMAL_MISC_TEMPLATE: &str = r#"{"returningEventStartTimestamp":0,"returningEventCurrentDay":0,"returningEventLastUnlockDate":"","isReturnPlayerInit":false,"returnPlayerTrailHero":"None","returnPlayerTrailHeroStartTimestamp":0,"returnPlayerFactorCount":0,"returnPlayerRewardList":[],"returnPlayerRewardList790":[],"returnPlayerSelectSkinName":"","lastCheckInDay":0,"lastPopupGameFinishDay":0,"currentReturnCount":0,"hasGetFactorJuly":false,"hasGetFactorAugust":false,"unlockedKillEffectIds":[0,1],"equippedKillEffectIdByScene":[]}"#;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum ArchiveKind {
    StandardZip,
    ImazingApp,
    LooseFiles,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum IosEdition {
    Global,
    Vietnam,
    Unknown,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub enum VersionStatus {
    Supported,
    Unsupported,
    Unknown,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LooseFileInput {
    pub path: String,
    pub bytes: Vec<u8>,
}

#[derive(Debug, Clone)]
pub struct LoadedIosWorkspace {
    pub kind: ArchiveKind,
    pub original_file_name: String,
    /// Map of normalized POSIX path (e.g. `Documents/game.data`) -> raw bytes
    pub entries: BTreeMap<String, Vec<u8>>,
    /// Base directory prefix for Documents (e.g. `Documents`, `Container/Documents`, `Documents/Documents`)
    pub documents_prefix: String,
    /// Exact archive path of the active `.plist` file, if present
    pub plist_path: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IosTargets {
    pub game_file: Option<String>,
    pub plist_file: Option<String>,
    pub item_file: Option<String>,
    pub weapon_evolution_file: Option<String>,
    pub statistic_file: Option<String>,
    pub season_file: Option<String>,
    pub escape_season_file: Option<String>,
    pub monsrise_file: Option<String>,
    pub misc_file: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ArchiveEntryInfo {
    pub path: String,
    pub name: String,
    pub size_bytes: usize,
    pub codec: String,
    pub label: String,
    pub is_plist: bool,
    pub is_editable_json: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IosInspectionResult {
    pub archive_kind: ArchiveKind,
    pub original_file_name: String,
    pub edition: IosEdition,
    pub bundle_id: Option<String>,
    pub is_experimental_edition: bool,
    pub game_version: Option<String>,
    pub version_status: VersionStatus,
    pub can_quick_patch: bool,
    pub can_patch_game_data: bool,
    pub blocking_reason_vi: Option<String>,
    pub blocking_reason_en: Option<String>,
    pub warnings_vi: Vec<String>,
    pub warnings_en: Vec<String>,
    pub has_plist: bool,
    pub plist_summary: Option<IosPlistSummary>,
    pub available_uids: Vec<String>,
    pub active_uid: String,
    pub selected_uid: String,
    pub prefer_modern_format: bool,
    pub targets: IosTargets,
    pub available_heroes: Vec<String>,
    pub available_pets_count: usize,
    pub local_fish_chips: Option<i64>,
    pub protected_items_found: Vec<String>,
    pub entries: Vec<ArchiveEntryInfo>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IosQuickModPlan {
    #[serde(default)]
    pub selected_uid: String,

    // Group 1: game.data + .plist
    #[serde(default = "default_true")]
    pub unlock_heroes: bool,
    #[serde(default = "default_true")]
    pub max_hero_levels: bool,
    #[serde(default = "default_hero_level")]
    pub hero_level_target: i64,
    #[serde(default = "default_true")]
    pub unlock_skins: bool,
    #[serde(default)]
    pub skip_restricted_skins: bool,
    #[serde(default)]
    pub gem_skins_only: bool,
    #[serde(default)]
    pub selected_heroes: Vec<String>,
    #[serde(default = "default_true")]
    pub unlock_skills: bool,
    #[serde(default = "default_true")]
    pub unlock_pets: bool,
    #[serde(default = "default_true")]
    pub enable_reborn_card: bool,
    #[serde(default = "default_true")]
    pub max_room_objects: bool,

    // Group 2: Currencies
    #[serde(default = "default_true")]
    pub edit_gems: bool,
    #[serde(default = "default_gems")]
    pub gems_value: Option<i64>,
    #[serde(default)]
    pub edit_fish_chips: bool,
    #[serde(default = "default_fish")]
    pub fish_chips_value: Option<i64>,
    #[serde(default = "default_true")]
    pub edit_season_coins: bool,
    #[serde(default = "default_season_coins")]
    pub season_coins_value: Option<i64>,
    #[serde(default)]
    pub edit_escape_money: bool,
    #[serde(default = "default_escape_money")]
    pub escape_money_value: Option<i64>,

    // Group 3: item_data
    #[serde(default = "default_true")]
    pub full_materials: bool,
    #[serde(default = "default_material_qty")]
    pub material_qty: i64,
    #[serde(default = "default_true")]
    pub full_seeds: bool,
    #[serde(default = "default_seed_qty")]
    pub seed_qty: i64,
    #[serde(default = "default_true")]
    pub full_blueprints: bool,
    #[serde(default = "default_true")]
    pub full_tickets: bool,
    #[serde(default = "default_ticket_qty")]
    pub ticket_qty: i64,
    #[serde(default = "default_true")]
    pub unlock_garden_and_moto: bool,
    #[serde(default = "default_true")]
    pub full_mythic_weapons: bool,
    #[serde(default = "default_true")]
    pub full_jewelry: bool,

    // Group 4: Specialized shards & modes
    #[serde(default = "default_true")]
    pub full_weapon_evolutions: bool,
    #[serde(default = "default_true")]
    pub unlock_all_forge_weapons: bool,
    #[serde(default = "default_true")]
    pub full_season_chips_and_skills: bool,
    #[serde(default)]
    pub expand_escape_storage: bool,
    #[serde(default = "default_true")]
    pub full_monster_rise: bool,
    #[serde(default = "default_true")]
    pub full_kill_effects: bool,
    #[serde(default = "default_true")]
    pub unlock_all_game_modes: bool,
    #[serde(default = "default_true")]
    pub unlock_escape_maps_and_base: bool,
    #[serde(default = "default_true")]
    pub unlock_escape_craft_blueprints: bool,

    // Safety
    #[serde(default = "default_true")]
    pub skip_protected_ownership_items: bool,
    #[serde(default = "default_true")]
    pub auto_create_missing_mode_files: bool,
}

fn default_true() -> bool { true }
fn default_hero_level() -> i64 { 7 }
fn default_gems() -> Option<i64> { Some(500_000) }
fn default_fish() -> Option<i64> { Some(50) }
fn default_season_coins() -> Option<i64> { Some(100_000) }
fn default_escape_money() -> Option<i64> { Some(500_000) }
fn default_material_qty() -> i64 { 500 }
fn default_seed_qty() -> i64 { 99 }
fn default_ticket_qty() -> i64 { 99 }

impl Default for IosQuickModPlan {
    fn default() -> Self {
        Self::cloud_safe_defaults()
    }
}

impl IosQuickModPlan {
    pub fn cloud_safe_defaults() -> Self {
        Self {
            selected_uid: String::new(),
            unlock_heroes: true,
            max_hero_levels: true,
            hero_level_target: 7,
            unlock_skins: true,
            skip_restricted_skins: false,
            gem_skins_only: false,
            selected_heroes: Vec::new(),
            unlock_skills: true,
            unlock_pets: true,
            enable_reborn_card: true,
            max_room_objects: true,
            edit_gems: true,
            gems_value: Some(500_000),
            edit_fish_chips: false,
            fish_chips_value: Some(50),
            edit_season_coins: true,
            season_coins_value: Some(100_000),
            edit_escape_money: false,
            escape_money_value: Some(500_000),
            full_materials: true,
            material_qty: 500,
            full_seeds: true,
            seed_qty: 99,
            full_blueprints: true,
            full_tickets: true,
            ticket_qty: 99,
            unlock_garden_and_moto: true,
            full_mythic_weapons: true,
            full_jewelry: true,
            full_weapon_evolutions: true,
            unlock_all_forge_weapons: true,
            full_season_chips_and_skills: true,
            expand_escape_storage: false,
            full_monster_rise: true,
            full_kill_effects: true,
            unlock_all_game_modes: true,
            unlock_escape_maps_and_base: true,
            unlock_escape_craft_blueprints: true,
            skip_protected_ownership_items: true,
            auto_create_missing_mode_files: true,
        }
    }

    pub fn touches_game_data(&self) -> bool {
        self.unlock_heroes
            || self.max_hero_levels
            || self.unlock_skins
            || self.unlock_skills
            || self.unlock_pets
            || self.enable_reborn_card
            || self.max_room_objects
            || self.edit_gems
            || self.unlock_all_game_modes
    }

    pub fn touches_item_data(&self) -> bool {
        self.edit_fish_chips
            || self.full_materials
            || self.full_seeds
            || self.full_blueprints
            || self.full_tickets
            || self.unlock_garden_and_moto
            || self.full_mythic_weapons
            || self.full_jewelry
    }

    pub fn touches_statistic_data(&self) -> bool {
        self.unlock_all_forge_weapons || self.unlock_all_game_modes
    }

    pub fn touches_season_data(&self) -> bool {
        self.edit_season_coins || self.full_season_chips_and_skills || self.unlock_all_game_modes
    }

    pub fn touches_escape_season_data(&self) -> bool {
        self.edit_escape_money
            || self.expand_escape_storage
            || self.unlock_escape_maps_and_base
            || self.unlock_escape_craft_blueprints
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct CloudSafetyReport {
    pub high_risk_vi: Vec<String>,
    pub high_risk_en: Vec<String>,
    pub medium_vi: Vec<String>,
    pub medium_en: Vec<String>,
    pub protections_vi: Vec<String>,
    pub protections_en: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlannedFileChange {
    pub path: String,
    pub codec: String,
    pub created_new: bool,
    pub orig_size: usize,
    pub new_size: usize,
    pub summary_vi: String,
    pub summary_en: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IosPatchPreview {
    pub selected_uid: String,
    pub edition: IosEdition,
    pub output_file_name: String,
    pub changes: Vec<PlannedFileChange>,
    pub plist_updated_keys_count: usize,
    pub skipped_notes_vi: Vec<String>,
    pub skipped_notes_en: Vec<String>,
    pub safety: CloudSafetyReport,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IosPatchApplyResult {
    pub preview: IosPatchPreview,
    pub archive_bytes: Vec<u8>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SharedExportResult {
    pub output_file_name: String,
    pub archive_bytes: Vec<u8>,
    pub included_files: Vec<String>,
    pub removed_plist_keys_count: usize,
    pub removed_plist_keys_sample: Vec<String>,
    pub stripped_json_keys_count: usize,
}

// ---------- Ownership Protection (Soul Knight 8.9.0) ----------

pub fn is_protected_hero_skin(hero_key: &str, skin_key: i64) -> bool {
    hero_key.eq_ignore_ascii_case("AiGirl") && skin_key == 10
}

pub fn is_protected_pet(pet_key: &str) -> bool {
    pet_key.eq_ignore_ascii_case("MuscleReindeer")
}

pub fn is_protected_kill_effect(effect_id: i64) -> bool {
    matches!(effect_id, 9 | 10)
}

pub fn is_protected_weapon_skin(skin_id: &str) -> bool {
    skin_id.eq_ignore_ascii_case("weapon_012_s_1") || skin_id.eq_ignore_ascii_case("weapon_300_s_1")
}

fn filter_weapon_evolutions(preset: &Map<String, Value>, skip_protected: bool) -> Map<String, Value> {
    if !skip_protected {
        return preset.clone();
    }
    let mut out = Map::new();
    for (wid, raw) in preset {
        let Some(obj) = raw.as_object() else { continue };
        let level = obj.get("Level").and_then(|v| v.as_i64()).unwrap_or(0);
        let skins: Vec<String> = obj
            .get("UnlockedSkins")
            .and_then(|v| v.as_array())
            .map(|arr| arr.iter().filter_map(|s| s.as_str().map(|x| x.to_string())).collect())
            .unwrap_or_default();
        let allowed: Vec<String> = skins
            .iter()
            .filter(|s| !is_protected_weapon_skin(s))
            .cloned()
            .collect();
        if allowed.len() == skins.len() {
            out.insert(wid.clone(), Value::Object(obj.clone()));
        } else if !allowed.is_empty() {
            let mut cp = obj.clone();
            let cur_idx = cp.get("CurrentSkinIndex").and_then(|v| v.as_i64()).unwrap_or(1);
            let safe_idx = cur_idx.clamp(1, allowed.len() as i64);
            cp.insert("CurrentSkinIndex".into(), Value::Number(safe_idx.into()));
            cp.insert(
                "UnlockedSkins".into(),
                Value::Array(allowed.into_iter().map(Value::String).collect()),
            );
            out.insert(wid.clone(), Value::Object(cp));
        } else if level > 0 {
            let mut cp = obj.clone();
            cp.insert("CurrentSkinIndex".into(), Value::Number(0.into()));
            cp.insert("UnlockedSkins".into(), Value::Array(Vec::new()));
            out.insert(wid.clone(), Value::Object(cp));
        }
    }
    out
}

pub fn detect_protected_items(
    game: Option<&Value>,
    weapon_evolution: Option<&Value>,
    misc: Option<&Value>,
) -> Vec<String> {
    let mut found = Vec::new();
    if let Some(sl) = game.and_then(|g| g.get("skinLock")).and_then(|v| v.as_object()) {
        for (hero, arr) in sl {
            if let Some(entries) = arr.as_array() {
                for e in entries {
                    if let (Some(sk), Some(val)) = (
                        e.get("Key").and_then(|v| v.as_i64()),
                        e.get("Value").and_then(|v| v.as_i64()),
                    ) {
                        if val == 1 && is_protected_hero_skin(hero, sk) {
                            found.push(format!("{hero} Skin #{sk} (c_37_s_10)"));
                        }
                    }
                }
            }
        }
    }
    if let Some(pu) = game.and_then(|g| g.get("petUnlock")).and_then(|v| v.as_object()) {
        for (pet, v) in pu {
            if v.as_bool() == Some(true) && is_protected_pet(pet) {
                found.push(format!("{pet} (pet_58)"));
            }
        }
    }
    if let Some(weapons) = weapon_evolution.and_then(|w| w.get("weapons")).and_then(|v| v.as_object()) {
        for raw in weapons.values() {
            if let Some(skins) = raw.get("UnlockedSkins").and_then(|v| v.as_array()) {
                for s in skins {
                    if let Some(id) = s.as_str() {
                        if is_protected_weapon_skin(id) {
                            found.push(id.to_string());
                        }
                    }
                }
            }
        }
    }
    if let Some(kills) = misc
        .and_then(|m| m.get("unlockedKillEffectIds"))
        .and_then(|v| v.as_array())
    {
        let mut ids: BTreeSet<i64> = BTreeSet::new();
        for el in kills {
            if let Some(id) = el.as_i64() {
                if is_protected_kill_effect(id) {
                    ids.insert(id);
                }
            }
        }
        for id in ids {
            found.push(format!("customization_kill_effect_{id}"));
        }
    }
    found
}

// ---------- Archive Loading & Path Normalization ----------

pub fn is_zip_magic(bytes: &[u8]) -> bool {
    bytes.len() >= 4 && &bytes[..4] == b"PK\x03\x04"
}

fn normalize_archive_path(raw: &str) -> Option<String> {
    let replaced = raw.replace('\\', "/");
    let parts: Vec<&str> = replaced
        .split('/')
        .filter(|p| !p.is_empty() && *p != ".")
        .collect();
    if parts.is_empty() || parts.iter().any(|p| *p == "..") {
        return None;
    }
    // Skip macOS AppleDouble / __MACOSX junk entries
    if parts.iter().any(|p| *p == "__MACOSX") {
        return None;
    }
    if let Some(last) = parts.last() {
        if last.starts_with("._") || *last == ".DS_Store" {
            return None;
        }
    }
    Some(parts.join("/"))
}

fn basename(path: &str) -> &str {
    path.rsplit('/').next().unwrap_or(path)
}

fn parent_dir(path: &str) -> &str {
    match path.rfind('/') {
        Some(idx) => &path[..idx],
        None => "",
    }
}

fn is_target_plist_name(name: &str) -> bool {
    let lower = name.to_ascii_lowercase();
    lower == "com.chillyroom.dungeonshooter.plist"
        || lower == "com.chillyroom.dungeonshooter.ios.vn.plist"
}

fn is_imazing_metadata_plist(path: &str) -> bool {
    let lower = path.to_ascii_lowercase();
    lower == "info.plist" || lower == "manifest.plist" || lower == "metadata.plist"
}

fn is_skippable_ios_cache_path(norm: &str) -> bool {
    let dirs: Vec<String> = norm
        .split('/')
        .map(|s| s.to_ascii_lowercase())
        .collect();
    if dirs.len() < 2 {
        return false;
    }
    let parent_dirs = &dirs[..dirs.len() - 1];
    if parent_dirs.first().map(|s| s.as_str()) == Some("tmp") {
        return true;
    }
    for pair in parent_dirs.windows(2) {
        if pair[0] == "library"
            && matches!(
                pair[1].as_str(),
                "caches"
                    | "webkit"
                    | "httpstorages"
                    | "splashboard"
                    | "saved application state"
                    | "cookies"
            )
        {
            return true;
        }
    }
    false
}

pub fn load_workspace_from_zip(bytes: &[u8], original_file_name: &str) -> Result<LoadedIosWorkspace> {
    if bytes.len() > MAX_ARCHIVE_INPUT_BYTES {
        return Err(DmeditError::Backup(format!(
            "Tệp gói vượt quá giới hạn an toàn {} MB (kích thước hiện tại: {:.1} MB).",
            MAX_ARCHIVE_INPUT_BYTES / (1024 * 1024),
            bytes.len() as f64 / (1024.0 * 1024.0)
        )));
    }
    if !is_zip_magic(bytes) {
        return Err(DmeditError::Backup(
            "Tệp không phải gói ZIP/.imazingapp hợp lệ (thiếu chữ ký PK).".into(),
        ));
    }
    let mut archive = ZipArchive::new(Cursor::new(bytes))
        .map_err(|e| DmeditError::Backup(format!("Không thể mở gói ZIP: {e}")))?;

    if archive.len() > MAX_ARCHIVE_ENTRIES {
        return Err(DmeditError::Backup(format!(
            "Gói ZIP chứa quá nhiều mục ({} > giới hạn an toàn {}).",
            archive.len(),
            MAX_ARCHIVE_ENTRIES
        )));
    }

    // Pass 1: inspect normalized entry paths (metadata only, zero decompression) to detect .imazingapp
    let mut has_container_dir = false;
    let mut has_info_plist = false;
    for i in 0..archive.len() {
        let entry = archive
            .by_index(i)
            .map_err(|e| DmeditError::Backup(format!("Lỗi đọc tiêu đề mục ZIP #{i}: {e}")))?;
        if entry.is_dir() {
            continue;
        }
        if let Some(norm) = normalize_archive_path(entry.name()) {
            if norm.starts_with("Container/") {
                has_container_dir = true;
            }
            if norm.eq_ignore_ascii_case("Info.plist") {
                has_info_plist = true;
            }
        }
    }

    let is_imazing = original_file_name.to_ascii_lowercase().ends_with(".imazingapp")
        || (has_container_dir && has_info_plist);

    // Pass 2: bounded extraction into memory (guards against Zip Bombs & spoofed headers)
    let mut entries = BTreeMap::new();
    let mut total_uncompressed: usize = 0;
    for i in 0..archive.len() {
        let entry = archive
            .by_index(i)
            .map_err(|e| DmeditError::Backup(format!("Lỗi đọc mục ZIP #{i}: {e}")))?;
        if entry.is_dir() {
            continue;
        }
        let Some(norm) = normalize_archive_path(entry.name()) else {
            continue;
        };
        if !is_imazing && is_skippable_ios_cache_path(&norm) {
            continue;
        }

        let initial_cap = (entry.size() as usize).min(INITIAL_ENTRY_CAPACITY_CAP);
        let mut buf = Vec::with_capacity(initial_cap);
        let max_read = (MAX_ENTRY_UNCOMPRESSED_BYTES as u64).saturating_add(1);
        entry.take(max_read).read_to_end(&mut buf)?;
        if buf.len() > MAX_ENTRY_UNCOMPRESSED_BYTES {
            return Err(DmeditError::Backup(format!(
                "Tệp \"{norm}\" vượt quá giới hạn giải nén an toàn {} MB/tệp.",
                MAX_ENTRY_UNCOMPRESSED_BYTES / (1024 * 1024)
            )));
        }

        total_uncompressed = total_uncompressed.saturating_add(buf.len());
        if total_uncompressed > MAX_TOTAL_UNCOMPRESSED_BYTES {
            return Err(DmeditError::Backup(format!(
                "Tổng dung lượng giải nén vượt quá giới hạn an toàn {} MB. Hãy chỉ nén thư mục Documents và Library/Preferences.",
                MAX_TOTAL_UNCOMPRESSED_BYTES / (1024 * 1024)
            )));
        }

        entries.insert(norm, buf);
    }

    let kind = if is_imazing {
        ArchiveKind::ImazingApp
    } else {
        ArchiveKind::StandardZip
    };

    finalize_workspace(kind, original_file_name.to_string(), entries)
}

pub fn load_workspace_from_loose_files(files: Vec<LooseFileInput>) -> Result<LoadedIosWorkspace> {
    if files.is_empty() {
        return Err(DmeditError::Backup("Chưa chọn tệp save nào.".into()));
    }
    if files.len() > MAX_ARCHIVE_ENTRIES {
        return Err(DmeditError::Backup(format!(
            "Số lượng tệp chọn vượt quá giới hạn an toàn {} tệp.",
            MAX_ARCHIVE_ENTRIES
        )));
    }
    // If the user selected a single ZIP / .imazingapp / renamed .json ZIP via the file picker, handle it seamlessly!
    if files.len() == 1 && is_zip_magic(&files[0].bytes) {
        return load_workspace_from_zip(&files[0].bytes, &files[0].path);
    }

    let mut entries = BTreeMap::new();
    let mut total_bytes: usize = 0;
    for f in files {
        if f.bytes.len() > MAX_ENTRY_UNCOMPRESSED_BYTES {
            return Err(DmeditError::Backup(format!(
                "Tệp \"{}\" vượt quá giới hạn an toàn {} MB/tệp.",
                f.path,
                MAX_ENTRY_UNCOMPRESSED_BYTES / (1024 * 1024)
            )));
        }
        total_bytes = total_bytes.saturating_add(f.bytes.len());
        if total_bytes > MAX_TOTAL_UNCOMPRESSED_BYTES {
            return Err(DmeditError::Backup(format!(
                "Tổng dung lượng các tệp vượt quá giới hạn an toàn {} MB.",
                MAX_TOTAL_UNCOMPRESSED_BYTES / (1024 * 1024)
            )));
        }
        let Some(norm) = normalize_archive_path(&f.path) else {
            continue;
        };
        if is_skippable_ios_cache_path(&norm) {
            continue;
        }
        let name = basename(&norm).to_string();
        let lower = name.to_ascii_lowercase();
        let target_path = if lower.ends_with(".plist") && !is_imazing_metadata_plist(&norm) {
            format!("Library/Preferences/{name}")
        } else if norm.contains('/') {
            norm
        } else {
            format!("Documents/{name}")
        };
        entries.insert(target_path, f.bytes);
    }
    finalize_workspace(ArchiveKind::LooseFiles, "iOS_Save.zip".into(), entries)
}

fn finalize_workspace(
    kind: ArchiveKind,
    original_file_name: String,
    entries: BTreeMap<String, Vec<u8>>,
) -> Result<LoadedIosWorkspace> {
    if entries.is_empty() {
        return Err(DmeditError::Backup("Gói tệp rỗng, không tìm thấy dữ liệu.".into()));
    }

    // Locate plist: prefer exact Soul Knight bundle plist under Preferences/, fallback to any Soul Knight plist
    let plist_path = entries
        .keys()
        .find(|p| p.to_ascii_lowercase().contains("preferences/") && is_target_plist_name(basename(p)))
        .or_else(|| entries.keys().find(|p| is_target_plist_name(basename(p))))
        .or_else(|| {
            entries.keys().find(|p| {
                let lower = p.to_ascii_lowercase();
                lower.contains("preferences/") && lower.ends_with(".plist")
            })
        })
        .cloned();

    // Locate Documents prefix from `game.data` or any `.data`/`.data.new` file
    let documents_prefix = entries
        .keys()
        .find(|p| basename(p).eq_ignore_ascii_case("game.data"))
        .or_else(|| {
            entries.keys().find(|p| {
                let b = basename(p).to_ascii_lowercase();
                b.ends_with(".data") || b.ends_with(".data.new") || b.ends_with(".data.rij")
            })
        })
        .map(|p| parent_dir(p).to_string())
        .unwrap_or_else(|| {
            if kind == ArchiveKind::ImazingApp {
                "Container/Documents".into()
            } else {
                "Documents".into()
            }
        });

    Ok(LoadedIosWorkspace {
        kind,
        original_file_name,
        entries,
        documents_prefix,
        plist_path,
    })
}

fn join_doc_path(prefix: &str, file_name: &str) -> String {
    if prefix.is_empty() {
        file_name.to_string()
    } else {
        format!("{prefix}/{file_name}")
    }
}

fn is_modern_path(path: &str) -> bool {
    let lower = path.to_ascii_lowercase();
    lower.ends_with(".data.new") || lower.ends_with(".data.rij")
}

pub fn match_uid_shard_file(file_name: &str) -> Option<(String, String, bool)> {
    let re = Regex::new(
        r"(?i)^([a-z0-9_]+?)_(pid_[A-Za-z0-9]+_[0-9]+|[0-9]+|LOCAL)_?\.data(?:\.(new|rij))?$",
    )
    .ok()?;
    let caps = re.captures(file_name)?;
    let prefix = caps[1].to_string();
    let uid = caps[2].to_string();
    let modern = caps.get(3).is_some();
    Some((prefix, uid, modern))
}

fn resolve_targets_for_uid(
    ws: &LoadedIosWorkspace,
    uid: &str,
    prefer_modern: bool,
) -> IosTargets {
    let doc_files: Vec<&String> = ws
        .entries
        .keys()
        .filter(|p| parent_dir(p) == ws.documents_prefix)
        .collect();

    let find_exact = |base_name: &str| -> Option<String> {
        doc_files
            .iter()
            .find(|p| basename(p).eq_ignore_ascii_case(base_name))
            .map(|p| (*p).clone())
    };

    let find_shard = |shard_prefix: &str| -> Option<String> {
        let mut modern_match = None;
        let mut legacy_match = None;
        for p in &doc_files {
            let name = basename(p);
            if !uid.is_empty() {
                if let Some((pfx, file_uid, is_mod)) = match_uid_shard_file(name) {
                    if pfx.eq_ignore_ascii_case(shard_prefix) && file_uid.eq_ignore_ascii_case(uid) {
                        if is_mod {
                            modern_match = Some((*p).clone());
                        } else {
                            legacy_match = Some((*p).clone());
                        }
                    }
                }
            } else {
                // Only when no UID exists (anonymous/no-UID fallback)
                let lower = name.to_ascii_lowercase();
                if lower == format!("{shard_prefix}.data.new") || lower == format!("{shard_prefix}.data.rij") {
                    modern_match = Some((*p).clone());
                } else if lower == format!("{shard_prefix}.data") {
                    legacy_match = Some((*p).clone());
                }
            }
        }
        if prefer_modern {
            modern_match.or(legacy_match)
        } else {
            legacy_match.or(modern_match)
        }
    };

    IosTargets {
        game_file: find_exact("game.data"),
        plist_file: ws.plist_path.clone(),
        item_file: find_shard("item_data"),
        weapon_evolution_file: find_shard("weapon_evolution_data"),
        statistic_file: find_shard("statistic"),
        season_file: find_shard("season_data"),
        escape_season_file: find_shard("escape_season_data"),
        monsrise_file: find_shard("monsrise_data"),
        misc_file: find_shard("misc_data"),
    }
}

fn detect_edition(bundle_id: Option<&str>) -> IosEdition {
    match bundle_id.map(|s| s.to_ascii_lowercase()).as_deref() {
        Some("com.chillyroom.dungeonshooter") => IosEdition::Global,
        Some("com.chillyroom.dungeonshooter.ios.vn") => IosEdition::Vietnam,
        _ => IosEdition::Unknown,
    }
}

fn decrypt_json_entry(profile: &GameProfile, path: &str, bytes: &[u8]) -> Result<(String, Value)> {
    let name = basename(path);
    let codec = match_file_rule(profile, name)
        .map(|r| r.codec.as_str())
        .unwrap_or("plain");
    let plain = decrypt_with_profile(profile, codec, bytes)?;
    let text = String::from_utf8(plain)
        .map_err(|e| DmeditError::Ast(format!("UTF-8 không hợp lệ tại '{name}': {e}")))?;
    let trimmed = text.trim_start_matches('\u{feff}');
    let val: Value = serde_json::from_str(trimmed)
        .map_err(|e| DmeditError::Ast(format!("JSON không hợp lệ tại '{name}': {e}")))?;
    Ok((codec.to_string(), val))
}

fn encrypt_and_verify_json(
    profile: &GameProfile,
    codec: &str,
    val: &Value,
    original_raw: Option<&[u8]>,
    label: &str,
) -> Result<Vec<u8>> {
    let minified = serde_json::to_string(val)
        .map_err(|e| DmeditError::Ast(format!("Lỗi xuất JSON '{label}': {e}")))?;
    let encoded = encrypt_with_profile(profile, codec, minified.as_bytes(), original_raw)?;
    let check = decrypt_with_profile(profile, codec, &encoded)?;
    if check != minified.as_bytes() {
        return Err(DmeditError::Verification(format!(
            "Xác minh round-trip thất bại tại '{label}'"
        )));
    }
    Ok(encoded)
}

pub fn inspect_ios_workspace(
    ws: &LoadedIosWorkspace,
    profile: &GameProfile,
    forced_uid: Option<&str>,
) -> Result<IosInspectionResult> {
    let plist_summary = match &ws.plist_path {
        Some(pp) => {
            let bytes = ws.entries.get(pp).ok_or_else(|| DmeditError::NotFound(pp.clone()))?;
            Some(inspect_plist(bytes, Some(pp))?)
        }
        None => None,
    };

    let bundle_id = plist_summary.as_ref().and_then(|s| s.bundle_id_hint.clone());
    let edition = detect_edition(bundle_id.as_deref());
    let is_experimental_edition = edition == IosEdition::Vietnam;
    let game_version = plist_summary.as_ref().and_then(|s| s.config_version.clone());

    let version_status = match game_version.as_deref() {
        Some(v) if v.trim() == SUPPORTED_GAME_VERSION => VersionStatus::Supported,
        Some(_) => VersionStatus::Unsupported,
        None => VersionStatus::Unknown,
    };

    // Collect UIDs from both plist and Documents/*.data filenames
    let mut uids_ordered: Vec<String> = Vec::new();
    let mut push_uid = |u: &str| {
        if let Some(norm) = normalize_uid_value(u) {
            if !uids_ordered.iter().any(|x| x.eq_ignore_ascii_case(&norm)) {
                uids_ordered.push(norm);
            }
        }
    };

    let active_uid = plist_summary
        .as_ref()
        .and_then(|s| s.active_uid_hint.clone())
        .unwrap_or_default();
    if !active_uid.is_empty() {
        push_uid(&active_uid);
    }
    if let Some(ref ps) = plist_summary {
        for u in &ps.observed_uids {
            push_uid(u);
        }
    }
    for p in ws.entries.keys() {
        if parent_dir(p) == ws.documents_prefix {
            if let Some((_, file_uid, _)) = match_uid_shard_file(basename(p)) {
                push_uid(&file_uid);
            }
        }
    }

    let selected_uid = forced_uid
        .filter(|u| !u.trim().is_empty())
        .map(|u| u.to_string())
        .or_else(|| (!active_uid.is_empty()).then(|| active_uid.clone()))
        .or_else(|| uids_ordered.first().cloned())
        .unwrap_or_default();

    // Determine whether this UID uses modern `.data.new` or classic `.data`
    let has_modern_files = ws.entries.keys().any(|p| {
        if parent_dir(p) != ws.documents_prefix {
            return false;
        }
        if let Some((_, fuid, is_mod)) = match_uid_shard_file(basename(p)) {
            is_mod && (selected_uid.is_empty() || fuid.eq_ignore_ascii_case(&selected_uid))
        } else {
            false
        }
    });
    let plist_modern = plist_summary
        .as_ref()
        .map(|ps| {
            if !selected_uid.is_empty() {
                if ps.modern_rij_enabled_uids.iter().any(|u| u.eq_ignore_ascii_case(&selected_uid)) {
                    return true;
                }
                if ps.modern_rij_disabled_uids.iter().any(|u| u.eq_ignore_ascii_case(&selected_uid)) {
                    return false;
                }
            }
            ps.is_modern_rij_enabled
        })
        .unwrap_or(false);
    let prefer_modern_format = has_modern_files || plist_modern;

    let targets = resolve_targets_for_uid(ws, &selected_uid, prefer_modern_format);

    // Inspect game.data, item_data, weapon_evolution, misc_data
    let game_json = targets
        .game_file
        .as_ref()
        .and_then(|p| ws.entries.get(p).and_then(|b| decrypt_json_entry(profile, p, b).ok()))
        .map(|(_, v)| v);
    let item_json = targets
        .item_file
        .as_ref()
        .and_then(|p| ws.entries.get(p).and_then(|b| decrypt_json_entry(profile, p, b).ok()))
        .map(|(_, v)| v);
    let we_json = targets
        .weapon_evolution_file
        .as_ref()
        .and_then(|p| ws.entries.get(p).and_then(|b| decrypt_json_entry(profile, p, b).ok()))
        .map(|(_, v)| v);
    let misc_json = targets
        .misc_file
        .as_ref()
        .and_then(|p| ws.entries.get(p).and_then(|b| decrypt_json_entry(profile, p, b).ok()))
        .map(|(_, v)| v);

    let available_heroes: Vec<String> = game_json
        .as_ref()
        .and_then(|g| g.get("heroUnlock"))
        .and_then(|v| v.as_object())
        .map(|m| m.keys().cloned().collect())
        .unwrap_or_default();

    let available_pets_count = game_json
        .as_ref()
        .and_then(|g| g.get("petUnlock"))
        .and_then(|v| v.as_object())
        .map(|m| m.len())
        .unwrap_or(59);

    let local_fish_chips = item_json
        .as_ref()
        .and_then(|it| it.get("materials"))
        .and_then(|v| v.as_object())
        .map(|m| m.get(FISH_CHIPS_ITEM).and_then(|v| v.as_i64()).unwrap_or(0));

    let protected_items_found =
        detect_protected_items(game_json.as_ref(), we_json.as_ref(), misc_json.as_ref());

    let has_plist = ws.plist_path.is_some();
    let mut warnings_vi = Vec::new();
    let mut warnings_en = Vec::new();
    let mut blocking_reason_vi = None;
    let mut blocking_reason_en = None;

    if is_experimental_edition {
        warnings_vi.push(
            "Phát hiện bản iOS App Store VN (com.ChillyRoom.DungeonShooter.ios.vn — Thử nghiệm): chưa có mẫu kiểm chứng thực địa như bản Quốc tế, hãy giữ kỹ bản sao lưu gốc trước khi chép đè.".into(),
        );
        warnings_en.push(
            "Detected iOS Vietnam App Store edition (com.ChillyRoom.DungeonShooter.ios.vn — Experimental): not yet field-tested like Global iOS; keep your original backup safe before overwriting.".into(),
        );
    }

    if !has_plist {
        warnings_vi.push(
            "Thiếu tệp Library/Preferences/*.plist: không thể xác minh phiên bản game 8.9.0 và không thể đồng bộ Tướng/Skin/Đá quý sang PlayerPrefs iOS. Hãy nén kèm tệp .plist để dùng Sửa nhanh đầy đủ.".into(),
        );
        warnings_en.push(
            "Missing Library/Preferences/*.plist: cannot verify game version 8.9.0 or sync Heroes/Skins/Gems to iOS PlayerPrefs. Include the .plist file to unlock full Quick Mod.".into(),
        );
    }

    let can_quick_patch = match version_status {
        VersionStatus::Supported => true,
        VersionStatus::Unsupported => {
            let v = game_version.clone().unwrap_or_else(|| "?".into());
            blocking_reason_vi = Some(format!(
                "Chỉ hỗ trợ Soul Knight {SUPPORTED_GAME_VERSION}. Gói này thuộc phiên bản {v} — chuyển sang chế độ chỉ xem & sao lưu để tránh hỏng save."
            ));
            blocking_reason_en = Some(format!(
                "Only Soul Knight {SUPPORTED_GAME_VERSION} is supported. This save is from version {v} — read-only mode enabled to prevent save corruption."
            ));
            false
        }
        VersionStatus::Unknown => {
            blocking_reason_vi = Some(
                "Không đọc được LastConfigVersion = 8.9.0 (do thiếu tệp .plist hoặc tệp không chứa thông tin phiên bản). Hãy nạp đủ cả thư mục Documents và Library/Preferences/*.plist để dùng Sửa nhanh.".into(),
            );
            blocking_reason_en = Some(
                "Could not verify LastConfigVersion = 8.9.0 (missing .plist or version tag). Please include both Documents and Library/Preferences/*.plist to enable Quick Mod.".into(),
            );
            false
        }
    };

    let can_patch_game_data = can_quick_patch && has_plist && targets.game_file.is_some();

    let mut entries_info = Vec::new();
    for (path, bytes) in &ws.entries {
        let name = basename(path);
        let is_plist = Some(path) == ws.plist_path.as_ref();
        let rule = match_file_rule(profile, name);
        let (codec, label, is_editable_json) = if is_plist {
            ("plist".into(), "Apple Property List (Unity PlayerPrefs iOS)".into(), false)
        } else if let Some(r) = rule {
            (
                r.codec.clone(),
                r.label.clone().unwrap_or_else(|| name.to_string()),
                r.format == crate::model::DataFormat::Json,
            )
        } else {
            continue;
        };
        entries_info.push(ArchiveEntryInfo {
            path: path.clone(),
            name: name.to_string(),
            size_bytes: bytes.len(),
            codec,
            label,
            is_plist,
            is_editable_json,
        });
    }

    Ok(IosInspectionResult {
        archive_kind: ws.kind,
        original_file_name: ws.original_file_name.clone(),
        edition,
        bundle_id,
        is_experimental_edition,
        game_version,
        version_status,
        can_quick_patch,
        can_patch_game_data,
        blocking_reason_vi,
        blocking_reason_en,
        warnings_vi,
        warnings_en,
        has_plist,
        plist_summary,
        available_uids: uids_ordered,
        active_uid,
        selected_uid,
        prefer_modern_format,
        targets,
        available_heroes,
        available_pets_count,
        local_fish_chips,
        protected_items_found,
        entries: entries_info,
    })
}

pub fn evaluate_cloud_safety(plan: &IosQuickModPlan, inspection: &IosInspectionResult) -> CloudSafetyReport {
    let mut high_vi = Vec::new();
    let mut high_en = Vec::new();
    let mut med_vi = Vec::new();
    let mut med_en = Vec::new();
    let mut prot_vi = Vec::new();
    let mut prot_en = Vec::new();

    if plan.edit_fish_chips {
        high_vi.push("Cá khô là tiền nạp. Editor chỉ ghi tệp cục bộ; số dư máy chủ có thể khác. Nên giữ nguyên Cá khô khi tải Cloud.".into());
        high_en.push("Fish Chips are a paid currency. The editor only changes local files; server balance may differ. Leave Fish Chips unchanged for Cloud Save.".into());
    }
    if !plan.skip_protected_ownership_items {
        high_vi.push("Đang TẮT bảo vệ 6 vật phẩm kiểm tra quyền sở hữu 8.9.0 (AiGirl #10, MuscleReindeer, hiệu ứng #9–10, skin vũ khí weapon_012_s_1 & weapon_300_s_1).".into());
        high_en.push("8.9.0 ownership protection is OFF (AiGirl #10, MuscleReindeer, kill effects #9–10, weapon skins weapon_012_s_1 & weapon_300_s_1).".into());
    } else {
        prot_vi.push("Đang bảo vệ đủ 6 vật phẩm kiểm tra sở hữu 8.9.0 & giữ nguyên khóa đăng nhập trong .plist.".into());
        prot_en.push("Protecting all 6 server-verified 8.9.0 items & keeping login/SDK keys in .plist untouched.".into());
    }
    if !plan.edit_fish_chips {
        prot_vi.push("Giữ nguyên số dư Cá khô (không ghi đè material_fish).".into());
        prot_en.push("Leaving Fish Chips untouched (material_fish preserved).".into());
    }
    if inspection.is_experimental_edition {
        med_vi.push("Bản iOS App Store VN (com.ChillyRoom.DungeonShooter.ios.vn) đang ở mức thử nghiệm — hãy giữ bản gốc trước khi nạp lại.".into());
        med_en.push("iOS Vietnam App Store edition (com.ChillyRoom.DungeonShooter.ios.vn) is experimental — keep your original files before replacing.".into());
    }
    if plan.edit_gems && plan.gems_value.unwrap_or(0) > 2_000_000 {
        med_vi.push("Đá quý > 2.000.000 khá cao — khuyến nghị giữ ≤ 500.000–2.000.000 cho mỗi lần tải Cloud.".into());
        med_en.push("Gems > 2,000,000 is quite high — recommended ≤ 500,000–2,000,000 per Cloud upload.".into());
    }
    if plan.edit_season_coins && plan.season_coins_value.unwrap_or(0) > 500_000 {
        med_vi.push("Xu Mùa giải > 500.000 khá cao — khuyến nghị giữ ≤ 100.000–500.000.".into());
        med_en.push("Season Coins > 500,000 is quite high — recommended ≤ 100,000–500,000.".into());
    }
    if plan.edit_escape_money && plan.escape_money_value.unwrap_or(0) > 1_000_000 {
        med_vi.push("Tiền Sắt Đảo Điên > 1.000.000 khá cao — khuyến nghị giữ ≤ 1.000.000.".into());
        med_en.push("Escape Iron Money > 1,000,000 is quite high — recommended ≤ 1,000,000.".into());
    }
    if plan.full_materials && plan.material_qty > 999 {
        med_vi.push(format!("Số lượng nguyên liệu (x{}) cao hơn mức thông thường — khuyến nghị x200 hoặc x500.", plan.material_qty));
        med_en.push(format!("Material quantity (x{}) is higher than usual — recommended x200 or x500.", plan.material_qty));
    }

    CloudSafetyReport {
        high_risk_vi: high_vi,
        high_risk_en: high_en,
        medium_vi: med_vi,
        medium_en: med_en,
        protections_vi: prot_vi,
        protections_en: prot_en,
    }
}

// ---------- JSON Merge Helpers ----------

fn is_bulk_material(key: &str) -> bool {
    !key.eq_ignore_ascii_case(FISH_CHIPS_ITEM)
        && !key.eq_ignore_ascii_case("material_ticket")
        && !key.eq_ignore_ascii_case("material_ticket_bossrush")
}

fn merge_json_array_unique(
    existing: Option<&Value>,
    to_add: &[Value],
    dedupe_key: Option<&str>,
    overwrite: bool,
) -> Value {
    let mut res = existing
        .and_then(|v| v.as_array())
        .cloned()
        .unwrap_or_default();
    if let Some(dk) = dedupe_key {
        for item in to_add {
            let key_val = item.as_object().and_then(|o| o.get(dk));
            if let Some(kv) = key_val {
                if let Some(pos) = res
                    .iter()
                    .position(|e| e.as_object().and_then(|o| o.get(dk)) == Some(kv))
                {
                    if overwrite {
                        res[pos] = item.clone();
                    }
                    continue;
                }
            }
            res.push(item.clone());
        }
    } else {
        for item in to_add {
            if !res.contains(item) {
                res.push(item.clone());
            }
        }
    }
    Value::Array(res)
}

fn ensure_object_mut<'a>(parent: &'a mut Map<String, Value>, key: &str) -> &'a mut Map<String, Value> {
    if !parent.get(key).map(|v| v.is_object()).unwrap_or(false) {
        parent.insert(key.to_string(), Value::Object(Map::new()));
    }
    parent.get_mut(key).and_then(|v| v.as_object_mut()).unwrap()
}

fn normalize_and_merge_mythic_weapons(existing: Option<&Value>, preset: &[Value]) -> Value {
    let max_valid_id = preset
        .iter()
        .filter_map(|v| v.get("id").and_then(|x| x.as_i64()))
        .max()
        .unwrap_or(27)
        .max(27);
    let mut by_id: BTreeMap<i64, Map<String, Value>> = BTreeMap::new();
    if let Some(arr) = existing.and_then(|v| v.as_array()) {
        for el in arr {
            let Some(obj) = el.as_object() else { continue };
            let Some(id) = obj.get("id").and_then(|v| v.as_i64()) else { continue };
            if !(0..=max_valid_id).contains(&id) {
                continue;
            }
            let lvl = obj.get("level").and_then(|v| v.as_i64()).unwrap_or(1).clamp(1, 3);
            let prev_lvl = by_id
                .get(&id)
                .and_then(|m| m.get("level"))
                .and_then(|v| v.as_i64())
                .unwrap_or(0);
            if lvl >= prev_lvl {
                let mut cp = obj.clone();
                cp.insert("id".into(), Value::Number(id.into()));
                cp.insert("level".into(), Value::Number(lvl.into()));
                by_id.insert(id, cp);
            }
        }
    }
    for el in preset {
        let Some(obj) = el.as_object() else { continue };
        let Some(id) = obj.get("id").and_then(|v| v.as_i64()) else { continue };
        if id < 0 {
            continue;
        }
        let tlvl = obj.get("level").and_then(|v| v.as_i64()).unwrap_or(3).clamp(1, 3);
        let cur_lvl = by_id
            .get(&id)
            .and_then(|m| m.get("level"))
            .and_then(|v| v.as_i64())
            .unwrap_or(0);
        let merged_lvl = cur_lvl.max(tlvl);
        let mut cp = by_id.get(&id).cloned().unwrap_or_else(|| obj.clone());
        cp.insert("id".into(), Value::Number(id.into()));
        cp.insert("level".into(), Value::Number(merged_lvl.into()));
        by_id.insert(id, cp);
    }
    Value::Array(by_id.into_values().map(Value::Object).collect())
}

pub fn pack_workspace_zip(entries: &BTreeMap<String, Vec<u8>>) -> Result<Vec<u8>> {
    let mut cursor = Cursor::new(Vec::new());
    {
        let mut writer = ZipWriter::new(&mut cursor);
        let opts = SimpleFileOptions::default().compression_method(CompressionMethod::Deflated);
        for (path, data) in entries {
            let posix_path = path.replace('\\', "/");
            writer
                .start_file(posix_path, opts)
                .map_err(|e| DmeditError::Backup(format!("Lỗi nén ZIP '{path}': {e}")))?;
            writer.write_all(data)?;
        }
        writer
            .finish()
            .map_err(|e| DmeditError::Backup(format!("Lỗi hoàn tất ZIP: {e}")))?;
    }
    let bytes = cursor.into_inner();
    // Verify the zip archive can be opened cleanly and has no backslash paths
    let mut check = ZipArchive::new(Cursor::new(&bytes))
        .map_err(|e| DmeditError::Verification(format!("Lỗi xác minh gói ZIP đầu ra: {e}")))?;
    for i in 0..check.len() {
        let f = check
            .by_index(i)
            .map_err(|e| DmeditError::Verification(format!("Lỗi mục ZIP #{i}: {e}")))?;
        if f.name().contains('\\') {
            return Err(DmeditError::Verification(format!(
                "Đường dẫn ZIP không chuẩn POSIX: {}",
                f.name()
            )));
        }
    }
    Ok(bytes)
}

fn build_output_filename(ws: &LoadedIosWorkspace, uid: &str, suffix: &str) -> String {
    let uid_part = if uid.is_empty() { "iOS" } else { uid };
    match ws.kind {
        ArchiveKind::ImazingApp => format!("SoulKnight_iOS_{uid_part}_{suffix}.imazingapp"),
        ArchiveKind::StandardZip | ArchiveKind::LooseFiles => {
            format!("SoulKnight_iOS_{uid_part}_{suffix}.zip")
        }
    }
}

// ---------- Core Execution Pipeline (Shared by Preview & Apply) ----------

struct ExecutedPatch {
    preview: IosPatchPreview,
    patched_entries: BTreeMap<String, Vec<u8>>,
}

fn execute_ios_patch(
    ws: &LoadedIosWorkspace,
    profile: &GameProfile,
    presets: &Map<String, Value>,
    plan: &IosQuickModPlan,
) -> Result<ExecutedPatch> {
    let forced_uid = if plan.selected_uid.trim().is_empty() {
        None
    } else {
        Some(plan.selected_uid.as_str())
    };
    let inspection = inspect_ios_workspace(ws, profile, forced_uid)?;
    if !inspection.can_quick_patch {
        return Err(DmeditError::InvalidConfig(
            inspection
                .blocking_reason_vi
                .unwrap_or_else(|| "Phiên bản game không được hỗ trợ cho Sửa nhanh.".into()),
        ));
    }
    if plan.touches_game_data() && !inspection.has_plist {
        return Err(DmeditError::InvalidConfig(
            "Thiếu tệp Library/Preferences/*.plist: bắt buộc phải có tệp .plist khi Sửa nhanh game.data.".into(),
        ));
    }

    let uid = inspection.selected_uid.clone();
    let targets = &inspection.targets;
    let hero_filter: HashSet<String> = plan.selected_heroes.iter().cloned().collect();
    let has_hero_filter = !hero_filter.is_empty();

    let mut out_entries = ws.entries.clone();
    let mut changes: Vec<PlannedFileChange> = Vec::new();
    let mut skipped_vi: Vec<String> = Vec::new();
    let mut skipped_en: Vec<String> = Vec::new();
    let mut created_plist_flags: BTreeMap<String, i64> = BTreeMap::new();
    let mut plist_updated_keys_count = 0usize;

    // Track 41 hero names for legacy escape_season_data if needed
    let mut hero_names_from_game: Vec<String> = Vec::new();

    // 1. game.data + .plist
    if plan.touches_game_data() {
        if let Some(ref game_path) = targets.game_file {
            let orig_raw = out_entries
                .get(game_path)
                .ok_or_else(|| DmeditError::NotFound(game_path.clone()))?
                .clone();
            let (_, game_before) = decrypt_json_entry(profile, game_path, &orig_raw)?;
            let mut game_after = game_before.clone();
            let g_obj = game_after
                .as_object_mut()
                .ok_or_else(|| DmeditError::Ast("game.data không phải JSON object".into()))?;

            if let Some(hu) = g_obj.get("heroUnlock").and_then(|v| v.as_object()) {
                hero_names_from_game = hu.keys().cloned().collect();
            }

            if plan.unlock_heroes {
                if let Some(hu) = g_obj.get_mut("heroUnlock").and_then(|v| v.as_object_mut()) {
                    for (k, v) in hu.iter_mut() {
                        if !has_hero_filter || hero_filter.contains(k) {
                            *v = Value::Bool(true);
                        }
                    }
                }
            }
            if plan.max_hero_levels {
                let target_lvl = plan.hero_level_target.clamp(1, 7);
                if let Some(hl) = g_obj.get_mut("heroLevel").and_then(|v| v.as_object_mut()) {
                    for (k, v) in hl.iter_mut() {
                        if !has_hero_filter || hero_filter.contains(k) {
                            let cur = v.as_i64().unwrap_or(0);
                            *v = Value::Number(cur.max(target_lvl).min(7).into());
                        }
                    }
                }
            }
            if plan.unlock_skins {
                if let Some(sl) = g_obj.get_mut("skinLock").and_then(|v| v.as_object_mut()) {
                    for (hero_key, arr_val) in sl.iter_mut() {
                        if has_hero_filter && !hero_filter.contains(hero_key) {
                            continue;
                        }
                        if let Some(arr) = arr_val.as_array_mut() {
                            for entry in arr.iter_mut() {
                                let Some(obj) = entry.as_object_mut() else { continue };
                                let skin_key = obj.get("Key").and_then(|v| v.as_i64());
                                let cur_val = obj.get("Value").and_then(|v| v.as_i64());
                                if plan.skip_protected_ownership_items {
                                    if let Some(sk) = skin_key {
                                        if is_protected_hero_skin(hero_key, sk) {
                                            continue;
                                        }
                                    }
                                }
                                let should_unlock = if plan.gem_skins_only {
                                    cur_val.map(|v| v > 1).unwrap_or(false)
                                } else if plan.skip_restricted_skins {
                                    cur_val.map(|v| v != 0 && v > -6).unwrap_or(false)
                                } else {
                                    obj.contains_key("Value")
                                };
                                if should_unlock {
                                    obj.insert("Value".into(), Value::Number(1.into()));
                                }
                            }
                        }
                    }
                }
            }
            if plan.unlock_skills {
                if let Some(hs) = g_obj.get_mut("heroSkillUnlock").and_then(|v| v.as_object_mut()) {
                    for (hero_key, arr_val) in hs.iter_mut() {
                        if has_hero_filter && !hero_filter.contains(hero_key) {
                            continue;
                        }
                        if let Some(arr) = arr_val.as_array_mut() {
                            for entry in arr.iter_mut() {
                                if let Some(obj) = entry.as_object_mut() {
                                    if obj.contains_key("Value") {
                                        obj.insert("Value".into(), Value::Bool(true));
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if plan.unlock_pets {
                if let Some(pu) = g_obj.get_mut("petUnlock").and_then(|v| v.as_object_mut()) {
                    for (pet_key, v) in pu.iter_mut() {
                        if plan.skip_protected_ownership_items && is_protected_pet(pet_key) {
                            continue;
                        }
                        *v = Value::Bool(true);
                    }
                }
            }
            if plan.enable_reborn_card {
                g_obj.insert("rebornCard".into(), Value::Bool(true));
            }
            if plan.max_room_objects {
                if let Some(ro_preset) = presets.get("room_objects_max").and_then(|v| v.as_object()) {
                    let ro = ensure_object_mut(g_obj, "roomObjectLevel");
                    for (k, v) in ro_preset {
                        ro.insert(k.clone(), v.clone());
                    }
                }
            }
            if plan.edit_gems {
                let gems = plan
                    .gems_value
                    .ok_or_else(|| DmeditError::InvalidConfig("Chưa nhập giá trị Đá quý.".into()))?
                    .clamp(0, MAX_GEMS);
                let cur_cum = g_obj.get("cumulativeGems").and_then(|v| v.as_i64()).unwrap_or(0);
                g_obj.insert("gems".into(), Value::Number(gems.into()));
                g_obj.insert("lastGems".into(), Value::Number(gems.into()));
                g_obj.insert("varGems".into(), Value::Number(0.into()));
                g_obj.insert("cumulativeGems".into(), Value::Number(cur_cum.max(gems).into()));
            }
            if plan.unlock_all_game_modes {
                let tut = g_obj.get("hasTutorial").and_then(|v| v.as_i64()).unwrap_or(0);
                let fir = g_obj.get("firstInRoom").and_then(|v| v.as_i64()).unwrap_or(0);
                let tot = g_obj.get("totalIndex").and_then(|v| v.as_i64()).unwrap_or(0);
                g_obj.insert("hasTutorial".into(), Value::Number(tut.max(1).into()));
                g_obj.insert("firstInRoom".into(), Value::Number(fir.max(20).into()));
                g_obj.insert("totalIndex".into(), Value::Number(tot.max(15).into()));
            }

            let encoded = encrypt_and_verify_json(profile, "sk_xor", &game_after, Some(&orig_raw), "game.data")?;
            out_entries.insert(game_path.clone(), encoded.clone());
            changes.push(PlannedFileChange {
                path: game_path.clone(),
                codec: "sk_xor".into(),
                created_new: false,
                orig_size: orig_raw.len(),
                new_size: encoded.len(),
                summary_vi: "Tiến trình chính: Tướng, Skin, Kỹ năng, Thú cưng, Đá quý".into(),
                summary_en: "Core progress: Heroes, Skins, Skills, Pets, Gems".into(),
            });

            // Mandatory Format Sync to iOS .plist!
            if let Some(ref plist_path) = targets.plist_file {
                let orig_plist = out_entries
                    .get(plist_path)
                    .ok_or_else(|| DmeditError::NotFound(plist_path.clone()))?
                    .clone();
                let sync_opts = PlistSyncOptions {
                    sync_heroes: plan.unlock_heroes,
                    sync_hero_levels: plan.max_hero_levels,
                    sync_skins: plan.unlock_skins,
                    sync_skills: plan.unlock_skills,
                    sync_pets: plan.unlock_pets,
                    sync_reborn_card: plan.enable_reborn_card,
                    sync_room_objects: plan.max_room_objects,
                    sync_gems: plan.edit_gems,
                    sync_modes: plan.unlock_all_game_modes,
                    selected_heroes: hero_filter.clone(),
                    skins_changed_only: plan.gem_skins_only
                        || plan.skip_restricted_skins
                        || plan.skip_protected_ownership_items,
                    pets_changed_only: plan.skip_protected_ownership_items,
                    changed_only: false,
                };
                let synced = sync_game_data_to_plist(
                    &orig_plist,
                    Some(&game_before),
                    &game_after,
                    &uid,
                    &sync_opts,
                )?;
                plist_updated_keys_count = synced.updated_keys_count;
                out_entries.insert(plist_path.clone(), synced.bytes.clone());
                changes.push(PlannedFileChange {
                    path: plist_path.clone(),
                    codec: format!("plist ({:?})", synced.format),
                    created_new: false,
                    orig_size: orig_plist.len(),
                    new_size: synced.bytes.len(),
                    summary_vi: format!(
                        "Đồng bộ {} khóa Unity PlayerPrefs iOS (giữ nguyên khóa đăng nhập)",
                        synced.updated_keys_count
                    ),
                    summary_en: format!(
                        "Synced {} iOS Unity PlayerPrefs keys (login keys preserved)",
                        synced.updated_keys_count
                    ),
                });
            }
        } else {
            skipped_vi.push("Bỏ qua game.data (không tìm thấy trong gói).".into());
            skipped_en.push("Skipped game.data (not found in archive).".into());
        }
    }

    // 2. item_data
    if plan.touches_item_data() {
        if let Some(ref item_path) = targets.item_file {
            let is_modern = is_modern_path(item_path);
            let codec = if is_modern { "sk_aes_v2" } else { "sk_des_default" };
            let orig_raw = out_entries.get(item_path).unwrap().clone();
            let (_, mut item_val) = decrypt_json_entry(profile, item_path, &orig_raw)?;
            let it_obj = item_val
                .as_object_mut()
                .ok_or_else(|| DmeditError::Ast("item_data không phải JSON object".into()))?;

            if plan.edit_fish_chips {
                let fish = plan
                    .fish_chips_value
                    .ok_or_else(|| DmeditError::InvalidConfig("Chưa nhập số Cá khô.".into()))?
                    .clamp(0, MAX_FISH_CHIPS);
                let mats = ensure_object_mut(it_obj, "materials");
                mats.insert(FISH_CHIPS_ITEM.into(), Value::Number(fish.into()));
            }
            if plan.full_materials {
                if let Some(mat_preset) = presets.get("materials_all").and_then(|v| v.as_object()) {
                    let qty = plan.material_qty.clamp(1, 999_999);
                    let mats = ensure_object_mut(it_obj, "materials");
                    for k in mat_preset.keys() {
                        if !is_bulk_material(k) {
                            continue;
                        }
                        let cur = mats.get(k).and_then(|v| v.as_i64()).unwrap_or(0);
                        let target = if k.starts_with("material_tape_") || k.starts_with("material_zongzi_leaf_") {
                            1
                        } else if k.starts_with("material_c")
                            || k.starts_with("material_skill_")
                            || k.starts_with("material_skin_fragment_")
                            || k.starts_with("material_mech_fragment_")
                        {
                            20
                        } else if k == "material_jewelry_fragment" {
                            qty.min(99)
                        } else {
                            qty
                        };
                        mats.insert(k.clone(), Value::Number(cur.max(target).into()));
                    }
                }
            }
            if plan.full_seeds {
                if let Some(seed_preset) = presets.get("seeds_all").and_then(|v| v.as_object()) {
                    let qty = plan.seed_qty.clamp(1, 99_999);
                    let seeds = ensure_object_mut(it_obj, "seeds");
                    for k in seed_preset.keys() {
                        let cur = seeds.get(k).and_then(|v| v.as_i64()).unwrap_or(0);
                        seeds.insert(k.clone(), Value::Number(cur.max(qty).into()));
                    }
                }
            }
            if plan.full_blueprints {
                let bp_key = if is_modern { "blueprints_modern" } else { "blueprints_legacy" };
                if let Some(bp_preset) = presets.get(bp_key).and_then(|v| v.as_object()) {
                    let bps = ensure_object_mut(it_obj, "blueprints");
                    for (k, v) in bp_preset {
                        bps.insert(k.clone(), v.clone());
                    }
                }
            }
            if plan.full_tickets {
                let qty = plan.ticket_qty.clamp(1, 99_999);
                if let Some(mat_preset) = presets.get("materials_all").and_then(|v| v.as_object()) {
                    let mats = ensure_object_mut(it_obj, "materials");
                    for tk in ["material_ticket", "material_ticket_bossrush"] {
                        if mat_preset.contains_key(tk) {
                            let cur = mats.get(tk).and_then(|v| v.as_i64()).unwrap_or(0);
                            mats.insert(tk.into(), Value::Number(cur.max(qty).into()));
                        }
                    }
                    if mat_preset.contains_key("material_ticket_bossrush") {
                        it_obj.insert("got_bossrush_ticket".into(), Value::Bool(true));
                    }
                }
                if let Some(tok_preset) = presets.get("token_tickets_all").and_then(|v| v.as_object()) {
                    let toks = ensure_object_mut(it_obj, "tokenTickets");
                    for k in tok_preset.keys() {
                        let cur = toks.get(k).and_then(|v| v.as_i64()).unwrap_or(0);
                        toks.insert(k.clone(), Value::Number(cur.max(qty).into()));
                    }
                }
                // specialTickets is ALWAYS a JSON object {id: count} (NEVER an array!)
                if let Some(spec_preset) = presets.get("special_tickets_all").and_then(|v| v.as_object()) {
                    let specs = ensure_object_mut(it_obj, "specialTickets");
                    for (k, v) in spec_preset {
                        specs.entry(k.clone()).or_insert_with(|| v.clone());
                    }
                }
            }
            if plan.unlock_garden_and_moto {
                if let Some(arr) = presets.get("item_unlock_all").and_then(|v| v.as_array()) {
                    let merged = merge_json_array_unique(it_obj.get("itemUnlock"), arr, None, false);
                    it_obj.insert("itemUnlock".into(), merged);
                }
                if let Some(arr) = presets.get("hand_styles_all").and_then(|v| v.as_array()) {
                    let merged = merge_json_array_unique(it_obj.get("handStyleIndexList"), arr, None, false);
                    it_obj.insert("handStyleIndexList".into(), merged);
                }
            }
            if plan.full_mythic_weapons {
                if let Some(arr) = presets.get("mythic_weapons_all").and_then(|v| v.as_array()) {
                    let merged = normalize_and_merge_mythic_weapons(it_obj.get("mythicWeapons"), arr);
                    it_obj.insert("mythicWeapons".into(), merged);
                }
            }
            if plan.full_jewelry {
                let j_key = if is_modern { "jewelry_modern" } else { "jewelry_legacy" };
                if let Some(j_preset) = presets.get(j_key).and_then(|v| v.as_object()) {
                    let jd = ensure_object_mut(it_obj, "jewelryData");
                    for (k, v) in j_preset {
                        jd.insert(k.clone(), v.clone());
                    }
                }
            }

            let encoded = encrypt_and_verify_json(profile, codec, &item_val, Some(&orig_raw), basename(item_path))?;
            out_entries.insert(item_path.clone(), encoded.clone());
            changes.push(PlannedFileChange {
                path: item_path.clone(),
                codec: codec.into(),
                created_new: false,
                orig_size: orig_raw.len(),
                new_size: encoded.len(),
                summary_vi: "Kho đồ: Nguyên liệu, Hạt giống, Bản vẽ, Vé, Thần thoại, Trang sức".into(),
                summary_en: "Inventory: Materials, Seeds, Blueprints, Tickets, Mythics, Jewelry".into(),
            });
        } else {
            skipped_vi.push("Bỏ qua item_data (không tìm thấy cho UID đang chọn).".into());
            skipped_en.push("Skipped item_data (not found for selected UID).".into());
        }
    }

    // 3. weapon_evolution_data
    if plan.full_weapon_evolutions {
        if let Some(ref we_path) = targets.weapon_evolution_file {
            let is_modern = is_modern_path(we_path);
            let codec = if is_modern { "sk_aes_v2" } else { "sk_des_default" };
            let orig_raw = out_entries.get(we_path).unwrap().clone();
            let (_, mut we_val) = decrypt_json_entry(profile, we_path, &orig_raw)?;
            let we_obj = we_val
                .as_object_mut()
                .ok_or_else(|| DmeditError::Ast("weapon_evolution_data không phải JSON object".into()))?;
            if let Some(we_preset) = presets.get("weapon_evolutions_all").and_then(|v| v.as_object()) {
                let filtered = filter_weapon_evolutions(we_preset, plan.skip_protected_ownership_items);
                let weapons = ensure_object_mut(we_obj, "weapons");
                for (k, v) in filtered {
                    weapons.insert(k, v);
                }
            }
            let encoded = encrypt_and_verify_json(profile, codec, &we_val, Some(&orig_raw), basename(we_path))?;
            out_entries.insert(we_path.clone(), encoded.clone());
            changes.push(PlannedFileChange {
                path: we_path.clone(),
                codec: codec.into(),
                created_new: false,
                orig_size: orig_raw.len(),
                new_size: encoded.len(),
                summary_vi: "Tiến hóa & Skin vũ khí (8.9.0)".into(),
                summary_en: "Weapon evolutions & skins (8.9.0)".into(),
            });
        } else {
            skipped_vi.push("Bỏ qua weapon_evolution_data (không tìm thấy).".into());
            skipped_en.push("Skipped weapon_evolution_data (not found).".into());
        }
    }

    // 4. statistic (1,083 Forge Weapons + Mode Progress)
    if plan.touches_statistic_data() {
        if let Some(ref stat_path) = targets.statistic_file {
            let is_modern = is_modern_path(stat_path);
            let codec = if is_modern { "sk_aes_v2" } else { "sk_des_statistic" };
            let orig_raw = out_entries.get(stat_path).unwrap().clone();
            let (_, mut stat_val) = decrypt_json_entry(profile, stat_path, &orig_raw)?;
            let st_obj = stat_val
                .as_object_mut()
                .ok_or_else(|| DmeditError::Ast("statistic không phải JSON object".into()))?;

            if plan.unlock_all_forge_weapons {
                if let Some(forge_preset) = presets.get("forge_weapons_all").and_then(|v| v.as_object()) {
                    // 4a. object2ObtainTime
                    let obtain = ensure_object_mut(st_obj, "object2ObtainTime");
                    for (wid, req) in forge_preset {
                        let prev = obtain.get(wid).and_then(|v| v.as_i64()).unwrap_or(0);
                        let req_n = req.as_i64().unwrap_or(8);
                        obtain.insert(wid.clone(), Value::Number(prev.max(req_n).max(8).into()));
                    }
                    // 4b. StatisticsData.WeaponGameStatisticData (complete 6 fields + $type)
                    let stats_data = ensure_object_mut(st_obj, "StatisticsData");
                    let old_wgsd = stats_data
                        .get("WeaponGameStatisticData")
                        .and_then(|v| v.as_object())
                        .cloned()
                        .unwrap_or_default();
                    let mut used_times = old_wgsd
                        .get("_weaponUsedTimes")
                        .and_then(|v| v.as_object())
                        .cloned()
                        .unwrap_or_default();
                    for (wid, req) in forge_preset {
                        let prev = used_times.get(wid).and_then(|v| v.as_i64()).unwrap_or(0);
                        let req_n = req.as_i64().unwrap_or(8);
                        used_times.insert(wid.clone(), Value::Number(prev.max(req_n).max(8).into()));
                    }
                    let mut new_wgsd = Map::new();
                    new_wgsd.insert("_weaponUsedTimes".into(), Value::Object(used_times));
                    for extra in [
                        "_weaponBuiltTimes",
                        "_weaponEatTimes",
                        "_weaponFusionTimes",
                        "_weaponItemTimes",
                    ] {
                        let existing_extra = old_wgsd
                            .get(extra)
                            .and_then(|v| v.as_object())
                            .cloned()
                            .unwrap_or_default();
                        new_wgsd.insert(extra.into(), Value::Object(existing_extra));
                    }
                    for (k, v) in old_wgsd {
                        if !new_wgsd.contains_key(&k) && k != "$type" {
                            new_wgsd.insert(k, v);
                        }
                    }
                    new_wgsd.insert(
                        "$type".into(),
                        Value::String("GameStatisticSystem.WeaponGameStatisticData".into()),
                    );
                    stats_data.insert("WeaponGameStatisticData".into(), Value::Object(new_wgsd));
                }
            }

            if plan.unlock_all_game_modes {
                let stats_data = ensure_object_mut(st_obj, "StatisticsData");
                let lvl_exists = stats_data
                    .get("LevelGameStatisticData")
                    .map(|v| v.is_object())
                    .unwrap_or(false);
                let lvl = ensure_object_mut(stats_data, "LevelGameStatisticData");
                if !lvl_exists {
                    lvl.insert(
                        "$type".into(),
                        Value::String("GameStatisticSystem.LevelGameStatisticData".into()),
                    );
                }
                let raise_map = |parent: &mut Map<String, Value>, field: &str, preset_key: &str| {
                    if let Some(req) = presets.get(preset_key).and_then(|v| v.as_object()) {
                        let m = ensure_object_mut(parent, field);
                        for (k, target) in req {
                            let cur_n = m.get(k).and_then(|v| {
                                v.as_i64().or_else(|| v.as_str().and_then(|s| s.parse::<i64>().ok()))
                            });
                            let tgt_n = target
                                .as_i64()
                                .or_else(|| target.as_str().and_then(|s| s.parse::<i64>().ok()))
                                .unwrap_or(0);
                            if cur_n.map(|c| c < tgt_n).unwrap_or(true) {
                                m.insert(k.clone(), target.clone());
                            }
                        }
                    }
                };
                raise_map(lvl, "_enterDungeonTimes", "mode_unlock_enter_times");
                raise_map(lvl, "_finishDungeonTimes", "mode_unlock_finish_times");
                raise_map(lvl, "_highestLevelArrived", "mode_unlock_highest_level");
                if lvl.get("_enterBadAssTimes").and_then(|v| v.as_i64()).unwrap_or(0) < 1 {
                    lvl.insert("_enterBadAssTimes".into(), Value::Number(1.into()));
                }
                raise_map(st_obj, "event2Count", "mode_unlock_event_counts");
                raise_map(st_obj, "passInfo", "mode_unlock_pass_info");
                if let Some(arr) = presets.get("mode_unlock_recorded_events").and_then(|v| v.as_array()) {
                    let merged = merge_json_array_unique(st_obj.get("recordedEvents"), arr, None, false);
                    st_obj.insert("recordedEvents".into(), merged);
                }
            }

            let encoded = encrypt_and_verify_json(profile, codec, &stat_val, Some(&orig_raw), basename(stat_path))?;
            out_entries.insert(stat_path.clone(), encoded.clone());
            changes.push(PlannedFileChange {
                path: stat_path.clone(),
                codec: codec.into(),
                created_new: false,
                orig_size: orig_raw.len(),
                new_size: encoded.len(),
                summary_vi: "Thống kê: 1.083 vũ khí Bàn Rèn & mở khóa toàn bộ chế độ chơi".into(),
                summary_en: "Statistics: 1,083 Forge weapons & all game modes unlocked".into(),
            });
        } else {
            skipped_vi.push("Bỏ qua statistic (không tìm thấy).".into());
            skipped_en.push("Skipped statistic (not found).".into());
        }
    }

    // 5. season_data
    if plan.touches_season_data() {
        if let Some(ref season_path) = targets.season_file {
            let is_modern = is_modern_path(season_path);
            let codec = if is_modern { "sk_aes_v2" } else { "sk_des_default" };
            let orig_raw = out_entries.get(season_path).unwrap().clone();
            let (_, mut season_val) = decrypt_json_entry(profile, season_path, &orig_raw)?;
            let s_obj = season_val
                .as_object_mut()
                .ok_or_else(|| DmeditError::Ast("season_data không phải JSON object".into()))?;

            if plan.edit_season_coins {
                let c = plan
                    .season_coins_value
                    .ok_or_else(|| DmeditError::InvalidConfig("Chưa nhập Xu Mùa giải.".into()))?
                    .clamp(0, MAX_SEASON_COINS);
                let cur_cum = s_obj.get("cumulativeCoinCount").and_then(|v| v.as_i64()).unwrap_or(0);
                s_obj.insert("coin".into(), Value::Number(c.into()));
                s_obj.insert("cumulativeCoinCount".into(), Value::Number(cur_cum.max(c).into()));
            }
            if plan.full_season_chips_and_skills {
                let chip_key = if is_modern { "season_chips_modern" } else { "season_chips_legacy" };
                if let Some(arr) = presets.get(chip_key).and_then(|v| v.as_array()) {
                    let merged = merge_json_array_unique(s_obj.get("chips"), arr, Some("chipName"), true);
                    s_obj.insert("chips".into(), merged);
                }
                for sf in [
                    "hasUnlockTroop2SkillHaste",
                    "hasUnlockTroop2SkillFrostBurst",
                    "hasUnlockTroop2SkillShield",
                    "hasUnlockTroop2SkillPowerUp",
                    "hasUnlockTroop2SkillBonus",
                ] {
                    s_obj.insert(sf.into(), Value::Bool(true));
                }
            }
            if plan.unlock_all_game_modes {
                let cur_mecha = s_obj.get("mechaUnlockProgress").and_then(|v| v.as_i64()).unwrap_or(0);
                let cur_diff = s_obj.get("troop2UnlockedDifficulty").and_then(|v| v.as_i64()).unwrap_or(0);
                s_obj.insert("mechaUnlockProgress".into(), Value::Number(cur_mecha.max(1).into()));
                s_obj.insert("troop2UnlockedDifficulty".into(), Value::Number(cur_diff.max(3).into()));
            }

            let encoded = encrypt_and_verify_json(profile, codec, &season_val, Some(&orig_raw), basename(season_path))?;
            out_entries.insert(season_path.clone(), encoded.clone());
            changes.push(PlannedFileChange {
                path: season_path.clone(),
                codec: codec.into(),
                created_new: false,
                orig_size: orig_raw.len(),
                new_size: encoded.len(),
                summary_vi: "Xu Mùa giải, 20 Chip & 5 kỹ năng mùa giải".into(),
                summary_en: "Season Coins, 20 Chips & 5 season skills".into(),
            });
        } else {
            skipped_vi.push("Bỏ qua season_data (không tìm thấy).".into());
            skipped_en.push("Skipped season_data (not found).".into());
        }
    }

    // 6. escape_season_data (auto-create if missing & enabled)
    if plan.touches_escape_season_data() {
        let should_create = targets.escape_season_file.is_none()
            && plan.auto_create_missing_mode_files
            && !uid.is_empty();
        let esc_path_opt = targets.escape_season_file.clone().or_else(|| {
            if should_create {
                let ext = if inspection.prefer_modern_format { ".data.new" } else { ".data" };
                Some(join_doc_path(&ws.documents_prefix, &format!("escape_season_data_{uid}_{ext}")))
            } else {
                None
            }
        });
        if let Some(esc_path) = esc_path_opt {
            let is_modern = is_modern_path(&esc_path);
            let codec = if is_modern { "sk_aes_v2" } else { "sk_des_default" };
            let (orig_raw, mut esc_val) = if should_create {
                (Vec::new(), serde_json::from_str::<Value>(MINIMAL_ESCAPE_TEMPLATE).unwrap())
            } else {
                let raw = out_entries.get(&esc_path).unwrap().clone();
                let (_, v) = decrypt_json_entry(profile, &esc_path, &raw)?;
                (raw, v)
            };
            let e_obj = esc_val
                .as_object_mut()
                .ok_or_else(|| DmeditError::Ast("escape_season_data không phải JSON object".into()))?;

            if plan.edit_escape_money {
                let m = plan
                    .escape_money_value
                    .ok_or_else(|| DmeditError::InvalidConfig("Chưa nhập Tiền Sắt Đảo Điên.".into()))?
                    .clamp(0, MAX_ESCAPE_MONEY);
                let cur_earned = e_obj.get("totalIronMoneyEarned").and_then(|v| v.as_i64()).unwrap_or(0);
                e_obj.insert("money".into(), Value::Number(m.into()));
                e_obj.insert("totalIronMoneyEarned".into(), Value::Number(cur_earned.max(m).into()));
            }
            if plan.expand_escape_storage {
                for (slot_key, target_min) in [("playerBag", 70i64), ("warehouse", 320), ("safeSlots", 2)] {
                    let container = ensure_object_mut(e_obj, slot_key);
                    let cur = container.get("slotCount").and_then(|v| v.as_i64()).unwrap_or(0);
                    container.insert("slotCount".into(), Value::Number(cur.max(target_min).into()));
                }
            }
            if plan.unlock_escape_maps_and_base {
                e_obj.insert("hasEscapedTutorial".into(), Value::Bool(true));
                if let Some(arr) = presets.get("escape_scenes_all").and_then(|v| v.as_array()) {
                    let m = merge_json_array_unique(e_obj.get("visitedEscapeSceneNames"), arr, None, false);
                    e_obj.insert("visitedEscapeSceneNames".into(), m);
                }
                if let Some(arr) = presets.get("escape_beacons_all").and_then(|v| v.as_array()) {
                    let m = merge_json_array_unique(e_obj.get("activatedBeacons"), arr, None, false);
                    e_obj.insert("activatedBeacons".into(), m);
                }
                // CRITICAL: Legacy `.data` (JsonFx) uses Hero enum string names, `.data.new` uses ints 1..41!
                let heroes_arr: Vec<Value> = if is_modern {
                    presets
                        .get("escape_heroes_all")
                        .and_then(|v| v.as_array())
                        .cloned()
                        .unwrap_or_default()
                } else if let Some(leg) = presets.get("escape_heroes_legacy").and_then(|v| v.as_array()) {
                    leg.clone()
                } else {
                    hero_names_from_game
                        .iter()
                        .skip(1)
                        .cloned()
                        .map(Value::String)
                        .collect()
                };
                if !heroes_arr.is_empty() {
                    let m1 = merge_json_array_unique(e_obj.get("unlockedHeroes"), &heroes_arr, None, false);
                    let m2 = merge_json_array_unique(e_obj.get("rescuedHeroes"), &heroes_arr, None, false);
                    e_obj.insert("unlockedHeroes".into(), m1);
                    e_obj.insert("rescuedHeroes".into(), m2);
                }
                if let Some(arr) = presets.get("escape_npcs_all").and_then(|v| v.as_array()) {
                    let m = merge_json_array_unique(e_obj.get("rescuedNpcIds"), arr, None, false);
                    e_obj.insert("rescuedNpcIds".into(), m);
                }
                if let Some(b_arr) = presets.get("escape_buildings_max").and_then(|v| v.as_array()) {
                    let cur_levels: BTreeMap<String, i64> = e_obj
                        .get("buildings")
                        .and_then(|v| v.as_array())
                        .map(|arr| {
                            arr.iter()
                                .filter_map(|x| {
                                    let name = x.get("buildingName")?.as_str()?.to_string();
                                    let lvl = x.get("level").and_then(|l| l.as_i64()).unwrap_or(0);
                                    Some((name, lvl))
                                })
                                .collect()
                        })
                        .unwrap_or_default();
                    let smart: Vec<Value> = b_arr
                        .iter()
                        .map(|el| {
                            let Some(mut obj) = el.as_object().cloned() else { return el.clone() };
                            let bname = obj
                                .get("buildingName")
                                .and_then(|v| v.as_str())
                                .unwrap_or("")
                                .to_string();
                            let want = obj.get("level").and_then(|v| v.as_i64()).unwrap_or(1);
                            let cur = cur_levels.get(&bname).copied().unwrap_or(0);
                            obj.insert("level".into(), Value::Number(cur.max(want).into()));
                            obj.insert("initialized".into(), Value::Bool(true));
                            Value::Object(obj)
                        })
                        .collect();
                    let m = merge_json_array_unique(e_obj.get("buildings"), &smart, Some("buildingName"), true);
                    e_obj.insert("buildings".into(), m);
                }
                if let Some(arr) = presets.get("escape_upgrade_blueprints_all").and_then(|v| v.as_array()) {
                    let m = merge_json_array_unique(e_obj.get("upgradeBlueprints"), arr, Some("id"), true);
                    e_obj.insert("upgradeBlueprints".into(), m);
                }
            }
            if plan.unlock_escape_craft_blueprints {
                if let Some(arr) = presets.get("escape_craft_blueprints_all").and_then(|v| v.as_array()) {
                    let m = merge_json_array_unique(e_obj.get("unlockedCraftBlueprintIds"), arr, None, false);
                    e_obj.insert("unlockedCraftBlueprintIds".into(), m);
                }
            }

            let orig_opt = if should_create { None } else { Some(orig_raw.as_slice()) };
            let encoded = encrypt_and_verify_json(profile, codec, &esc_val, orig_opt, basename(&esc_path))?;
            out_entries.insert(esc_path.clone(), encoded.clone());
            if should_create {
                created_plist_flags.insert(format!("{uid}_has_escape_season_data"), 1);
            }
            changes.push(PlannedFileChange {
                path: esc_path,
                codec: codec.into(),
                created_new: should_create,
                orig_size: orig_raw.len(),
                new_size: encoded.len(),
                summary_vi: "Đảo Điên / Escape: 6 bản đồ, 41 tướng, 7 công trình, 83 bản vẽ".into(),
                summary_en: "Escape mode: 6 maps, 41 heroes, 7 buildings, 83 blueprints".into(),
            });
        }
    }

    // 7. monsrise_data
    if plan.full_monster_rise {
        let should_create = targets.monsrise_file.is_none()
            && plan.auto_create_missing_mode_files
            && !uid.is_empty();
        let mons_path_opt = targets.monsrise_file.clone().or_else(|| {
            if should_create {
                let ext = if inspection.prefer_modern_format { ".data.new" } else { ".data" };
                Some(join_doc_path(&ws.documents_prefix, &format!("monsrise_data_{uid}_{ext}")))
            } else {
                None
            }
        });
        if let Some(mons_path) = mons_path_opt {
            let is_modern = is_modern_path(&mons_path);
            let codec = if is_modern { "sk_aes_v2" } else { "sk_des_default" };
            let (orig_raw, mut mons_val) = if should_create {
                (Vec::new(), serde_json::from_str::<Value>(MINIMAL_MONSRISE_TEMPLATE).unwrap())
            } else {
                let raw = out_entries.get(&mons_path).unwrap().clone();
                let (_, v) = decrypt_json_entry(profile, &mons_path, &raw)?;
                (raw, v)
            };
            let m_obj = mons_val
                .as_object_mut()
                .ok_or_else(|| DmeditError::Ast("monsrise_data không phải JSON object".into()))?;
            if let Some(p) = presets.get("monsrise_monsters_all").and_then(|v| v.as_object()) {
                let dst = ensure_object_mut(m_obj, "CollectedMonsters");
                for (k, v) in p {
                    dst.insert(k.clone(), v.clone());
                }
            }
            if let Some(p) = presets.get("monsrise_emblems_all").and_then(|v| v.as_object()) {
                let dst = ensure_object_mut(m_obj, "CollectedEmblems");
                for (k, v) in p {
                    dst.insert(k.clone(), v.clone());
                }
            }
            if let Some(arr) = presets.get("monsrise_unlocked_contents_all").and_then(|v| v.as_array()) {
                let merged = merge_json_array_unique(m_obj.get("unlockedContents"), arr, None, false);
                m_obj.insert("unlockedContents".into(), merged);
            }
            let cur_pve = m_obj.get("pveGameTimes").and_then(|v| v.as_i64()).unwrap_or(0);
            m_obj.insert("pveGameTimes".into(), Value::Number(cur_pve.max(1).into()));

            let orig_opt = if should_create { None } else { Some(orig_raw.as_slice()) };
            let encoded = encrypt_and_verify_json(profile, codec, &mons_val, orig_opt, basename(&mons_path))?;
            out_entries.insert(mons_path.clone(), encoded.clone());
            if should_create {
                created_plist_flags.insert(format!("{uid}_has_monsrise_data"), 1);
            }
            changes.push(PlannedFileChange {
                path: mons_path,
                codec: codec.into(),
                created_new: should_create,
                orig_size: orig_raw.len(),
                new_size: encoded.len(),
                summary_vi: "Đấu trường Quái vật: 25 quái, 35 ấn ký, 28 màn chơi".into(),
                summary_en: "Monster Rise: 25 monsters, 35 emblems, 28 stages".into(),
            });
        }
    }

    // 8. misc_data (Kill effects with 8.9.0 ownership protection)
    if plan.full_kill_effects {
        let should_create = targets.misc_file.is_none()
            && plan.auto_create_missing_mode_files
            && !uid.is_empty();
        let misc_path_opt = targets.misc_file.clone().or_else(|| {
            if should_create {
                let ext = if inspection.prefer_modern_format { ".data.new" } else { ".data" };
                Some(join_doc_path(&ws.documents_prefix, &format!("misc_data_{uid}_{ext}")))
            } else {
                None
            }
        });
        if let Some(misc_path) = misc_path_opt {
            let is_modern = is_modern_path(&misc_path);
            let codec = if is_modern { "sk_aes_v2" } else { "sk_des_default" };
            let (orig_raw, mut misc_val) = if should_create {
                (Vec::new(), serde_json::from_str::<Value>(MINIMAL_MISC_TEMPLATE).unwrap())
            } else {
                let raw = out_entries.get(&misc_path).unwrap().clone();
                let (_, v) = decrypt_json_entry(profile, &misc_path, &raw)?;
                (raw, v)
            };
            let mc_obj = misc_val
                .as_object_mut()
                .ok_or_else(|| DmeditError::Ast("misc_data không phải JSON object".into()))?;
            if let Some(arr) = presets.get("kill_effects_all").and_then(|v| v.as_array()) {
                let allowed: Vec<Value> = arr
                    .iter()
                    .filter(|el| {
                        !plan.skip_protected_ownership_items
                            || !el.as_i64().map(is_protected_kill_effect).unwrap_or(false)
                    })
                    .cloned()
                    .collect();
                let merged = merge_json_array_unique(mc_obj.get("unlockedKillEffectIds"), &allowed, None, false);
                mc_obj.insert("unlockedKillEffectIds".into(), merged);
            }

            let orig_opt = if should_create { None } else { Some(orig_raw.as_slice()) };
            let encoded = encrypt_and_verify_json(profile, codec, &misc_val, orig_opt, basename(&misc_path))?;
            out_entries.insert(misc_path.clone(), encoded.clone());
            if should_create {
                created_plist_flags.insert(format!("{uid}_has_misc_data"), 1);
            }
            changes.push(PlannedFileChange {
                path: misc_path,
                codec: codec.into(),
                created_new: should_create,
                orig_size: orig_raw.len(),
                new_size: encoded.len(),
                summary_vi: if plan.skip_protected_ownership_items {
                    "Hiệu ứng tiêu diệt (0..8, bỏ qua #9–10 theo bảo vệ 8.9.0)".into()
                } else {
                    "Toàn bộ 11 hiệu ứng tiêu diệt (0..10)".into()
                },
                summary_en: if plan.skip_protected_ownership_items {
                    "Kill effects (0..8, skipping #9–10 per 8.9.0 protection)".into()
                } else {
                    "All 11 kill effects (0..10)".into()
                },
            });
        }
    }

    // Apply any created mode flags into .plist
    if !created_plist_flags.is_empty() {
        if let Some(ref plist_path) = targets.plist_file {
            if let Some(cur_plist) = out_entries.get(plist_path).cloned() {
                let patched = set_plist_int_flags(&cur_plist, &created_plist_flags)?;
                out_entries.insert(plist_path.clone(), patched);
            }
        }
    }

    let safety = evaluate_cloud_safety(plan, &inspection);
    let output_file_name = build_output_filename(ws, &uid, "8.9.0_Edited");

    Ok(ExecutedPatch {
        preview: IosPatchPreview {
            selected_uid: uid,
            edition: inspection.edition,
            output_file_name,
            changes,
            plist_updated_keys_count,
            skipped_notes_vi: skipped_vi,
            skipped_notes_en: skipped_en,
            safety,
        },
        patched_entries: out_entries,
    })
}

pub fn preview_ios_patch(
    ws: &LoadedIosWorkspace,
    profile: &GameProfile,
    presets: &Map<String, Value>,
    plan: &IosQuickModPlan,
) -> Result<IosPatchPreview> {
    let executed = execute_ios_patch(ws, profile, presets, plan)?;
    Ok(executed.preview)
}

pub fn apply_ios_patch(
    ws: &LoadedIosWorkspace,
    profile: &GameProfile,
    presets: &Map<String, Value>,
    plan: &IosQuickModPlan,
) -> Result<IosPatchApplyResult> {
    let executed = execute_ios_patch(ws, profile, presets, plan)?;
    let archive_bytes = pack_workspace_zip(&executed.patched_entries)?;
    Ok(IosPatchApplyResult {
        preview: executed.preview,
        archive_bytes,
    })
}

// ---------- Advanced Manual Inspection & Editing ----------

pub fn read_entry_decrypted_text(
    ws: &LoadedIosWorkspace,
    profile: &GameProfile,
    path: &str,
) -> Result<String> {
    let bytes = ws
        .entries
        .get(path)
        .ok_or_else(|| DmeditError::NotFound(path.to_string()))?;
    let (_, val) = decrypt_json_entry(profile, path, bytes)?;
    serde_json::to_string_pretty(&val)
        .map_err(|e| DmeditError::Ast(format!("Không thể định dạng JSON: {e}")))
}

/// Writes an edited JSON entry back into the workspace (re-encrypted + round-trip verified).
/// If `path` is `game.data` and a `.plist` is present, automatically mirrors changed fields into `.plist`!
pub fn write_entry_encrypted_and_pack(
    ws: &LoadedIosWorkspace,
    profile: &GameProfile,
    path: &str,
    new_json_text: &str,
    uid: &str,
) -> Result<(Vec<u8>, usize)> {
    let orig_bytes = ws
        .entries
        .get(path)
        .ok_or_else(|| DmeditError::NotFound(path.to_string()))?;
    let (codec, orig_val) = decrypt_json_entry(profile, path, orig_bytes)?;
    let new_val: Value = serde_json::from_str(new_json_text.trim_start_matches('\u{feff}'))
        .map_err(|e| DmeditError::Ast(format!("Lỗi cú pháp JSON: {e}")))?;

    let encoded = encrypt_and_verify_json(profile, &codec, &new_val, Some(orig_bytes), basename(path))?;
    let mut out_entries = ws.entries.clone();
    out_entries.insert(path.to_string(), encoded);

    let mut synced_plist_keys = 0usize;
    if basename(path).eq_ignore_ascii_case("game.data") {
        if let Some(ref plist_path) = ws.plist_path {
            if let Some(orig_plist) = out_entries.get(plist_path).cloned() {
                let synced = sync_game_data_to_plist(
                    &orig_plist,
                    Some(&orig_val),
                    &new_val,
                    uid,
                    &PlistSyncOptions::changed_only_all(),
                )?;
                synced_plist_keys = synced.updated_keys_count;
                out_entries.insert(plist_path.clone(), synced.bytes);
            }
        }
    }

    let zip_bytes = pack_workspace_zip(&out_entries)?;
    Ok((zip_bytes, synced_plist_keys))
}

pub fn inspect_workspace_plist_entries(ws: &LoadedIosWorkspace) -> Result<Vec<PlistEntryView>> {
    let plist_path = ws
        .plist_path
        .as_ref()
        .ok_or_else(|| DmeditError::NotFound("Không tìm thấy tệp .plist trong gói.".into()))?;
    let bytes = ws
        .entries
        .get(plist_path)
        .ok_or_else(|| DmeditError::NotFound(plist_path.clone()))?;
    list_plist_entries(bytes)
}

pub fn patch_workspace_plist_key_and_pack(
    ws: &LoadedIosWorkspace,
    key: &str,
    value_type: &str,
    new_value: &str,
) -> Result<Vec<u8>> {
    let plist_path = ws
        .plist_path
        .as_ref()
        .ok_or_else(|| DmeditError::NotFound("Không tìm thấy tệp .plist trong gói.".into()))?;
    let orig_bytes = ws
        .entries
        .get(plist_path)
        .ok_or_else(|| DmeditError::NotFound(plist_path.clone()))?;
    let patched = patch_plist_single_key(orig_bytes, key, value_type, new_value)?;
    let mut out_entries = ws.entries.clone();
    out_entries.insert(plist_path.clone(), patched);
    pack_workspace_zip(&out_entries)
}

// ---------- Anonymized Share Export ----------

pub fn export_shared_ios_archive(
    ws: &LoadedIosWorkspace,
    profile: &GameProfile,
    selected_uid: &str,
) -> Result<SharedExportResult> {
    let inspection = inspect_ios_workspace(
        ws,
        profile,
        if selected_uid.trim().is_empty() { None } else { Some(selected_uid) },
    )?;
    let uid = inspection.selected_uid;
    let mut shared_entries: BTreeMap<String, Vec<u8>> = BTreeMap::new();
    let mut included_files = Vec::new();
    let mut stripped_json_keys_count = 0usize;

    // 1. Copy only game.data + shard files belonging to `uid`, renaming `<uid>` -> `SHARED` and stripping JSON keys
    for (path, raw) in &ws.entries {
        if parent_dir(path) != ws.documents_prefix {
            continue;
        }
        let name = basename(path);
        let new_name = if name.eq_ignore_ascii_case("game.data") {
            "game.data".to_string()
        } else if let Some((pfx, fuid, is_mod)) = match_uid_shard_file(name) {
            if !uid.is_empty() && !fuid.eq_ignore_ascii_case(&uid) {
                continue; // Do not mix other accounts into shared archive!
            }
            let ext = if is_mod { ".data.new" } else { ".data" };
            format!("{pfx}_SHARED_{ext}")
        } else {
            continue;
        };

        let final_bytes = if let Some(rule) = match_file_rule(profile, name) {
            if rule.format == crate::model::DataFormat::Json {
                if let Ok(plain) = decrypt_with_profile(profile, &rule.codec, raw) {
                    if let Ok(text) = String::from_utf8(plain) {
                        let clean_text = sanitize_json_text(text.trim_start_matches('\u{feff}'), &profile.sanitizer);
                        if clean_text.len() != text.trim_start_matches('\u{feff}').len() {
                            stripped_json_keys_count += 1;
                        }
                        encrypt_with_profile(profile, &rule.codec, clean_text.as_bytes(), Some(raw))
                            .unwrap_or_else(|_| raw.clone())
                    } else {
                        raw.clone()
                    }
                } else {
                    raw.clone()
                }
            } else {
                raw.clone()
            }
        } else {
            raw.clone()
        };

        let target = format!("Documents/{new_name}");
        included_files.push(target.clone());
        shared_entries.insert(target, final_bytes);
    }

    // 2. Include sanitized `.plist` (only gameplay keys renamed to SHARED_*, all tokens/emails/device IDs stripped)
    let mut removed_plist_keys_count = 0usize;
    let mut removed_plist_keys_sample = Vec::new();
    if let Some(ref plist_path) = ws.plist_path {
        if let Some(orig_plist) = ws.entries.get(plist_path) {
            let clean = sanitize_plist_for_share(orig_plist, &uid)?;
            removed_plist_keys_count = clean.removed_keys.len();
            removed_plist_keys_sample = clean.removed_keys.into_iter().take(20).collect();
            let target = format!("Library/Preferences/{}", basename(plist_path));
            included_files.push(target.clone());
            shared_entries.insert(target, clean.bytes);
        }
    }

    if shared_entries.is_empty() {
        return Err(DmeditError::Backup(
            "Không có tệp hợp lệ nào để xuất bản chia sẻ.".into(),
        ));
    }

    let archive_bytes = pack_workspace_zip(&shared_entries)?;
    Ok(SharedExportResult {
        output_file_name: "SoulKnight_iOS_SHARED_8.9.0_Sanitized.zip".into(),
        archive_bytes,
        included_files,
        removed_plist_keys_count,
        removed_plist_keys_sample,
        stripped_json_keys_count,
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::plist_sync::{encode_plist_dict, PlistFormat};
    use plist::{Dictionary, Value as PlistValue};

    fn load_bundled_profile_and_presets() -> (GameProfile, Map<String, Value>) {
        let base = std::path::Path::new(env!("CARGO_MANIFEST_DIR"))
            .join("../../../app/src/main/assets/profiles/soul_knight");
        let profile: GameProfile =
            serde_json::from_str(&std::fs::read_to_string(base.join("profile.json")).unwrap()).unwrap();
        let presets: Value = serde_json::from_str(
            &std::fs::read_to_string(base.join("presets/full_resources_80900.json")).unwrap(),
        )
        .unwrap();
        (profile, presets.as_object().unwrap().clone())
    }

    fn make_synthetic_ios_zip(
        profile: &GameProfile,
        bundle_id: &str,
        version: &str,
        uid: &str,
        imazing: bool,
        include_plist: bool,
    ) -> Vec<u8> {
        let doc_dir = if imazing { "Container/Documents" } else { "Documents" };
        let pref_dir = if imazing {
            "Container/Library/Preferences"
        } else {
            "Library/Preferences"
        };

        let mut entries: BTreeMap<String, Vec<u8>> = BTreeMap::new();
        if imazing {
            entries.insert("Info.plist".into(), b"<plist><dict/></plist>".to_vec());
        }

        let game = serde_json::json!({
            "heroUnlock": {"Knight": false, "Ranger": false, "AiGirl": false},
            "heroLevel": {"Knight": 0, "Ranger": 0, "AiGirl": 0},
            "skinLock": {
                "Knight": [{"Key": 0, "Value": 1}, {"Key": 1, "Value": 2000}],
                "AiGirl": [{"Key": 0, "Value": 1}, {"Key": 10, "Value": -19}]
            },
            "heroSkillUnlock": {"Knight": [{"Key": 0, "Value": true}, {"Key": 1, "Value": false}]},
            "petUnlock": {"Cat": true, "Dog": false, "MuscleReindeer": false},
            "rebornCard": false,
            "roomObjectLevel": {"Chest": 0, "Safe": 0, "Book": 0, "Planet": 0, "CatFood": 0},
            "gems": 0, "lastGems": 0, "varGems": 0, "cumulativeGems": 0,
            "hasTutorial": 0, "firstInRoom": 0, "totalIndex": 0
        });
        let item = serde_json::json!({
            "materials": {}, "seeds": {}, "blueprints": {}, "tokenTickets": {},
            "specialTickets": {}, "itemUnlock": [], "handStyleIndexList": [],
            "mythicWeapons": [], "jewelryData": {}, "got_bossrush_ticket": false
        });
        let we = serde_json::json!({"weapons": {}});
        let stat = serde_json::json!({
            "object2ObtainTime": {},
            "StatisticsData": {
                "LevelGameStatisticData": {
                    "_enterDungeonTimes": {},
                    "_finishDungeonTimes": {},
                    "_highestLevelArrived": {},
                    "_enterBadAssTimes": 0,
                    "$type": "GameStatisticSystem.LevelGameStatisticData"
                }
            },
            "event2Count": {}, "passInfo": {}, "recordedEvents": []
        });
        let season = serde_json::json!({"coin": 0, "cumulativeCoinCount": 0, "chips": []});
        let esc: Value = serde_json::from_str(MINIMAL_ESCAPE_TEMPLATE).unwrap();
        let mons: Value = serde_json::from_str(MINIMAL_MONSRISE_TEMPLATE).unwrap();
        let misc: Value = serde_json::from_str(MINIMAL_MISC_TEMPLATE).unwrap();

        entries.insert(
            format!("{doc_dir}/game.data"),
            encrypt_with_profile(profile, "sk_xor", game.to_string().as_bytes(), None).unwrap(),
        );
        entries.insert(
            format!("{doc_dir}/item_data_{uid}_.data"),
            encrypt_with_profile(profile, "sk_des_default", item.to_string().as_bytes(), None).unwrap(),
        );
        entries.insert(
            format!("{doc_dir}/weapon_evolution_data_{uid}_.data"),
            encrypt_with_profile(profile, "sk_des_default", we.to_string().as_bytes(), None).unwrap(),
        );
        entries.insert(
            format!("{doc_dir}/statistic_{uid}_.data"),
            encrypt_with_profile(profile, "sk_des_statistic", stat.to_string().as_bytes(), None).unwrap(),
        );
        entries.insert(
            format!("{doc_dir}/season_data_{uid}_.data"),
            encrypt_with_profile(profile, "sk_des_default", season.to_string().as_bytes(), None).unwrap(),
        );
        entries.insert(
            format!("{doc_dir}/escape_season_data_{uid}_.data"),
            encrypt_with_profile(profile, "sk_des_default", esc.to_string().as_bytes(), None).unwrap(),
        );
        entries.insert(
            format!("{doc_dir}/monsrise_data_{uid}_.data"),
            encrypt_with_profile(profile, "sk_des_default", mons.to_string().as_bytes(), None).unwrap(),
        );
        entries.insert(
            format!("{doc_dir}/misc_data_{uid}_.data"),
            encrypt_with_profile(profile, "sk_des_default", misc.to_string().as_bytes(), None).unwrap(),
        );

        if include_plist {
            let mut d = Dictionary::new();
            d.insert("LastConfigBranch".into(), PlistValue::String("IOS".into()));
            d.insert("LastConfigVersion".into(), PlistValue::String(version.into()));
            d.insert("last_account_id".into(), PlistValue::String(uid.into()));
            d.insert("cloudSaveId".into(), PlistValue::String(format!("IOS_{uid}")));
            d.insert("SdkSessionCacheV2#1".into(), PlistValue::String("{\"Token\":\"secret\"}".into()));
            d.insert(format!("{uid}_c0_unlock"), PlistValue::String("True".into()));
            d.insert(format!("{uid}_c2_skin10"), PlistValue::Integer((-19).into()));
            d.insert(format!("{uid}_p2_unlock"), PlistValue::String("False".into()));
            d.insert(format!("{uid}_last_gems"), PlistValue::Integer(0.into()));
            entries.insert(
                format!("{pref_dir}/{bundle_id}.plist"),
                encode_plist_dict(&d, PlistFormat::Binary).unwrap(),
            );
        }

        pack_workspace_zip(&entries).unwrap()
    }

    #[test]
    fn full_ios_cloud_safe_patch_respects_all_invariants_and_imazingapp() {
        let (profile, presets) = load_bundled_profile_and_presets();
        let zip_bytes = make_synthetic_ios_zip(
            &profile,
            "com.ChillyRoom.DungeonShooter",
            "8.9.0",
            "100000001",
            true,
            true,
        );

        let ws = load_workspace_from_zip(&zip_bytes, "SoulKnight.imazingapp").unwrap();
        assert_eq!(ws.kind, ArchiveKind::ImazingApp);

        let insp = inspect_ios_workspace(&ws, &profile, None).unwrap();
        assert_eq!(insp.edition, IosEdition::Global);
        assert_eq!(insp.version_status, VersionStatus::Supported);
        assert!(insp.can_quick_patch);
        assert!(!insp.is_experimental_edition);
        assert_eq!(insp.selected_uid, "100000001");

        let plan = IosQuickModPlan::cloud_safe_defaults();
        let res = apply_ios_patch(&ws, &profile, &presets, &plan).unwrap();
        assert!(res.preview.output_file_name.ends_with(".imazingapp"));

        let out_ws = load_workspace_from_zip(&res.archive_bytes, &res.preview.output_file_name).unwrap();
        assert!(out_ws.entries.contains_key("Info.plist"));

        // Verify item_data specialTickets is a JSON Object (not array!) and no fish chips
        let (_, item_out) = decrypt_json_entry(
            &profile,
            "Container/Documents/item_data_100000001_.data",
            out_ws.entries.get("Container/Documents/item_data_100000001_.data").unwrap(),
        )
        .unwrap();
        assert!(item_out["specialTickets"].is_object());
        assert!(item_out["materials"].get("material_fish").is_none());

        // Verify escape_season_data legacy uses string hero names, not integers
        let (_, esc_out) = decrypt_json_entry(
            &profile,
            "Container/Documents/escape_season_data_100000001_.data",
            out_ws.entries.get("Container/Documents/escape_season_data_100000001_.data").unwrap(),
        )
        .unwrap();
        let uh = esc_out["unlockedHeroes"].as_array().unwrap();
        assert_eq!(uh.len(), 41);
        assert!(uh.iter().all(|v| v.is_string()));

        // Verify 6 ownership-protected items stayed untouched
        let (_, game_out) = decrypt_json_entry(
            &profile,
            "Container/Documents/game.data",
            out_ws.entries.get("Container/Documents/game.data").unwrap(),
        )
        .unwrap();
        assert_eq!(game_out["petUnlock"]["MuscleReindeer"], Value::Bool(false));
        let ai_s10 = game_out["skinLock"]["AiGirl"]
            .as_array()
            .unwrap()
            .iter()
            .find(|e| e["Key"] == 10)
            .unwrap();
        assert_eq!(ai_s10["Value"], -19);

        let (_, we_out) = decrypt_json_entry(
            &profile,
            "Container/Documents/weapon_evolution_data_100000001_.data",
            out_ws.entries.get("Container/Documents/weapon_evolution_data_100000001_.data").unwrap(),
        )
        .unwrap();
        assert!(we_out["weapons"].get("weapon_012").is_none());
        assert_eq!(we_out["weapons"]["weapon_300"]["UnlockedSkins"].as_array().unwrap().len(), 0);

        let (_, misc_out) = decrypt_json_entry(
            &profile,
            "Container/Documents/misc_data_100000001_.data",
            out_ws.entries.get("Container/Documents/misc_data_100000001_.data").unwrap(),
        )
        .unwrap();
        let kills = misc_out["unlockedKillEffectIds"].as_array().unwrap();
        assert!(!kills.contains(&Value::Number(9.into())));
        assert!(!kills.contains(&Value::Number(10.into())));

        // Verify Forge Weapons 1,083 + full 6 fields in WeaponGameStatisticData
        let (_, stat_out) = decrypt_json_entry(
            &profile,
            "Container/Documents/statistic_100000001_.data",
            out_ws.entries.get("Container/Documents/statistic_100000001_.data").unwrap(),
        )
        .unwrap();
        assert_eq!(stat_out["object2ObtainTime"].as_object().unwrap().len(), 1083);
        let wgsd = stat_out["StatisticsData"]["WeaponGameStatisticData"].as_object().unwrap();
        assert_eq!(wgsd["_weaponUsedTimes"].as_object().unwrap().len(), 1083);
        assert!(wgsd.contains_key("_weaponBuiltTimes"));
        assert_eq!(wgsd["$type"], "GameStatisticSystem.WeaponGameStatisticData");

        // Verify shared export anonymizes UID and removes token
        let shared = export_shared_ios_archive(&out_ws, &profile, "100000001").unwrap();
        assert!(shared.removed_plist_keys_count >= 2);
        let shared_ws = load_workspace_from_zip(&shared.archive_bytes, &shared.output_file_name).unwrap();
        assert!(shared_ws.entries.contains_key("Documents/item_data_SHARED_.data"));
        assert!(!shared_ws.entries.keys().any(|k| k.contains("100000001")));
    }

    #[test]
    fn enforces_version_lock_missing_plist_and_vn_experimental_flag() {
        let (profile, presets) = load_bundled_profile_and_presets();

        // 1. Unsupported version (8.8.1) is blocked
        let old_zip = make_synthetic_ios_zip(&profile, "com.ChillyRoom.DungeonShooter", "8.8.1", "111", false, true);
        let old_ws = load_workspace_from_zip(&old_zip, "old.json").unwrap(); // renamed .json still opens!
        let old_insp = inspect_ios_workspace(&old_ws, &profile, None).unwrap();
        assert_eq!(old_insp.version_status, VersionStatus::Unsupported);
        assert!(!old_insp.can_quick_patch);
        assert!(apply_ios_patch(&old_ws, &profile, &presets, &IosQuickModPlan::default()).is_err());

        // 2. Missing .plist blocks Quick Mod
        let no_plist_zip = make_synthetic_ios_zip(&profile, "com.ChillyRoom.DungeonShooter", "8.9.0", "111", false, false);
        let np_ws = load_workspace_from_zip(&no_plist_zip, "no_plist.zip").unwrap();
        let np_insp = inspect_ios_workspace(&np_ws, &profile, None).unwrap();
        assert!(!np_insp.has_plist);
        assert!(!np_insp.can_patch_game_data);

        // 3. iOS App Store VN detected with experimental warning
        let vn_zip = make_synthetic_ios_zip(&profile, "com.ChillyRoom.DungeonShooter.ios.vn", "8.9.0", "222", false, true);
        let vn_ws = load_workspace_from_zip(&vn_zip, "vn.zip").unwrap();
        let vn_insp = inspect_ios_workspace(&vn_ws, &profile, None).unwrap();
        assert_eq!(vn_insp.edition, IosEdition::Vietnam);
        assert!(vn_insp.is_experimental_edition);
        assert!(vn_insp.can_quick_patch);
        assert!(!vn_insp.warnings_vi.is_empty());
    }

    #[test]
    fn enforces_zip_bomb_limits_and_skips_ios_cache_on_standard_zip() {
        let (profile, _) = load_bundled_profile_and_presets();

        // 1. Standard ZIP skips Library/Caches/* while preserving Documents & Preferences
        let base_zip = make_synthetic_ios_zip(
            &profile,
            "com.ChillyRoom.DungeonShooter",
            "8.9.0",
            "100000001",
            false,
            true,
        );
        let mut std_entries = load_workspace_from_zip(&base_zip, "Archive.zip").unwrap().entries;
        std_entries.insert("Library/Caches/unity_shader_cache.bin".into(), vec![0xAB; 64 * 1024]);
        let std_with_cache = pack_workspace_zip(&std_entries).unwrap();
        let loaded_std = load_workspace_from_zip(&std_with_cache, "Archive.zip").unwrap();
        assert!(!loaded_std.entries.contains_key("Library/Caches/unity_shader_cache.bin"));
        assert!(loaded_std.entries.contains_key("Documents/game.data"));
        assert!(loaded_std.plist_path.is_some());

        // 2. .imazingapp preserves Container/Library/Caches/* for intact iMazing Restore
        let base_imazing = make_synthetic_ios_zip(
            &profile,
            "com.ChillyRoom.DungeonShooter",
            "8.9.0",
            "100000001",
            true,
            true,
        );
        let mut im_entries = load_workspace_from_zip(&base_imazing, "SoulKnight.imazingapp")
            .unwrap()
            .entries;
        im_entries.insert("Container/Library/Caches/keep.bin".into(), vec![0xCD; 1024]);
        let im_with_cache = pack_workspace_zip(&im_entries).unwrap();
        let loaded_im = load_workspace_from_zip(&im_with_cache, "SoulKnight.imazingapp").unwrap();
        assert!(loaded_im.entries.contains_key("Container/Library/Caches/keep.bin"));

        // 3. Deflated Zip Bomb (> 32 MB single entry) is rejected cleanly without OOM
        let mut bomb_cursor = Cursor::new(Vec::new());
        {
            let mut zw = ZipWriter::new(&mut bomb_cursor);
            let opts = SimpleFileOptions::default().compression_method(CompressionMethod::Deflated);
            zw.start_file("Documents/bomb.bin", opts).unwrap();
            let chunk = vec![0u8; 1024 * 1024];
            for _ in 0..33 {
                zw.write_all(&chunk).unwrap();
            }
            zw.finish().unwrap();
        }
        let bomb_bytes = bomb_cursor.into_inner();
        assert!(bomb_bytes.len() < 256 * 1024); // Small compressed payload (~33 KB)
        let err = load_workspace_from_zip(&bomb_bytes, "bomb.zip").unwrap_err();
        assert!(err.to_string().contains("32 MB"));
    }
}
