use crate::error::{DmeditError, Result};
use plist::{Dictionary, Integer, Value as PlistValue};
use regex::Regex;
use serde::{Deserialize, Serialize};
use serde_json::Value as JsonValue;
use std::collections::{BTreeMap, BTreeSet, HashSet};
use std::io::Cursor;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum PlistFormat {
    Binary,
    Xml,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct IosPlistSummary {
    pub format: PlistFormat,
    pub total_keys: usize,
    pub bundle_id_hint: Option<String>,
    pub config_branch: Option<String>,
    pub config_version: Option<String>,
    pub active_uid_hint: Option<String>,
    pub observed_uids: Vec<String>,
    pub is_modern_rij_enabled: bool,
    pub modern_rij_enabled_uids: Vec<String>,
    pub modern_rij_disabled_uids: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlistSyncResult {
    pub bytes: Vec<u8>,
    pub updated_keys_count: usize,
    pub updated_keys: Vec<String>,
    pub synced_prefix: String,
    pub format: PlistFormat,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PlistEntryView {
    pub key: String,
    pub value_type: String,
    pub display_value: String,
    pub is_gameplay: bool,
    pub is_sensitive: bool,
    pub editable: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SanitizedPlistResult {
    pub bytes: Vec<u8>,
    pub removed_keys: Vec<String>,
    pub kept_keys_count: usize,
    pub renamed_keys_count: usize,
    pub format: PlistFormat,
}

#[derive(Debug, Clone, Default)]
pub struct PlistSyncOptions {
    pub sync_heroes: bool,
    pub sync_hero_levels: bool,
    pub sync_skins: bool,
    pub sync_skills: bool,
    pub sync_pets: bool,
    pub sync_reborn_card: bool,
    pub sync_room_objects: bool,
    pub sync_gems: bool,
    pub sync_modes: bool,
    pub selected_heroes: HashSet<String>,
    /// When true, only keys whose value actually changed between `before` and `after`
    /// are synced for skinLock / petUnlock (preserves skipped/protected items untouched).
    pub skins_changed_only: bool,
    pub pets_changed_only: bool,
    /// When true (manual JSON edit mode), only sync fields that changed from `before` to `after`.
    pub changed_only: bool,
}

impl PlistSyncOptions {
    pub fn changed_only_all() -> Self {
        Self {
            sync_heroes: true,
            sync_hero_levels: true,
            sync_skins: true,
            sync_skills: true,
            sync_pets: true,
            sync_reborn_card: true,
            sync_room_objects: true,
            sync_gems: true,
            sync_modes: true,
            selected_heroes: HashSet::new(),
            skins_changed_only: true,
            pets_changed_only: true,
            changed_only: true,
        }
    }
}

pub fn detect_plist_format(bytes: &[u8]) -> PlistFormat {
    if bytes.starts_with(b"bplist00") {
        PlistFormat::Binary
    } else {
        PlistFormat::Xml
    }
}

pub fn parse_plist_dict(bytes: &[u8]) -> Result<(Dictionary, PlistFormat)> {
    let format = detect_plist_format(bytes);
    let val = PlistValue::from_reader(Cursor::new(bytes))
        .map_err(|e| DmeditError::Plist(format!("Không thể đọc tệp .plist: {e}")))?;
    let dict = val
        .into_dictionary()
        .ok_or_else(|| DmeditError::Plist("Tệp .plist không có root dictionary".into()))?;
    Ok((dict, format))
}

pub fn encode_plist_dict(dict: &Dictionary, format: PlistFormat) -> Result<Vec<u8>> {
    let val = PlistValue::Dictionary(dict.clone());
    let mut out = Vec::new();
    match format {
        PlistFormat::Binary => val
            .to_writer_binary(&mut out)
            .map_err(|e| DmeditError::Plist(format!("Lỗi ghi bplist00: {e}")))?,
        PlistFormat::Xml => val
            .to_writer_xml(&mut out)
            .map_err(|e| DmeditError::Plist(format!("Lỗi ghi XML plist: {e}")))?,
    }
    // Round-trip verification
    let reloaded = PlistValue::from_reader(Cursor::new(&out))
        .map_err(|e| DmeditError::Verification(format!("Xác minh đọc lại .plist thất bại: {e}")))?;
    if reloaded.as_dictionary().is_none() {
        return Err(DmeditError::Verification(
            "Tệp .plist sau khi ghi không còn là dictionary hợp lệ".into(),
        ));
    }
    Ok(out)
}

fn plist_val_as_string(v: &PlistValue) -> Option<String> {
    match v {
        PlistValue::String(s) => Some(s.clone()),
        PlistValue::Integer(i) => i.as_signed().map(|n| n.to_string()).or_else(|| i.as_unsigned().map(|n| n.to_string())),
        PlistValue::Boolean(b) => Some(if *b { "True".into() } else { "False".into() }),
        PlistValue::Real(r) => Some(r.to_string()),
        PlistValue::Data(d) => std::str::from_utf8(d).ok().map(|s| s.to_string()),
        _ => None,
    }
}

fn plist_val_as_i64(v: &PlistValue) -> Option<i64> {
    match v {
        PlistValue::Integer(i) => i.as_signed(),
        PlistValue::String(s) => s.trim().parse::<i64>().ok(),
        PlistValue::Boolean(b) => Some(if *b { 1 } else { 0 }),
        _ => None,
    }
}

pub fn normalize_uid_value(raw: &str) -> Option<String> {
    let mut v = raw.trim().trim_end_matches('_').to_string();
    if is_empty_or_placeholder_uid(&v) {
        return None;
    }
    let provider_re = Regex::new(
        r"(?i)^(?:IOS|VNM|GPV2|GP|TapTap|Apple|ChillyRoom|Chilly|Google|Facebook|FB|Huawei|Bilibili|Steam|KTPlay|Guest|Oppo|Vivo|Xiaomi)_(.+)$",
    )
    .ok()?;
    if let Some(caps) = provider_re.captures(&v) {
        if let Some(stripped) = caps.get(1) {
            v = stripped.as_str().trim().trim_end_matches('_').to_string();
        }
    }
    if is_empty_or_placeholder_uid(&v) {
        return None;
    }
    if v.chars().any(|c| c.is_whitespace() || c == '/' || c == '\\') {
        return None;
    }
    Some(v)
}

fn is_empty_or_placeholder_uid(v: &str) -> bool {
    v.is_empty() || v == "0" || v.eq_ignore_ascii_case("null") || v.eq_ignore_ascii_case("LOCAL")
}

fn extract_uid_from_sdk_json(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if !trimmed.starts_with('{') {
        return None;
    }
    let val: JsonValue = serde_json::from_str(trimmed).ok()?;
    let obj = val.as_object()?;
    for k in ["Id", "id", "Uid", "uid", "AccountId", "accountId"] {
        if let Some(v) = obj.get(k) {
            let s = match v {
                JsonValue::String(s) => s.clone(),
                JsonValue::Number(n) => n.to_string(),
                _ => continue,
            };
            if let Some(uid) = normalize_uid_value(&s) {
                return Some(uid);
            }
        }
    }
    if let Some(user_obj) = obj.get("User").or_else(|| obj.get("user")).and_then(|u| u.as_object()) {
        for k in ["Id", "id", "Uid", "uid"] {
            if let Some(v) = user_obj.get(k) {
                let s = match v {
                    JsonValue::String(s) => s.clone(),
                    JsonValue::Number(n) => n.to_string(),
                    _ => continue,
                };
                if let Some(uid) = normalize_uid_value(&s) {
                    return Some(uid);
                }
            }
        }
    }
    None
}

fn extract_player_id_from_sdk_json(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if !trimmed.starts_with('{') {
        return None;
    }
    let val: JsonValue = serde_json::from_str(trimmed).ok()?;
    let obj = val.as_object()?;
    for k in ["PlayerId", "playerId", "Pid", "pid"] {
        if let Some(v) = obj.get(k) {
            let s = match v {
                JsonValue::String(s) => s.clone(),
                JsonValue::Number(n) => n.to_string(),
                _ => continue,
            };
            if let Some(pid) = normalize_uid_value(&s) {
                return Some(pid);
            }
        }
    }
    None
}

fn resolve_migrated_pid_account(dict: &Dictionary, legacy_uid: Option<&str>, player_id: Option<&str>) -> Option<String> {
    if let Some(pid) = player_id {
        let re = Regex::new(&format!(r"(?i)^(pid_[A-Za-z0-9]+_{})_", regex::escape(pid))).ok()?;
        for key in dict.keys() {
            if let Some(caps) = re.captures(key) {
                return Some(caps[1].to_string());
            }
        }
    }
    if let Some(uid) = legacy_uid {
        let pid_cloud_re = Regex::new(r"(?i)^(pid_[A-Za-z0-9]+_[0-9]+)_cloudSaveId$").ok()?;
        for (key, val) in dict.iter() {
            if let Some(caps) = pid_cloud_re.captures(key) {
                if let Some(raw_cloud) = plist_val_as_string(val) {
                    if let Some(norm) = normalize_uid_value(&raw_cloud) {
                        if norm.eq_ignore_ascii_case(uid) {
                            return Some(caps[1].to_string());
                        }
                    }
                }
            }
        }
    }
    None
}

pub fn inspect_plist(bytes: &[u8], file_name_hint: Option<&str>) -> Result<IosPlistSummary> {
    let (dict, format) = parse_plist_dict(bytes)?;

    let mut bundle_id_hint = file_name_hint
        .and_then(|n| {
            let base = n.rsplit('/').next().unwrap_or(n);
            base.strip_suffix(".plist").map(|s| s.to_string())
        })
        .filter(|s| s.contains('.'));

    if bundle_id_hint.is_none() {
        for (k, v) in dict.iter() {
            if k.starts_with("1371-1-tb-") {
                if let Some(s) = plist_val_as_string(v) {
                    if s.starts_with("com.ChillyRoom.DungeonShooter")
                        || s.starts_with("com.chillyroom.dungeonshooter")
                    {
                        bundle_id_hint = Some(s);
                        break;
                    }
                }
            }
        }
    }

    let config_branch = dict.get("LastConfigBranch").and_then(plist_val_as_string);
    let config_version = dict.get("LastConfigVersion").and_then(plist_val_as_string);

    // Detect active UID (same priority order as Android SoulKnightFormatSyncer)
    let mut legacy_uid: Option<String> = None;
    let mut player_id: Option<String> = None;

    for key in ["last_account_id", "last_chilly_uid", "cloudSaveId"] {
        if let Some(s) = dict.get(key).and_then(plist_val_as_string) {
            if let Some(u) = normalize_uid_value(&s) {
                legacy_uid = Some(u);
                break;
            }
        }
    }

    for (k, v) in dict.iter() {
        if k.to_ascii_lowercase().contains("sdkusercache") {
            if let Some(s) = plist_val_as_string(v) {
                if legacy_uid.is_none() {
                    legacy_uid = extract_uid_from_sdk_json(&s);
                }
                if player_id.is_none() {
                    player_id = extract_player_id_from_sdk_json(&s);
                }
            }
        }
    }

    if legacy_uid.is_none() {
        if let Some(raw_map) = dict.get("AccountSaveSettingsIds").and_then(plist_val_as_string) {
            if let Ok(JsonValue::Object(map)) = serde_json::from_str::<JsonValue>(&raw_map) {
                for (k, v) in map {
                    if let Some(u) = v.as_str().and_then(normalize_uid_value).or_else(|| normalize_uid_value(&k)) {
                        legacy_uid = Some(u);
                        break;
                    }
                }
            }
        }
    }

    let active_uid_hint = resolve_migrated_pid_account(&dict, legacy_uid.as_deref(), player_id.as_deref())
        .or(legacy_uid);

    // Collect all observed UIDs
    let uid_key_re = Regex::new(
        r"(?i)^(pid_[A-Za-z0-9]+_[0-9]+|[A-Za-z0-9-]+)_(?:c\d+_(?:unlock|level|skin\d+)|p\d+_unlock|gems|last_gems|cloudSaveId|last_play_time|last_play_version|first_active|has_item_data)$",
    )
    .unwrap();
    let uid_flag_re = Regex::new(
        r"(?i)^(?:OpenRijTest|OpenNewtonJsonTest|HasMovedData)_(pid_[A-Za-z0-9]+_[0-9]+|[A-Za-z0-9-]+)$",
    )
    .unwrap();

    let mut observed_set = BTreeSet::new();
    let mut enabled_uids = BTreeSet::new();
    let mut disabled_uids = BTreeSet::new();
    let mut global_rij_enabled = false;

    if let Some(ref active) = active_uid_hint {
        observed_set.insert(active.clone());
    }

    for (k, v) in dict.iter() {
        if let Some(caps) = uid_key_re.captures(k) {
            if let Some(u) = normalize_uid_value(&caps[1]) {
                observed_set.insert(u);
            }
        }
        if let Some(caps) = uid_flag_re.captures(k) {
            if let Some(u) = normalize_uid_value(&caps[1]) {
                observed_set.insert(u);
            }
        }
        if k.starts_with("OpenRijTest") || k.starts_with("OpenNewtonJsonTest") {
            let is_one = plist_val_as_i64(v) == Some(1);
            if is_one {
                global_rij_enabled = true;
            }
            if let Some((_, suffix)) = k.split_once('_') {
                if let Some(u) = normalize_uid_value(suffix) {
                    if is_one {
                        enabled_uids.insert(u);
                    } else {
                        disabled_uids.insert(u);
                    }
                }
            }
        }
    }

    let disabled_only: Vec<String> = disabled_uids
        .difference(&enabled_uids)
        .cloned()
        .collect();

    // Put active UID first in observed_uids
    let mut observed_uids = Vec::new();
    if let Some(ref active) = active_uid_hint {
        observed_uids.push(active.clone());
    }
    for u in observed_set {
        if !observed_uids.iter().any(|x| x.eq_ignore_ascii_case(&u)) {
            observed_uids.push(u);
        }
    }

    Ok(IosPlistSummary {
        format,
        total_keys: dict.len(),
        bundle_id_hint,
        config_branch,
        config_version,
        active_uid_hint,
        observed_uids,
        is_modern_rij_enabled: global_rij_enabled,
        modern_rij_enabled_uids: enabled_uids.into_iter().collect(),
        modern_rij_disabled_uids: disabled_only,
    })
}

fn resolve_exact_prefix(dict: &Dictionary, uid: &str) -> String {
    if uid.trim().is_empty() {
        return String::new();
    }
    let role_re = Regex::new(
        r"(?i)^((?:pid_[A-Za-z0-9]+_[0-9]+_|[A-Za-z0-9-]+_|LOCAL)?)c(\d+)_(?:unlock|skin\d+)$",
    )
    .unwrap();
    for key in dict.keys() {
        if let Some(caps) = role_re.captures(key) {
            let raw_prefix = &caps[1];
            if raw_prefix.trim_end_matches('_').eq_ignore_ascii_case(uid) {
                return raw_prefix.to_string();
            }
        }
    }
    format!("{uid}_")
}

fn set_plist_bool_as_unity_str(
    dict: &mut Dictionary,
    key: &str,
    val: bool,
    updated: &mut Vec<String>,
) {
    let target = match dict.get(key) {
        Some(PlistValue::Integer(_)) => PlistValue::Integer(Integer::from(if val { 1i64 } else { 0i64 })),
        Some(PlistValue::Boolean(_)) => PlistValue::Boolean(val),
        _ => PlistValue::String(if val { "True".into() } else { "False".into() }),
    };
    let changed = match dict.get(key) {
        Some(existing) => existing != &target,
        None => val, // only create when true (matches SoulKnightFormatSyncer)
    };
    if changed {
        dict.insert(key.to_string(), target);
        updated.push(key.to_string());
    }
}

fn set_plist_int(
    dict: &mut Dictionary,
    key: &str,
    val: i64,
    create_if_missing: bool,
    updated: &mut Vec<String>,
) {
    let target = PlistValue::Integer(Integer::from(val));
    match dict.get(key) {
        Some(existing) => {
            if existing != &target {
                dict.insert(key.to_string(), target);
                updated.push(key.to_string());
            }
        }
        None if create_if_missing => {
            dict.insert(key.to_string(), target);
            updated.push(key.to_string());
        }
        None => {}
    }
}

pub fn sync_game_data_to_plist(
    orig_plist_bytes: &[u8],
    game_before: Option<&JsonValue>,
    game_after: &JsonValue,
    uid: &str,
    opts: &PlistSyncOptions,
) -> Result<PlistSyncResult> {
    let (mut dict, format) = parse_plist_dict(orig_plist_bytes)?;
    let prefix = resolve_exact_prefix(&dict, uid);

    let after_obj = game_after
        .as_object()
        .ok_or_else(|| DmeditError::Ast("Nội dung game.data không phải JSON object".into()))?;
    let before_obj = game_before.and_then(|v| v.as_object());

    // Build exact 0-based index maps from game_after insertion order (preserve_order is enabled in serde_json!)
    let mut hero_index = BTreeMap::new();
    if let Some(hu) = after_obj.get("heroUnlock").and_then(|v| v.as_object()) {
        for (idx, hero_name) in hu.keys().enumerate() {
            hero_index.insert(hero_name.clone(), idx);
        }
    }
    let mut pet_index = BTreeMap::new();
    if let Some(pu) = after_obj.get("petUnlock").and_then(|v| v.as_object()) {
        for (idx, pet_name) in pu.keys().enumerate() {
            pet_index.insert(pet_name.clone(), idx);
        }
    }

    let has_hero_filter = !opts.selected_heroes.is_empty();
    let mut updated = Vec::new();

    // 1. Hero Unlocks: <prefix>c<idx>_unlock -> String "True"/"False"
    if opts.sync_heroes {
        if let Some(hu) = after_obj.get("heroUnlock").and_then(|v| v.as_object()) {
            let before_hu = before_obj.and_then(|b| b.get("heroUnlock")).and_then(|v| v.as_object());
            for (hero_name, val) in hu {
                if has_hero_filter && !opts.selected_heroes.contains(hero_name) {
                    continue;
                }
                if opts.changed_only && before_hu.and_then(|m| m.get(hero_name)) == Some(val) {
                    continue;
                }
                if let (Some(unlocked), Some(&cidx)) = (val.as_bool(), hero_index.get(hero_name)) {
                    let key = format!("{prefix}c{cidx}_unlock");
                    set_plist_bool_as_unity_str(&mut dict, &key, unlocked, &mut updated);
                }
            }
        }
    }

    // 2. Skin Unlocks: <prefix>c<idx>_skin<skinKey> -> Integer
    if opts.sync_skins {
        if let Some(sl) = after_obj.get("skinLock").and_then(|v| v.as_object()) {
            let before_sl = before_obj.and_then(|b| b.get("skinLock")).and_then(|v| v.as_object());
            for (hero_name, arr_val) in sl {
                if has_hero_filter && !opts.selected_heroes.contains(hero_name) {
                    continue;
                }
                let Some(&cidx) = hero_index.get(hero_name) else { continue };
                let Some(arr) = arr_val.as_array() else { continue };

                let mut prev_map = BTreeMap::new();
                if let Some(b_arr) = before_sl.and_then(|m| m.get(hero_name)).and_then(|v| v.as_array()) {
                    for entry in b_arr {
                        if let (Some(k), Some(v)) = (
                            entry.get("Key").and_then(|x| x.as_i64()),
                            entry.get("Value").and_then(|x| x.as_i64()),
                        ) {
                            prev_map.insert(k, v);
                        }
                    }
                }

                for entry in arr {
                    let Some(skin_key) = entry.get("Key").and_then(|x| x.as_i64()) else { continue };
                    let Some(skin_val) = entry.get("Value").and_then(|x| x.as_i64()) else { continue };
                    if (opts.changed_only || opts.skins_changed_only)
                        && prev_map.get(&skin_key) == Some(&skin_val)
                    {
                        continue;
                    }
                    let key = format!("{prefix}c{cidx}_skin{skin_key}");
                    set_plist_int(&mut dict, &key, skin_val, skin_val == 1, &mut updated);
                }
            }
        }
    }

    // 3. Hero Levels: <prefix>c<idx>_level -> Integer
    if opts.sync_hero_levels {
        if let Some(hl) = after_obj.get("heroLevel").and_then(|v| v.as_object()) {
            let before_hl = before_obj.and_then(|b| b.get("heroLevel")).and_then(|v| v.as_object());
            for (hero_name, val) in hl {
                if has_hero_filter && !opts.selected_heroes.contains(hero_name) {
                    continue;
                }
                if opts.changed_only && before_hl.and_then(|m| m.get(hero_name)) == Some(val) {
                    continue;
                }
                if let (Some(lvl), Some(&cidx)) = (val.as_i64(), hero_index.get(hero_name)) {
                    let key = format!("{prefix}c{cidx}_level");
                    set_plist_int(&mut dict, &key, lvl, lvl > 0, &mut updated);
                }
            }
        }
    }

    // 4. Hero Skills: <prefix>c_<HeroName>_skill_<skillKey>_unlock -> Integer (1/0)
    if opts.sync_skills {
        if let Some(hs) = after_obj.get("heroSkillUnlock").and_then(|v| v.as_object()) {
            let before_hs = before_obj.and_then(|b| b.get("heroSkillUnlock")).and_then(|v| v.as_object());
            for (hero_name, arr_val) in hs {
                if has_hero_filter && !opts.selected_heroes.contains(hero_name) {
                    continue;
                }
                let Some(arr) = arr_val.as_array() else { continue };
                let mut prev_map = BTreeMap::new();
                if let Some(b_arr) = before_hs.and_then(|m| m.get(hero_name)).and_then(|v| v.as_array()) {
                    for entry in b_arr {
                        if let (Some(k), Some(v)) = (
                            entry.get("Key").and_then(|x| x.as_i64()),
                            entry.get("Value").and_then(|x| x.as_bool()),
                        ) {
                            prev_map.insert(k, v);
                        }
                    }
                }
                for entry in arr {
                    let Some(skill_key) = entry.get("Key").and_then(|x| x.as_i64()) else { continue };
                    let Some(unlocked) = entry.get("Value").and_then(|x| x.as_bool()) else { continue };
                    if opts.changed_only && prev_map.get(&skill_key) == Some(&unlocked) {
                        continue;
                    }
                    let key = format!("{prefix}c_{hero_name}_skill_{skill_key}_unlock");
                    set_plist_int(
                        &mut dict,
                        &key,
                        if unlocked { 1 } else { 0 },
                        unlocked,
                        &mut updated,
                    );
                }
            }
        }
    }

    // 5. Pet Unlocks: <prefix>p<idx>_unlock -> String "True"/"False"
    if opts.sync_pets {
        if let Some(pu) = after_obj.get("petUnlock").and_then(|v| v.as_object()) {
            let before_pu = before_obj.and_then(|b| b.get("petUnlock")).and_then(|v| v.as_object());
            for (pet_name, val) in pu {
                if (opts.changed_only || opts.pets_changed_only)
                    && before_pu.and_then(|m| m.get(pet_name)) == Some(val)
                {
                    continue;
                }
                if let (Some(unlocked), Some(&pidx)) = (val.as_bool(), pet_index.get(pet_name)) {
                    let key = format!("{prefix}p{pidx}_unlock");
                    set_plist_bool_as_unity_str(&mut dict, &key, unlocked, &mut updated);
                }
            }
        }
    }

    // 6. Gems & Currency
    if opts.sync_gems {
        if let Some(gems) = after_obj.get("gems").and_then(|v| v.as_i64()) {
            let gems_changed = !opts.changed_only || before_obj.and_then(|b| b.get("gems")).and_then(|v| v.as_i64()) != Some(gems);
            if gems_changed {
                let gems_key = format!("{prefix}gems");
                let last_gems_key = format!("{prefix}last_gems");
                let var_gems_key = format!("{prefix}var_gems");
                let cum_gems_key = format!("{prefix}cumulative_gems");

                set_plist_int(&mut dict, &gems_key, gems, true, &mut updated);
                let last_gems = after_obj.get("lastGems").and_then(|v| v.as_i64()).unwrap_or(gems);
                set_plist_int(&mut dict, &last_gems_key, last_gems, true, &mut updated);
                set_plist_int(&mut dict, &var_gems_key, 0, false, &mut updated);

                let prev_cum = dict.get(&cum_gems_key).and_then(plist_val_as_i64).unwrap_or(0);
                let after_cum = after_obj.get("cumulativeGems").and_then(|v| v.as_i64()).unwrap_or(0);
                let total = prev_cum.max(after_cum).max(gems);
                set_plist_int(&mut dict, &cum_gems_key, total, total > 0, &mut updated);
            }
        }
    }

    // 7. Reborn Card
    if opts.sync_reborn_card {
        if let Some(rc) = after_obj.get("rebornCard").and_then(|v| v.as_bool()) {
            if !opts.changed_only || before_obj.and_then(|b| b.get("rebornCard")).and_then(|v| v.as_bool()) != Some(rc) {
                let key = format!("{prefix}reborn_card");
                set_plist_int(&mut dict, &key, if rc { 1 } else { 0 }, rc, &mut updated);
            }
        }
    }

    // 8. Room Objects
    if opts.sync_room_objects {
        if let Some(ro) = after_obj.get("roomObjectLevel").and_then(|v| v.as_object()) {
            let before_ro = before_obj.and_then(|b| b.get("roomObjectLevel")).and_then(|v| v.as_object());
            let room_map = [
                ("Chest", "furniture_chest"),
                ("Safe", "furniture_safe_level"),
                ("Book", "furniture_book_level"),
                ("Planet", "furniture_plant_level"),
                ("CatFood", "furniture_pet_food_level"),
            ];
            for (json_k, prefs_suffix) in room_map {
                if let Some(lvl) = ro.get(json_k).and_then(|v| v.as_i64()) {
                    if opts.changed_only && before_ro.and_then(|m| m.get(json_k)).and_then(|v| v.as_i64()) == Some(lvl) {
                        continue;
                    }
                    let key = format!("{prefix}{prefs_suffix}");
                    set_plist_int(&mut dict, &key, lvl, lvl > 0, &mut updated);
                }
            }
        }
    }

    // 9. Lobby & Mode Progression
    if opts.sync_modes {
        if let Some(tut) = after_obj.get("hasTutorial").and_then(|v| v.as_i64()) {
            if tut >= 1 && (!opts.changed_only || before_obj.and_then(|b| b.get("hasTutorial")).and_then(|v| v.as_i64()) != Some(tut)) {
                let tut_key = format!("{prefix}has_tutorial");
                let cur = dict.get(&tut_key).and_then(plist_val_as_i64).unwrap_or(0);
                if tut > cur {
                    set_plist_int(&mut dict, &tut_key, tut, true, &mut updated);
                }
                let fp_key = format!("{prefix}first_play");
                let cur_fp = dict.get(&fp_key).and_then(plist_val_as_i64).unwrap_or(0);
                if cur_fp < 1 {
                    set_plist_int(&mut dict, &fp_key, 1, true, &mut updated);
                }
            }
        }
        if let Some(fir) = after_obj.get("firstInRoom").and_then(|v| v.as_i64()) {
            if fir > 0 && (!opts.changed_only || before_obj.and_then(|b| b.get("firstInRoom")).and_then(|v| v.as_i64()) != Some(fir)) {
                let key = format!("{prefix}first_in_room");
                let cur = dict.get(&key).and_then(plist_val_as_i64).unwrap_or(0);
                if fir > cur {
                    set_plist_int(&mut dict, &key, fir, true, &mut updated);
                }
            }
        }
        if let Some(gt) = after_obj.get("totalIndex").and_then(|v| v.as_i64()) {
            if gt > 0 && (!opts.changed_only || before_obj.and_then(|b| b.get("totalIndex")).and_then(|v| v.as_i64()) != Some(gt)) {
                let key = format!("{prefix}game_times");
                let cur = dict.get(&key).and_then(plist_val_as_i64).unwrap_or(0);
                if gt > cur {
                    set_plist_int(&mut dict, &key, gt, true, &mut updated);
                }
            }
        }
    }

    let bytes = encode_plist_dict(&dict, format)?;
    Ok(PlistSyncResult {
        bytes,
        updated_keys_count: updated.len(),
        updated_keys: updated,
        synced_prefix: prefix,
        format,
    })
}

pub fn set_plist_int_flags(orig_plist_bytes: &[u8], flags: &BTreeMap<String, i64>) -> Result<Vec<u8>> {
    if flags.is_empty() {
        return Ok(orig_plist_bytes.to_vec());
    }
    let (mut dict, format) = parse_plist_dict(orig_plist_bytes)?;
    let mut updated = Vec::new();
    for (k, &v) in flags {
        set_plist_int(&mut dict, k, v, true, &mut updated);
    }
    encode_plist_dict(&dict, format)
}

pub fn is_sensitive_plist_key(key: &str) -> bool {
    let lower = key.to_ascii_lowercase();
    let sensitive_fragments = [
        "cloudsaveid",
        "sdksessioncache",
        "sdkusercache",
        "sdkstatecache",
        "usedaccounts",
        "frequentcheckcache",
        "_movedlocaldataids_",
        "accountsavesettingsids",
        "last_account_id",
        "last_chilly_uid",
        "locallast_pid",
        "lastlogin",
        "cachelastlogin",
        "lastgatewaysvr",
        "unity.cloud_userid",
        "unity.player_session",
        "1371-1-tb-",
        "thinking_data_",
        "tradplus_",
        "com.tp.",
        "tp.",
        "csj_",
        "kcsjsdk",
        "kabu",
        "unionenvironment",
        "com.facebook.",
        "bu_useragent",
        "ump_",
        "iabtcf_",
        "active_shop_task_cache",
        "receipt",
        "order",
        "token",
        "login",
        "session",
        "returnplayerdistro",
        "optionalalreadyguide",
        "optionalisnewplayer",
        "upload_save_count",
        "download_save_count",
        "account_enter_game_count",
        "account2",
    ];
    if sensitive_fragments.iter().any(|f| lower.contains(f)) {
        return true;
    }
    matches!(lower.as_str(), "pn" | "dn" | "account")
}

pub fn is_gameplay_plist_key(key: &str) -> bool {
    let re = Regex::new(
        r"(?i)^(?:(?:pid_[A-Za-z0-9]+_[0-9]+|[A-Za-z0-9-]+|LOCAL|SHARED)_)?(?:c\d+_(?:unlock|level|skin\d+)|p\d+_unlock|c_[A-Za-z0-9]+_skill_\d+_unlock|gems|last_gems|var_gems|cumulative_gems|reborn_card|furniture_[a-z_]+|has_tutorial|first_play|first_in_room|game_times|has_[a-z_]+_data)$",
    )
    .unwrap();
    re.is_match(key)
}

pub fn list_plist_entries(bytes: &[u8]) -> Result<Vec<PlistEntryView>> {
    let (dict, _) = parse_plist_dict(bytes)?;
    let mut entries = Vec::with_capacity(dict.len());
    for (key, val) in dict.iter() {
        let is_sensitive = is_sensitive_plist_key(key);
        let is_gameplay = !is_sensitive && is_gameplay_plist_key(key);
        let (value_type, display_value, editable) = match val {
            PlistValue::String(s) => ("string".into(), s.clone(), true),
            PlistValue::Integer(i) => (
                "integer".into(),
                i.as_signed()
                    .map(|n| n.to_string())
                    .or_else(|| i.as_unsigned().map(|n| n.to_string()))
                    .unwrap_or_default(),
                true,
            ),
            PlistValue::Boolean(b) => ("boolean".into(), b.to_string(), true),
            PlistValue::Real(r) => ("real".into(), r.to_string(), true),
            PlistValue::Data(d) => ("data".into(), format!("<{} bytes>", d.len()), false),
            PlistValue::Date(d) => ("date".into(), d.to_xml_format(), false),
            PlistValue::Array(a) => ("array".into(), format!("[{} items]", a.len()), false),
            PlistValue::Dictionary(m) => ("dict".into(), format!("{{{} keys}}", m.len()), false),
            _ => ("other".into(), String::new(), false),
        };
        entries.push(PlistEntryView {
            key: key.clone(),
            value_type,
            display_value,
            is_gameplay,
            is_sensitive,
            editable,
        });
    }
    entries.sort_by(|a, b| {
        b.is_gameplay
            .cmp(&a.is_gameplay)
            .then_with(|| a.is_sensitive.cmp(&b.is_sensitive))
            .then_with(|| a.key.cmp(&b.key))
    });
    Ok(entries)
}

pub fn patch_plist_single_key(
    orig_bytes: &[u8],
    key: &str,
    value_type: &str,
    new_value: &str,
) -> Result<Vec<u8>> {
    let (mut dict, format) = parse_plist_dict(orig_bytes)?;
    let val = match value_type {
        "integer" => {
            let n = new_value
                .trim()
                .parse::<i64>()
                .map_err(|_| DmeditError::Plist(format!("Giá trị số nguyên không hợp lệ cho '{key}': {new_value}")))?;
            PlistValue::Integer(Integer::from(n))
        }
        "boolean" => {
            let b = match new_value.trim().to_ascii_lowercase().as_str() {
                "true" | "1" => true,
                "false" | "0" => false,
                _ => return Err(DmeditError::Plist(format!("Giá trị boolean không hợp lệ cho '{key}': {new_value}"))),
            };
            PlistValue::Boolean(b)
        }
        "real" => {
            let f = new_value
                .trim()
                .parse::<f64>()
                .map_err(|_| DmeditError::Plist(format!("Giá trị số thực không hợp lệ cho '{key}': {new_value}")))?;
            PlistValue::Real(f)
        }
        _ => PlistValue::String(new_value.to_string()),
    };
    dict.insert(key.to_string(), val);
    encode_plist_dict(&dict, format)
}

/// Produces an anonymized `.plist` containing ONLY gameplay keys for the chosen UID
/// (renamed from `<uid>_*` to `SHARED_*`) plus safe non-sensitive version flags.
pub fn sanitize_plist_for_share(orig_bytes: &[u8], selected_uid: &str) -> Result<SanitizedPlistResult> {
    let (dict, format) = parse_plist_dict(orig_bytes)?;
    let src_prefix = if selected_uid.trim().is_empty() {
        String::new()
    } else {
        resolve_exact_prefix(&dict, selected_uid)
    };

    let mut clean = Dictionary::new();
    let mut removed_keys = Vec::new();
    let mut renamed_keys_count = 0usize;

    for (key, val) in dict.iter() {
        if is_sensitive_plist_key(key) {
            removed_keys.push(key.clone());
            continue;
        }
        if key == "LastConfigBranch" || key == "LastConfigVersion" {
            clean.insert(key.clone(), val.clone());
            continue;
        }
        if !src_prefix.is_empty() {
            if let Some(suffix) = key.strip_prefix(&src_prefix) {
                if !is_sensitive_plist_key(suffix) && is_gameplay_plist_key(suffix) {
                    clean.insert(format!("SHARED_{suffix}"), val.clone());
                    renamed_keys_count += 1;
                    continue;
                }
            }
            removed_keys.push(key.clone());
        } else if is_gameplay_plist_key(key) {
            clean.insert(format!("SHARED_{key}"), val.clone());
            renamed_keys_count += 1;
        } else {
            removed_keys.push(key.clone());
        }
    }

    let bytes = encode_plist_dict(&clean, format)?;
    Ok(SanitizedPlistResult {
        bytes,
        removed_keys,
        kept_keys_count: clean.len(),
        renamed_keys_count,
        format,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn make_sample_bplist() -> Vec<u8> {
        let mut dict = Dictionary::new();
        dict.insert("LastConfigBranch".into(), PlistValue::String("IOS".into()));
        dict.insert("LastConfigVersion".into(), PlistValue::String("8.9.0".into()));
        dict.insert("last_account_id".into(), PlistValue::String("100000001".into()));
        dict.insert("cloudSaveId".into(), PlistValue::String("IOS_100000001".into()));
        dict.insert("SdkSessionCacheV2#1".into(), PlistValue::String("{\"Token\":\"secret\"}".into()));
        dict.insert("100000001_c0_unlock".into(), PlistValue::String("True".into()));
        dict.insert("100000001_c1_unlock".into(), PlistValue::String("False".into()));
        dict.insert("100000001_c0_level".into(), PlistValue::Integer(0.into()));
        dict.insert("100000001_c0_skin1".into(), PlistValue::Integer(2000.into()));
        dict.insert("100000001_p0_unlock".into(), PlistValue::String("True".into()));
        dict.insert("100000001_p1_unlock".into(), PlistValue::String("False".into()));
        dict.insert("100000001_last_gems".into(), PlistValue::Integer(0.into()));
        encode_plist_dict(&dict, PlistFormat::Binary).unwrap()
    }

    #[test]
    fn inspects_and_syncs_bplist_preserving_unity_types_and_sdk_keys() {
        let raw = make_sample_bplist();
        assert!(raw.starts_with(b"bplist00"));

        let summary = inspect_plist(&raw, Some("com.ChillyRoom.DungeonShooter.plist")).unwrap();
        assert_eq!(summary.format, PlistFormat::Binary);
        assert_eq!(summary.bundle_id_hint.as_deref(), Some("com.ChillyRoom.DungeonShooter"));
        assert_eq!(summary.config_version.as_deref(), Some("8.9.0"));
        assert_eq!(summary.active_uid_hint.as_deref(), Some("100000001"));

        let before = serde_json::json!({
            "heroUnlock": {"Knight": true, "Ranger": false},
            "heroLevel": {"Knight": 0, "Ranger": 0},
            "skinLock": {"Knight": [{"Key": 1, "Value": 2000}]},
            "heroSkillUnlock": {"Knight": [{"Key": 1, "Value": false}]},
            "petUnlock": {"Cat": true, "MuscleReindeer": false},
            "gems": 0, "lastGems": 0, "cumulativeGems": 0,
            "rebornCard": false,
            "roomObjectLevel": {"Chest": 0},
            "hasTutorial": 0, "firstInRoom": 0, "totalIndex": 0
        });
        let after = serde_json::json!({
            "heroUnlock": {"Knight": true, "Ranger": true},
            "heroLevel": {"Knight": 7, "Ranger": 7},
            "skinLock": {"Knight": [{"Key": 1, "Value": 1}]},
            "heroSkillUnlock": {"Knight": [{"Key": 1, "Value": true}]},
            "petUnlock": {"Cat": true, "MuscleReindeer": false},
            "gems": 500000, "lastGems": 500000, "cumulativeGems": 500000,
            "rebornCard": true,
            "roomObjectLevel": {"Chest": 5},
            "hasTutorial": 1, "firstInRoom": 20, "totalIndex": 15
        });

        let opts = PlistSyncOptions {
            sync_heroes: true,
            sync_hero_levels: true,
            sync_skins: true,
            sync_skills: true,
            sync_pets: true,
            sync_reborn_card: true,
            sync_room_objects: true,
            sync_gems: true,
            sync_modes: true,
            selected_heroes: HashSet::new(),
            skins_changed_only: true,
            pets_changed_only: true,
            changed_only: false,
        };

        let res = sync_game_data_to_plist(&raw, Some(&before), &after, "100000001", &opts).unwrap();
        assert!(res.bytes.starts_with(b"bplist00"));
        let (patched, fmt) = parse_plist_dict(&res.bytes).unwrap();
        assert_eq!(fmt, PlistFormat::Binary);
        // Unity types preserved!
        assert_eq!(patched.get("100000001_c1_unlock"), Some(&PlistValue::String("True".into())));
        assert_eq!(patched.get("100000001_p1_unlock"), Some(&PlistValue::String("False".into())));
        assert_eq!(patched.get("100000001_c0_level"), Some(&PlistValue::Integer(7.into())));
        assert_eq!(patched.get("100000001_c0_skin1"), Some(&PlistValue::Integer(1.into())));
        assert_eq!(patched.get("100000001_c_Knight_skill_1_unlock"), Some(&PlistValue::Integer(1.into())));
        assert_eq!(patched.get("100000001_gems"), Some(&PlistValue::Integer(500000.into())));
        assert_eq!(patched.get("100000001_last_gems"), Some(&PlistValue::Integer(500000.into())));
        assert_eq!(patched.get("100000001_reborn_card"), Some(&PlistValue::Integer(1.into())));
        assert_eq!(patched.get("100000001_furniture_chest"), Some(&PlistValue::Integer(5.into())));
        // Untouched SDK key preserved verbatim
        assert_eq!(
            patched.get("SdkSessionCacheV2#1"),
            Some(&PlistValue::String("{\"Token\":\"secret\"}".into()))
        );

        // Sanitize for share strips secret keys & renames prefix to SHARED_
        let shared = sanitize_plist_for_share(&res.bytes, "100000001").unwrap();
        let (clean, _) = parse_plist_dict(&shared.bytes).unwrap();
        assert!(clean.get("SdkSessionCacheV2#1").is_none());
        assert!(clean.get("cloudSaveId").is_none());
        assert_eq!(clean.get("SHARED_c1_unlock"), Some(&PlistValue::String("True".into())));
        assert_eq!(clean.get("SHARED_gems"), Some(&PlistValue::Integer(500000.into())));
    }
}
