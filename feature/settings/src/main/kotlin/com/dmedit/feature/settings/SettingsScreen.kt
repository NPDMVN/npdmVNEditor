package com.dmedit.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.dmedit.core.shell.editorVersion
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dmedit.core.shell.AppLanguage
import com.dmedit.core.shell.AppLocaleHolder
import com.dmedit.core.shell.bi

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lang by AppLocaleHolder.language.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val version = remember(context) { context.editorVersion() }
    var customToyboxInput by remember(state.settings.customToyboxCommand) {
        mutableStateOf(state.settings.customToyboxCommand)
    }
    var showLogDialog by remember { mutableStateOf(false) }

    val presetPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importSoulKnightPresetJson)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(bi("Cài đặt", "Settings", lang), style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(vertical = 6.dp))

        state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.statusMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Language, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(bi("Ngôn ngữ", "Language", lang), style = MaterialTheme.typography.titleSmall)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppLanguage.entries.forEach { option ->
                        FilterChip(
                            selected = lang == option,
                            onClick = { viewModel.setLanguage(option) },
                            label = { Text(option.nativeName) }
                        )
                    }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(bi("Giao diện", "Appearance", lang), style = MaterialTheme.typography.titleSmall)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = state.settings.darkThemeMode == "system",
                        onClick = { viewModel.setDarkThemeMode("system") },
                        leadingIcon = { Icon(Icons.Default.BrightnessAuto, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(bi("Theo hệ thống", "System", lang)) }
                    )
                    FilterChip(
                        selected = state.settings.darkThemeMode == "light",
                        onClick = { viewModel.setDarkThemeMode("light") },
                        leadingIcon = { Icon(Icons.Default.LightMode, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(bi("Sáng", "Light", lang)) }
                    )
                    FilterChip(
                        selected = state.settings.darkThemeMode == "dark",
                        onClick = { viewModel.setDarkThemeMode("dark") },
                        leadingIcon = { Icon(Icons.Default.DarkMode, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text(bi("Tối", "Dark", lang)) }
                    )
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        bi("Thiết bị và quyền Root", "Device and root access", lang),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.refreshDiagnostics() }) {
                        Icon(Icons.Default.Refresh, contentDescription = bi("Kiểm tra lại", "Refresh", lang))
                    }
                }
                val info = state.rootInfo
                DiagnosticRow("Root", if (info.hasRoot) bi("Đã cấp", "Granted", lang) + " · ${info.suVariant}"
                    else bi("Chưa cấp", "Not granted", lang))
                DiagnosticRow(bi("Thiết bị", "Device", lang), "${info.emulatorType.displayName} · Android ${info.androidRelease} (API ${info.androidApi})")
                DiagnosticRow(bi("Ứng dụng", "App", lang), "npdmVNEditor v$version")
                val gameVerText = state.installedGameVersion?.let {
                    "Soul Knight ${it.summaryLabel(lang)}"
                } ?: "Soul Knight ${state.supportedGameVersion}"
                DiagnosticRow(bi("Trò chơi", "Game", lang), gameVerText)
                DiagnosticRow(bi("Tác giả", "Author", lang), "Nguyễn Phan Đức Mạnh")
                var details by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                TextButton(onClick = { details = !details }) {
                    Text(if (details) bi("Thu gọn", "Show less", lang)
                        else bi("Thông tin kỹ thuật", "Technical details", lang))
                }
                if (details) {
                    HorizontalDivider()
                    DiagnosticRow(bi("Gói Soul Knight", "Soul Knight package", lang),
                        state.activePackage ?: bi("Chưa phát hiện", "Not detected", lang))
                    DiagnosticRow(bi("Lõi xử lý", "Native core", lang), state.rustCoreBanner.toString())
                    DiagnosticRow(bi("Kiến trúc", "Architecture", lang), info.kernelArch.toString())
                    DiagnosticRow("Toybox", info.toyboxSource.toString())
                    DiagnosticRow("User ID", info.activeUserId.toString())
                    DiagnosticRow(bi("Thư mục chung", "Shared folder", lang), info.sharedFolderPath ?: "—")
                    Text(info.diagnosticMessage, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(bi("An toàn khi chỉnh sửa", "Safety & Editor Preferences", lang), style = MaterialTheme.typography.titleSmall)
                SettingSwitchRow(
                    bi("Chỉ hiển thị tệp game", "Filter game save files only", lang),
                    state.settings.filterGameFiles,
                    viewModel::toggleFilterFiles
                )
                SettingSwitchRow(
                    bi("Dừng game trước khi ghi tệp", "Auto force-stop game before writing", lang),
                    state.settings.forceStopGameBeforeWrite,
                    viewModel::toggleForceStop
                )
                SettingSwitchRow(
                    bi("Tạo bản hoàn tác trước khi lưu", "Auto create rollback snapshot before save", lang),
                    state.settings.autoBackupBeforeSave,
                    viewModel::toggleAutoBackup
                )
                SettingSwitchRow(
                    bi("Xem thay đổi trước khi lưu", "Show Diff summary before saving", lang),
                    state.settings.showDiffBeforeSave,
                    viewModel::toggleShowDiff
                )
            }
        }

        // 3. Toybox Override
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(bi("Cấu hình Toybox / Busybox", "Toybox / Busybox Override", lang), style = MaterialTheme.typography.titleSmall)
                SettingSwitchRow(
                    label = bi("Dùng lệnh Toybox/Busybox tùy chỉnh", "Use custom Toybox/Busybox binary", lang),
                    checked = state.settings.useCustomToybox,
                    onCheckedChange = { viewModel.updateCustomToybox(it, customToyboxInput) }
                )
                if (state.settings.useCustomToybox) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = customToyboxInput,
                            onValueChange = { customToyboxInput = it },
                            singleLine = true,
                            label = { Text(bi("VD: /system/bin/toybox hoặc busybox", "e.g. /system/bin/toybox or busybox", lang)) },
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { viewModel.updateCustomToybox(true, customToyboxInput) }) {
                            Text(bi("Áp dụng", "Apply", lang))
                        }
                    }
                }
            }
        }

        // 4.5 Dynamic Soul Knight Preset Updater (Amber-Orange Accent)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    bi("Cập nhật Preset Soul Knight (không cần build lại APK)", "Soul Knight Preset Updater (no APK rebuild needed)", lang),
                    style = MaterialTheme.typography.titleSmall
                )
                val pInfo = state.presetOverrideInfo
                Text(
                    text = presetSummary(pInfo, lang, state.supportedGameVersion),
                    style = MaterialTheme.typography.bodySmall
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = viewModel::extractPresetsFromLiveSoulKnightSave,
                        enabled = !state.isBusyPreset && state.rootInfo.hasRoot
                    ) {
                        Text(bi("Quét Save máy → Cập nhật Preset", "Scan Live Save → Update Preset", lang))
                    }
                    OutlinedButton(
                        onClick = { presetPicker.launch(arrayOf("application/json", "*/*")) },
                        enabled = !state.isBusyPreset
                    ) {
                        Text(bi("Nhập tệp Preset JSON", "Import Preset JSON", lang))
                    }
                    if (pInfo.canUndoPrevious) {
                        OutlinedButton(
                            onClick = viewModel::undoLastPresetOverride,
                            enabled = !state.isBusyPreset
                        ) {
                            Text(bi("Quay lại bộ trước", "Undo Last", lang))
                        }
                    }
                    if (pInfo.hasOverride) {
                        OutlinedButton(
                            onClick = viewModel::resetSoulKnightPresetOverride,
                            enabled = !state.isBusyPreset
                        ) {
                            Text(bi("Khôi phục mặc định", "Reset Default", lang))
                        }
                    }
                }
            }
        }

        // 5. Crash Logs
        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(bi("Nhật ký lỗi (Crash Log)", "Crash Logs", lang), style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = if (state.latestCrashLog != null) {
                            bi("Có tệp latest.log", "latest.log available", lang)
                        } else {
                            bi("Chưa ghi nhận lỗi crash nào.", "No crashes recorded.", lang)
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedButton(
                    onClick = { showLogDialog = true },
                    enabled = state.latestCrashLog != null
                ) {
                    Icon(Icons.Default.BugReport, contentDescription = null)
                    Text(bi(" Xem Log", " View Log", lang))
                }
            }
        }

        // 6. Security Commitment & Legal Disclaimer
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(
                        bi("Cam kết an toàn & Miễn trừ trách nhiệm", "Security Commitment & Disclaimer", lang),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text(
                        bi("Cam kết từ tác giả:", "Author Commitment:", lang),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                Text(
                    bi(
                        "• Phần mềm sạch 100%, KHÔNG chứa mã độc, virus, phần mềm gián điệp hay quảng cáo.\n" +
                            "• Chạy hoàn toàn offline trên máy — KHÔNG thu thập hay gửi dữ liệu cá nhân ra ngoài.\n" +
                            "• Quyền Root chỉ dùng để chỉnh sửa save game khi bạn bấm nút xác nhận.",
                        "• 100% clean — NO malware, viruses, spyware, or ads.\n" +
                            "• Runs completely offline — collects or transmits ZERO personal data.\n" +
                            "• Root permission is only used to modify game saves when you explicitly tap an action.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                    Text(
                        bi("Lưu ý an toàn nhanh:", "Quick Safety Tips:", lang),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                Text(
                    bi(
                        "• Luôn sửa qua tab 'Sửa Nhanh' (tự khóa đúng UID) — tránh sửa các file báo đỏ 'DATA MẶC ĐỊNH'.\n" +
                            "• Không nên sửa Cá khô (Fish Chips) và luôn giữ bản sao lưu .skdb trước khi tải lên Cloud.",
                        "• Always edit via 'Quick Mod' (strict UID lock) — avoid red-flagged 'DEFAULT DATA' files.\n" +
                            "• Avoid modifying Fish Chips and always keep a .skdb backup before Cloud upload.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Gavel, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                    Text(
                        bi("Miễn trừ trách nhiệm:", "Disclaimer:", lang),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    bi(
                        "• Tác giả (Nguyễn Phan Đức Mạnh) KHÔNG chịu bất kỳ trách nhiệm nào nếu người dùng sử dụng phần mềm dẫn đến bị khóa/ban tài khoản, mất dữ liệu hoặc sự cố từ nhà phát hành game.\n" +
                            "• Người dùng tự chịu hoàn toàn trách nhiệm khi sử dụng. Phần mềm không liên kết với ChillyRoom.",
                        "• The author (Nguyễn Phan Đức Mạnh) assumes NO responsibility for any account ban, data loss, or issues caused by using this software.\n" +
                            "• Use at your own risk. This tool is independent and not affiliated with ChillyRoom.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Description, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text(
                        bi("Giấy phép PolyForm Noncommercial 1.0.0 (Ghi công — Phi thương mại):", "PolyForm Noncommercial 1.0.0 License:", lang),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    bi(
                        "• © 2026 Nguyễn Phan Đức Mạnh — Được phép sửa đổi/build lại với điều kiện giữ nguyên ghi công tác giả gốc (LICENSE & NOTICE) và KHÔNG sử dụng cho mục đích thương mại (cấm bán lại, cấm chèn quảng cáo kiếm tiền).\n" +
                            "• Tác giả không chịu trách nhiệm với các bản APK bị bên thứ ba chỉnh sửa/đóng gói lại (repack).",
                        "• © 2026 Nguyễn Phan Đức Mạnh — Reuse & modifications permitted only with original author attribution (LICENSE & NOTICE) and strictly for NON-COMMERCIAL use.\n" +
                            "• Original author is not responsible for third-party modified/repacked APK builds.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                HorizontalDivider()
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = { runCatching { uriHandler.openUri("https://www.youtube.com/@2ndofSeptember") } }
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                        Text(" YouTube: @2ndofSeptember")
                    }
                    OutlinedButton(
                        onClick = { runCatching { uriHandler.openUri("https://github.com/NPDMVN/npdmVNEditor") } }
                    ) {
                        Text("GitHub: NPDMVN/npdmVNEditor")
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }

    state.pendingPresetImport?.let { preview ->
        AlertDialog(
            onDismissRequest = viewModel::dismissPresetImportPreview,
            title = { Text(bi("Xem trước gộp Preset JSON", "Review Preset JSON Import", lang)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        bi(
                            "Nhóm hợp lệ: ${preview.validGroups} · Mục mới: ${preview.addedEntries} · Đã có sẵn: ${preview.duplicateEntries} · Bỏ qua: ${preview.skippedEntries}",
                            "Valid groups: ${preview.validGroups} · New entries: ${preview.addedEntries} · Existing: ${preview.duplicateEntries} · Skipped: ${preview.skippedEntries}",
                            lang
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        bi(
                            "Bộ mở rộng cũ (nếu có) sẽ được lưu dự phòng để quay lại bất cứ lúc nào.",
                            "Your previous extension pack (if any) will be kept so you can undo anytime.",
                            lang
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (preview.warnings.isNotEmpty()) {
                        HorizontalDivider()
                        preview.warnings.take(10).forEach { w ->
                            Text("• $w", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                        }
                        if (preview.warnings.size > 10) {
                            Text(
                                bi("… và ${preview.warnings.size - 10} cảnh báo khác.", "… and ${preview.warnings.size - 10} more warning(s).", lang),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = viewModel::confirmPresetImport) {
                    Text(bi("Gộp vào Preset", "Merge Preset", lang))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissPresetImportPreview) {
                    Text(bi("Hủy", "Cancel", lang))
                }
            }
        )
    }

    if (showLogDialog) {
        AlertDialog(
            onDismissRequest = { showLogDialog = false },
            title = { Text("latest.log") },
            text = {
                Text(
                    text = state.latestCrashLog.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                TextButton(onClick = { showLogDialog = false }) { Text(bi("Đóng", "Close", lang)) }
            }
        )
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(.36f), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(.64f), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
