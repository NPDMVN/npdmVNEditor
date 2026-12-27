use dmedit_core::ios_patch::{
    apply_ios_patch, export_shared_ios_archive, inspect_ios_workspace,
    inspect_workspace_plist_entries, load_workspace_from_loose_files, load_workspace_from_zip,
    pack_workspace_zip, patch_workspace_plist_key_and_pack, preview_ios_patch,
    read_entry_decrypted_text, write_entry_encrypted_and_pack, IosQuickModPlan, LoadedIosWorkspace,
    LooseFileInput,
};
use dmedit_core::model::GameProfile;
use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};
use wasm_bindgen::prelude::*;

fn js_err(msg: impl ToString) -> JsValue {
    JsValue::from_str(&msg.to_string())
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct LooseSliceMeta {
    path: String,
    offset: usize,
    length: usize,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct SharedExportMeta {
    output_file_name: String,
    included_files: Vec<String>,
    removed_plist_keys_count: usize,
    removed_plist_keys_sample: Vec<String>,
    stripped_json_keys_count: usize,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct WriteEntryResponse {
    synced_plist_keys: usize,
}

#[wasm_bindgen]
pub fn core_banner() -> String {
    dmedit_core::core_banner()
}

#[wasm_bindgen]
pub struct IosSession {
    original_ws: LoadedIosWorkspace,
    working_ws: LoadedIosWorkspace,
    profile: GameProfile,
    presets: Map<String, Value>,
    last_shared_bytes: Vec<u8>,
    last_applied_bytes: Vec<u8>,
}

fn parse_profile_and_presets(
    profile_json: &str,
    preset_json: &str,
) -> Result<(GameProfile, Map<String, Value>), JsValue> {
    let profile: GameProfile =
        serde_json::from_str(profile_json).map_err(|e| js_err(format!("profile.json lỗi: {e}")))?;
    let presets_val: Value =
        serde_json::from_str(preset_json).map_err(|e| js_err(format!("preset JSON lỗi: {e}")))?;
    let presets = presets_val
        .as_object()
        .cloned()
        .ok_or_else(|| js_err("Preset JSON không phải đối tượng gốc"))?;
    Ok((profile, presets))
}

#[wasm_bindgen]
impl IosSession {
    #[wasm_bindgen(constructor)]
    pub fn from_archive(
        bytes: &[u8],
        file_name: &str,
        profile_json: &str,
        preset_json: &str,
    ) -> Result<IosSession, JsValue> {
        let (profile, presets) = parse_profile_and_presets(profile_json, preset_json)?;
        let ws = load_workspace_from_zip(bytes, file_name).map_err(js_err)?;
        Ok(IosSession {
            original_ws: ws.clone(),
            working_ws: ws,
            profile,
            presets,
            last_shared_bytes: Vec::new(),
            last_applied_bytes: Vec::new(),
        })
    }

    pub fn from_loose_files(
        slices_json: &str,
        flat_bytes: &[u8],
        profile_json: &str,
        preset_json: &str,
    ) -> Result<IosSession, JsValue> {
        let (profile, presets) = parse_profile_and_presets(profile_json, preset_json)?;
        let metas: Vec<LooseSliceMeta> =
            serde_json::from_str(slices_json).map_err(|e| js_err(format!("Meta tệp rời lỗi: {e}")))?;
        let mut files = Vec::with_capacity(metas.len());
        for m in metas {
            let end = m
                .offset
                .checked_add(m.length)
                .ok_or_else(|| js_err("Tràn chỉ số tệp rời"))?;
            if end > flat_bytes.len() {
                return Err(js_err("Độ dài bộ đệm tệp rời không khớp"));
            }
            files.push(LooseFileInput {
                path: m.path,
                bytes: flat_bytes[m.offset..end].to_vec(),
            });
        }
        let ws = load_workspace_from_loose_files(files).map_err(js_err)?;
        Ok(IosSession {
            original_ws: ws.clone(),
            working_ws: ws,
            profile,
            presets,
            last_shared_bytes: Vec::new(),
            last_applied_bytes: Vec::new(),
        })
    }

    pub fn inspect(&self, forced_uid: Option<String>) -> Result<String, JsValue> {
        let res = inspect_ios_workspace(&self.working_ws, &self.profile, forced_uid.as_deref())
            .map_err(js_err)?;
        serde_json::to_string(&res).map_err(js_err)
    }

    pub fn preview_patch(&self, plan_json: &str) -> Result<String, JsValue> {
        let plan: IosQuickModPlan =
            serde_json::from_str(plan_json).map_err(|e| js_err(format!("Cấu hình Sửa nhanh lỗi: {e}")))?;
        let preview = preview_ios_patch(&self.working_ws, &self.profile, &self.presets, &plan)
            .map_err(js_err)?;
        serde_json::to_string(&preview).map_err(js_err)
    }

    pub fn apply_patch(&mut self, plan_json: &str) -> Result<String, JsValue> {
        let plan: IosQuickModPlan =
            serde_json::from_str(plan_json).map_err(|e| js_err(format!("Cấu hình Sửa nhanh lỗi: {e}")))?;
        let applied = apply_ios_patch(&self.working_ws, &self.profile, &self.presets, &plan)
            .map_err(js_err)?;
        self.last_applied_bytes = applied.archive_bytes.clone();
        // Reload working_ws from verified archive so advanced inspector reflects applied changes
        self.working_ws =
            load_workspace_from_zip(&applied.archive_bytes, &applied.preview.output_file_name)
                .map_err(js_err)?;
        serde_json::to_string(&applied.preview).map_err(js_err)
    }

    pub fn take_last_applied_bytes(&self) -> Vec<u8> {
        self.last_applied_bytes.clone()
    }

    pub fn read_entry_json(&self, path: &str) -> Result<String, JsValue> {
        read_entry_decrypted_text(&self.working_ws, &self.profile, path).map_err(js_err)
    }

    pub fn write_entry_json(
        &mut self,
        path: &str,
        new_json: &str,
        uid: &str,
    ) -> Result<String, JsValue> {
        let (packed, synced_plist_keys) = write_entry_encrypted_and_pack(
            &self.working_ws,
            &self.profile,
            path,
            new_json,
            uid,
        )
        .map_err(js_err)?;
        self.last_applied_bytes = packed.clone();
        self.working_ws =
            load_workspace_from_zip(&packed, &self.working_ws.original_file_name).map_err(js_err)?;
        serde_json::to_string(&WriteEntryResponse { synced_plist_keys }).map_err(js_err)
    }

    pub fn list_plist_entries(&self) -> Result<String, JsValue> {
        let entries = inspect_workspace_plist_entries(&self.working_ws).map_err(js_err)?;
        serde_json::to_string(&entries).map_err(js_err)
    }

    pub fn patch_plist_key(
        &mut self,
        key: &str,
        value_type: &str,
        new_value: &str,
    ) -> Result<(), JsValue> {
        let packed =
            patch_workspace_plist_key_and_pack(&self.working_ws, key, value_type, new_value)
                .map_err(js_err)?;
        self.last_applied_bytes = packed.clone();
        self.working_ws =
            load_workspace_from_zip(&packed, &self.working_ws.original_file_name).map_err(js_err)?;
        Ok(())
    }

    pub fn export_working_archive(&mut self) -> Result<Vec<u8>, JsValue> {
        if !self.last_applied_bytes.is_empty() {
            return Ok(self.last_applied_bytes.clone());
        }
        pack_workspace_zip(&self.working_ws.entries).map_err(js_err)
    }

    pub fn reset_to_original(&mut self) {
        self.working_ws = self.original_ws.clone();
        self.last_applied_bytes.clear();
    }

    pub fn prepare_shared_export(&mut self, selected_uid: &str) -> Result<String, JsValue> {
        let res = export_shared_ios_archive(&self.working_ws, &self.profile, selected_uid)
            .map_err(js_err)?;
        self.last_shared_bytes = res.archive_bytes;
        let meta = SharedExportMeta {
            output_file_name: res.output_file_name,
            included_files: res.included_files,
            removed_plist_keys_count: res.removed_plist_keys_count,
            removed_plist_keys_sample: res.removed_plist_keys_sample,
            stripped_json_keys_count: res.stripped_json_keys_count,
        };
        serde_json::to_string(&meta).map_err(js_err)
    }

    pub fn take_last_shared_bytes(&self) -> Vec<u8> {
        self.last_shared_bytes.clone()
    }
}
