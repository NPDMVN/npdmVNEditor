package com.dmedit.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.PaddingValues
import com.dmedit.core.shell.PendingSave
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SubdirectoryArrowRight
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dmedit.core.shell.AppLanguage
import com.dmedit.core.shell.AppLocaleHolder
import com.dmedit.core.shell.readOnlyReason
import com.dmedit.core.shell.HealthSeverity
import com.dmedit.core.shell.HeroOption
import com.dmedit.core.shell.PresetCounts
import com.dmedit.core.shell.QuickPreview
import com.dmedit.core.shell.QuickModPlan
import com.dmedit.core.shell.QuickModTargets
import com.dmedit.core.shell.QuickRollbackSession
import com.dmedit.core.shell.QuickModScanResult
import com.dmedit.core.shell.latestFor
import com.dmedit.core.shell.SaveHealthReport
import com.dmedit.core.shell.SoulKnightQuickPatchEngine
import com.dmedit.core.shell.bi
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickModScreen(
    isWideScreen: Boolean,
    viewModel: QuickModViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pending by viewModel.pendingSaves.collectAsStateWithLifecycle()
    val lang by AppLocaleHolder.language.collectAsStateWithLifecycle()
    val plan = state.plan
    val scan = state.scan
    val busy = state.isApplying || state.isBusyTool
    val blocked = pending.any { it.packageName == scan.packageName }

    var showGuideDialog by remember { mutableStateOf(false) }
    var showHeroPickerDialog by remember { mutableStateOf(false) }
    val latest = state.rollbackHistory.latestFor(scan)
    val canRollback = scan.installedGameVersion?.canWrite == true && !blocked && !busy && !state.isScanning && latest?.missingCount == 0
    var showCloneUidDialog by remember { mutableStateOf(false) }


    val config = LocalConfiguration.current
    var showStatus by rememberSaveable { mutableStateOf(false) }
    val systemDark = isSystemInDarkTheme()
    val isCurrentlyDark = when (state.darkThemeMode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }

    val wide = isWideScreen && config.screenWidthDp >= 730 && config.fontScale <= 1.4f
    val colors = MaterialTheme.colorScheme
    val active = scan.hasRoot && scan.packageName.isNotBlank()
    val readOnly = scan.installedGameVersion?.canWrite != true
    val working = busy || state.isScanning
    val overview: LazyListScope.() -> Unit = {
        item("overview", "overview") {
            QuickOverview(state, pending, lang, viewModel, { showStatus = true }, { showCloneUidDialog = true })
        }
    }
    val options = QuickOptions(state, lang, viewModel, { showHeroPickerDialog = true }, { showGuideDialog = true })
    val scroll = rememberLazyListState()
    val optionsScroll = rememberLazyListState()
    var lastNotice by rememberSaveable { mutableStateOf<String?>(null) }
    val notice = state.errorMessage ?: state.statusMessage ?: pending.firstOrNull()?.packageName
    LaunchedEffect(notice) {
        if (notice != null && lastNotice != notice) scroll.animateScrollToItem(0)
        lastNotice = notice
    }
    Column(Modifier.fillMaxSize().background(colors.background)) {
        EditorHeader(lang, isCurrentlyDark, viewModel::toggleLanguage,
            { viewModel.toggleDarkTheme(isCurrentlyDark) }, { showGuideDialog = true })
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
        val gaps = Arrangement.spacedBy(12.dp)
        if (wide) {
            Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                LazyColumn(Modifier.weight(1f), state = scroll, contentPadding = PaddingValues(bottom = 20.dp),
                    verticalArrangement = gaps, content = overview)
                LazyColumn(Modifier.weight(1.1f), state = optionsScroll, contentPadding = PaddingValues(bottom = 20.dp),
                    verticalArrangement = gaps, content = options)
            }
        } else {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = scroll,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp), verticalArrangement = gaps) {
                overview()
                options()
            }
        }
        ReviewBar(plan, lang, working, active && !working && !blocked && !readOnly && plan.selectedCount > 0 && !plan.hasMissingCurrency, canRollback,
            onToggleBackup = { checked -> viewModel.updatePlan { it.copy(autoCreateSkdbBackup = checked) } },
            onUndo = { viewModel.requestRollback(latest) }, onReview = viewModel::reviewSelected)
    }
    if (showStatus) {
        AlertDialog(
            onDismissRequest = { showStatus = false },
            title = { Text(bi("Trạng thái game", "Game status", lang)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (active) {
                        Text(scan.packageName, fontWeight = FontWeight.SemiBold)
                        scan.installedGameVersion?.let { ver ->
                            Text(
                                bi("Phiên bản cài đặt: ", "Installed version: ", lang) + ver.summaryLabel(lang),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (!ver.canWrite)
                                    colors.error else colors.onSurfaceVariant
                            )
                        }
                        Text(if (scan.preferModernFormat) bi("Định dạng mới", "Modern format", lang)
                            else bi("Định dạng cũ", "Classic format", lang))
                        Text(bi("Tệp đã quét", "Scanned files", lang), style = MaterialTheme.typography.titleSmall)
                        DetectedFilesStrip(scan.targets, lang)
                    } else {
                        Text(if (!scan.hasRoot) bi("Cần quyền Root để đọc và ghi dữ liệu game. Trên LDPlayer, bật quyền Root trong Cài đặt, khởi động lại giả lập rồi quét lại.",
                            "Root access is needed to read and write game data. On LDPlayer, enable root in Settings, restart the emulator and rescan.", lang)
                            else bi("Kiểm tra gói game trong Cài đặt rồi quét lại.", "Check the game package in Settings and rescan.", lang))
                        if (scan.rootMessage.isNotBlank()) Text(scan.rootMessage, style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showStatus = false }) { Text(bi("Đóng", "Close", lang)) } }
        )
    }

    state.preview?.let { preview ->
        SavePreviewDialog(preview, lang, !readOnly && !busy && !blocked && !state.isScanning,
            viewModel::confirmPreview, viewModel::dismissPreview)
    }

    if (showGuideDialog) {
        SoulKnightNotesDialog(
            selectedUid = scan.selectedUid,
            lang = lang,
            onDismiss = { showGuideDialog = false }
        )
    }

    state.healthReport?.let { report ->
        SaveHealthDialog(
            report = report,
            isBusy = busy || readOnly,
            lang = lang,
            onRepair = viewModel::repairHealthIssues,
            onDismiss = viewModel::dismissHealthReport
        )
    }

    if (showHeroPickerDialog) {
        HeroPickerDialog(
            heroes = scan.availableHeroes,
            selectedKeys = plan.selectedHeroes,
            lang = lang,
            onToggle = viewModel::toggleHeroSelection,
            onClearAll = viewModel::clearHeroSelection,
            onDismiss = { showHeroPickerDialog = false }
        )
    }

    state.pendingRollback?.let { session ->
        val stillValid = session.matches(scan) && session.missingCount == 0 &&
            session in state.rollbackHistory && !readOnly && !blocked && !busy && !state.isScanning
        val uid = session.uid.ifBlank { bi("Khách", "Guest", lang) }
        val time = remember(session.timestampMs) { SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault()).format(Date(session.timestampMs)) }
        AlertDialog(
            onDismissRequest = { viewModel.requestRollback(null) },
            title = { Text(bi("Hoàn tác cho UID $uid?", "Roll back UID $uid?", lang)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${session.packageName}\n$time · ${session.entries.size} ${bi("tệp", if (session.entries.size == 1) "file" else "files", lang)}")
                    Text(session.summary)
                    if (session.entries.any { it.appliedHash == null }) {
                        Text(bi("Phiên cũ chỉ kiểm tra được thời gian sửa tệp. Hãy sao lưu tiến trình hiện tại trước.",
                            "This older session can only check modification times. Back up your current progress first.", lang))
                    }
                    if (!stillValid) Text(bi("Hãy kiểm tra lại tài khoản và lịch sử.",
                        "Check your account and history again.", lang), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = stillValid, onClick = {
                    viewModel.requestRollback(null)
                    viewModel.rollbackSession(session)
                }) { Text(bi("Hoàn tác", "Rollback", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.requestRollback(null) }) { Text(bi("Hủy", "Cancel", lang)) }
            }
        )
    }

    if (state.showRollbackHistory) {
        RollbackHistoryDialog(
            scan = scan,
            enabled = !readOnly && !blocked && !busy && !state.isScanning,
            sessions = state.rollbackHistory,
            lang = lang,
            onRestore = viewModel::requestRollback,
            onDismiss = { viewModel.showRollbackHistory(false) }
        )
    }

    if (showCloneUidDialog) {
        CloneUidDialog(
            targetUid = scan.selectedUid,
            otherLocalUids = scan.availableUids.filter { it.isNotBlank() && !it.equals(scan.selectedUid, ignoreCase = true) },
            skdbFiles = state.availableSkdbFiles,
            lang = lang,
            onCloneLocal = { srcUid ->
                showCloneUidDialog = false
                viewModel.cloneFromLocalUid(srcUid)
            },
            onImportSkdb = { file ->
                showCloneUidDialog = false
                viewModel.importSkdbToCurrentUid(file)
            },
            onDismiss = { showCloneUidDialog = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickOverview(
    state: QuickModUiState, pending: List<PendingSave>, lang: AppLanguage,
    viewModel: QuickModViewModel, onInfo: () -> Unit, onClone: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val scan = state.scan
    val busy = state.isApplying || state.isBusyTool
    val working = busy || state.isScanning
    val blocked = pending.any { it.packageName == scan.packageName }
    var showOldUids by rememberSaveable(scan.selectedPackage, scan.detectedActiveUid) { mutableStateOf(false) }
    val selectedOldUid = scan.detectedActiveUid.isNotBlank() && !scan.selectedUid.equals(scan.detectedActiveUid, true)
    val uidListExpanded = scan.availableUids.size > 1 && (showOldUids || selectedOldUid)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (pending.isNotEmpty()) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(bi("Có tệp chờ phục hồi", "Recovery pending", lang), fontWeight = FontWeight.Bold)
                    pending.forEach { item ->
                        Text(listOf(item.packageName, item.uid, item.files.joinToString(", "))
                            .filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                        Text(item.reason(lang), style = MaterialTheme.typography.bodyMedium)
                    }
                    TextButton(onClick = viewModel::retryRecovery, enabled = !busy && !state.isScanning) {
                        Text(bi("Thử phục hồi lại", "Retry recovery", lang))
                    }
                }
            }
        }

        state.errorMessage?.takeUnless { it == scan.rootMessage }?.let { err ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
        state.statusMessage?.let { msg ->
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    if (!blocked && state.lastApplySucceeded && scan.packageName.isNotBlank()) {
                        TextButton(onClick = viewModel::launchSoulKnight) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(bi("Mở Game", "Launch", lang), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
        GameBanner(scan, lang, state.isScanning, busy, onInfo = onInfo,
            onSelectPackage = viewModel::selectPackage,
            onRefresh = { viewModel.rescan(followActiveAccount = true) },
            uidListExpanded = uidListExpanded,
            onToggleUids = {
                showOldUids = !uidListExpanded
                // Never leave the editor targeting an old UID hidden by the collapsed list.
                if (selectedOldUid) viewModel.rescan(followActiveAccount = true)
            })
        if (scan.hasRoot && scan.packageName.isNotBlank() && scan.installedGameVersion?.canWrite != true) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = colors.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Default.Warning,
                        contentDescription = null,
                        tint = colors.onErrorContainer,
                        modifier = Modifier.padding(top = 2.dp).size(18.dp)
                    )
                    Text(
                        text = readOnlyReason(lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onErrorContainer
                    )
                }
            }
        }
        if (uidListExpanded) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                scan.availableUids.forEach { uid ->
                    val current = scan.detectedActiveUid.equals(uid, true)
                    FilterChip(selected = scan.selectedUid.equals(uid, true), enabled = !working,
                        onClick = { viewModel.selectUid(uid) }, label = {
                            Text(
                                "UID $uid" + if (current) bi(" · Đang dùng", " · Active", lang) else "",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        })
                }
            }
            if (selectedOldUid) {
                Text(bi("Game đang dùng UID ${scan.detectedActiveUid}. Nhấn “Ẩn UID cũ” để quay về UID này.",
                    "The game is using UID ${scan.detectedActiveUid}. Tap “Hide old UIDs” to return to it.", lang), color = colors.error)
            }
        }
        ToolShortcuts(lang, scan, working, blocked, viewModel::runHealthCheck, onClone,
            { viewModel.showRollbackHistory(true) }, viewModel::launchSoulKnight)
        PresetPicker(lang, state, working, viewModel)
    }
}

@Composable
private fun QuickOptions(
    state: QuickModUiState, lang: AppLanguage, viewModel: QuickModViewModel,
    onHeroes: () -> Unit, onGuide: () -> Unit
): LazyListScope.() -> Unit {
    val scan = state.scan
    val plan = state.plan
    val working = state.isApplying || state.isBusyTool || state.isScanning
    val heroes = plan.heroesAndRoomOptions()
    val currencies = plan.currenciesOptions()
    val gear = plan.inventoryAndGearOptions()
    val modes = plan.weaponsAndModesOptions()
    val update = remember(viewModel) { viewModel::updatePlan }
    return {
        item("options", "title") {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(bi("Tùy chỉnh", "Customize", lang), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(bi("Đã chọn ${plan.selectedCount} mục", "${plan.selectedCount} selected", lang),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item("protection", "protection") {
            OwnershipProtectionCard(plan.skipProtectedOwnershipItems, !working, lang, update)
        }
        item("heroes", "group") {
            HeroesAndRoomCard(heroes, scan.availableHeroes.size.coerceAtLeast(42), scan.availablePetsCount.coerceAtLeast(59),
                !working, lang, update, onHeroes)
        }
        item("currencies", "group") {
            CurrenciesCard(currencies, scan.localFishChips, !working, lang, update)
            if (plan.hasMissingCurrency) {
                Text(
                    bi("Nhập số hoặc bỏ chọn ô tiền tệ đang trống để xem trước.",
                        "Enter an amount or uncheck the empty currency to preview.", lang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }
        item("inventory", "group") { InventoryAndGearCard(gear, scan.presetCounts, !working, lang, update) }
        item("weapons", "group") { WeaponsAndModesCard(modes, scan.presetCounts, !working, lang, update) }
        item("audit", "audit") { CloudSafetyAuditCard(plan, lang) }
        item("notes", "notes") {
            ImportantNotesCard(scan.selectedUid, scan.targets, plan.autoCreateMissingModeFiles, lang, onGuide)
        }
        if (state.progressLogs.isNotEmpty()) item("logs", "logs") {
            Column {
                Text(bi("Nhật ký áp dụng", "Execution log", lang), style = MaterialTheme.typography.titleSmall)
                state.progressLogs.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun ImportantNotesCard(
    selectedUid: String,
    targets: QuickModTargets,
    autoCreateEnabled: Boolean,
    lang: AppLanguage,
    onOpenFullGuide: () -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
            ) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = bi(
                        "Lưu ý và trách nhiệm",
                        "Notes and disclaimer",
                        lang
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            ExpandableBody(expanded) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    bi(
                        "• Cách dùng nhanh: Đăng nhập game → chọn mục cần sửa → bấm 'Xem trước' → 'Áp dụng' → mở game chơi.",
                        "• Quick steps: Sign in to the game → pick options → tap 'Review' → 'Apply' → launch game.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    bi(
                        "• Tránh rủi ro: Không chỉnh Cá khô (tiền nạp), không mở các tệp báo đỏ trong tab Tệp Save. Nên giữ bật 'Tự backup .skdb' để luôn quay lại bản gốc được.",
                        "• Stay safe: Avoid editing Fish Chips (paid currency) and red-flagged default files. Keep 'Auto .skdb' ON so you can always restore.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    bi(
                        "• An toàn thiết bị: Phần mềm sạch 100%, không chứa mã độc, virus, quảng cáo và không thu thập dữ liệu người dùng.",
                        "• Clean & Private: 100% malware-free, no viruses, no ads, works completely offline and collects zero personal data.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    bi(
                        "• Miễn trừ trách nhiệm: Tác giả (Nguyễn Phan Đức Mạnh) không chịu bất kỳ trách nhiệm nào nếu tài khoản bị khóa/ban khi sử dụng phần mềm.",
                        "• Disclaimer: The author (Nguyễn Phan Đức Mạnh) assumes NO responsibility for any account ban or data loss resulting from using this app.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onOpenFullGuide) {
                        Text(bi("Xem chi tiết", "Read Full Notice", lang))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoulKnightNotesDialog(
    selectedUid: String,
    lang: AppLanguage,
    onDismiss: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val version = remember(context) { context.editorVersion() }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Info, contentDescription = null) },
        title = { Text(bi("Thông tin & Lưu ý — npdmVNEditor", "About & Notice — npdmVNEditor", lang)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    bi(
                        "npdmVNEditor v$version (Soul Knight 8.9.0) • Được tạo bởi Nguyễn Phan Đức Mạnh",
                        "npdmVNEditor v$version (Soul Knight 8.9.0) • Created by Nguyễn Phan Đức Mạnh",
                        lang
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AssistChip(
                        onClick = { runCatching { uriHandler.openUri("https://www.youtube.com/@2ndofSeptember") } },
                        leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                        label = { Text("YouTube: @2ndofSeptember") }
                    )
                    AssistChip(
                        onClick = { runCatching { uriHandler.openUri("https://github.com/NPDMVN/npdmVNEditor") } },
                        label = { Text("GitHub: NPDMVN/npdmVNEditor") }
                    )
                }
                HorizontalDivider()

                SectionHeaderRow(
                    icon = Icons.Default.Tune,
                    title = bi("Hướng dẫn nhanh (3 bước)", "Quick Guide (3 Steps)", lang)
                )
                Text(
                    bi(
                        "1. Mở Soul Knight 8.9.0, đăng nhập tài khoản trước rồi thoát game.\n" +
                            "2. Mở npdmVNEditor, chọn cấu hình phù hợp ('No-IAP', 'Chuẩn Cloud' hoặc 'Full Offline').\n" +
                            "3. Bấm 'Xem trước', kiểm tra UID rồi chọn 'Áp dụng' và mở game chơi. Muốn quay lại bản gốc, bấm 'Hoàn tác'.",
                        "1. Open Soul Knight 8.9.0, sign in to your account, then close the game.\n" +
                            "2. Open npdmVNEditor and pick a preset ('No-IAP', 'Cloud', or 'Full Offline').\n" +
                            "3. Tap 'Review', verify your UID, then tap 'Apply' and launch the game. Tap 'Rollback' anytime to restore.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall
                )

                SectionHeaderRow(
                    icon = Icons.Default.Warning,
                    title = bi("Lưu ý quan trọng khi sử dụng", "Important Usage Tips", lang),
                    tint = MaterialTheme.colorScheme.tertiary
                )
                Text(
                    bi(
                        "• Luôn dùng tab Sửa nhanh để app tự chọn đúng tài khoản (UID hiện tại: ${selectedUid.ifBlank { "chưa phát hiện" }}).\n" +
                            "• Không tự ý sửa các tệp tô đỏ 'DATA MẶC ĐỊNH' ở tab Tệp dữ liệu.\n" +
                            "• Không nên chỉnh Cá khô (tiền nạp); giữ bật lọc 6 mục Thời Trang Rực Rỡ 8.9.0 khi đồng bộ Cloud.\n" +
                            "• Nên bấm 'Kiểm tra' trước khi tải dữ liệu lên Cloud.",
                        "• Use Quick Mod so the app locks onto your exact account (current UID: ${selectedUid.ifBlank { "none" }}).\n" +
                            "• Do not edit red-flagged 'DEFAULT DATA' files in Save Files.\n" +
                            "• Avoid modifying Fish Chips (paid currency); keep the 6 server-verified 8.9.0 items skipped when using Cloud.\n" +
                            "• Run 'Check' before uploading to Cloud.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall
                )

                SectionHeaderRow(
                    icon = Icons.Default.Shield,
                    title = bi("Cam kết an toàn & Quyền riêng tư", "Security & Privacy Commitment", lang),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    bi(
                        "• Phần mềm hoàn toàn sạch, KHÔNG chứa mã độc, virus, trojan hay quảng cáo.\n" +
                            "• Hoạt động 100% offline trên thiết bị — KHÔNG thu thập dữ liệu cá nhân, mật khẩu hay thông tin tài khoản.\n" +
                            "• Quyền Root chỉ dùng để đọc/ghi tệp save game khi bạn chủ động bấm nút thao tác.",
                        "• 100% clean software — contains NO malware, viruses, trojans, or ads.\n" +
                            "• Runs 100% offline on your device — collects NO personal data, passwords, or account info.\n" +
                            "• Root access is used strictly to read/write game save files only when you tap an action.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall
                )

                SectionHeaderRow(
                    icon = Icons.Default.Gavel,
                    title = bi("Miễn trừ trách nhiệm", "Disclaimer", lang),
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    bi(
                        "• Phần mềm được tạo ra chỉ nhằm mục đích trải nghiệm cá nhân và nghiên cứu kỹ thuật.\n" +
                            "• Việc chỉnh sửa dữ liệu game có thể vi phạm điều khoản của nhà phát hành và dẫn đến khóa/ban tài khoản.\n" +
                            "• Tác giả (Nguyễn Phan Đức Mạnh) KHÔNG chịu bất kỳ trách nhiệm nào nếu người dùng sử dụng phần mềm và bị ban tài khoản, mất dữ liệu hoặc gặp sự cố phát sinh.\n" +
                            "• Ứng dụng độc lập, không liên kết hay thuộc sở hữu của ChillyRoom.",
                        "• This software is provided solely for personal offline experimentation and educational purposes.\n" +
                            "• Modifying game data may violate the game publisher's Terms of Service and can result in an account ban.\n" +
                            "• The author (Nguyễn Phan Đức Mạnh) is NOT responsible in any way for account bans, data loss, or any consequences resulting from using this software.\n" +
                            "• Independent tool — not affiliated with or endorsed by ChillyRoom.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall
                )

                SectionHeaderRow(
                    icon = Icons.Default.Description,
                    title = bi("Bản quyền & Điều khoản tái sử dụng", "Copyright & Reuse License", lang),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    bi(
                        "• © 2026 Nguyễn Phan Đức Mạnh — npdmVNEditor (Giấy phép quốc tế PolyForm Noncommercial 1.0.0).\n" +
                            "• Được phép sử dụng lại mã nguồn, chỉnh sửa và thêm tính năng cho mục đích học tập/cá nhân, BẮT BUỘC giữ nguyên ghi công tác giả gốc (Nguyễn Phan Đức Mạnh) cùng tệp LICENSE & NOTICE.\n" +
                            "• NGHIÊM CẤM dùng cho mục đích thương mại (bán lại, thu phí tải/mở khóa, chèn quảng cáo kiếm tiền) hoặc chèn mã độc.\n" +
                            "• Cảnh báo bản Repack: Tác giả gốc không chịu trách nhiệm đối với các bản APK bị bên thứ ba chỉnh sửa hoặc đóng gói lại.",
                        "• © 2026 Nguyễn Phan Đức Mạnh — npdmVNEditor (PolyForm Noncommercial License 1.0.0).\n" +
                            "• You may reuse, modify, and add features for personal/educational use, provided you KEEP original author attribution (Nguyễn Phan Đức Mạnh) and the LICENSE & NOTICE files.\n" +
                            "• Commercial use (selling, charging fees, monetized ads) and malware injection are STRICTLY PROHIBITED.\n" +
                            "• Repack Warning: The original author is not responsible for third-party modified or repacked APK builds.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(bi("Tôi đã đọc & hiểu", "I Understand", lang)) }
        }
    )
}

@Composable
private fun SaveHealthDialog(
    report: SaveHealthReport,
    isBusy: Boolean,
    lang: AppLanguage,
    onRepair: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.HealthAndSafety, contentDescription = null) },
        title = {
            Text(
                bi(
                    "Khám sức khỏe Save (UID ${report.uid.ifBlank { "Khách" }})",
                    "Save Health Check (UID ${report.uid.ifBlank { "Guest" }})",
                    lang
                )
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                report.items.forEach { item ->
                    val severityIcon = when (item.severity) {
                        HealthSeverity.OK -> Icons.Default.CheckCircle
                        HealthSeverity.WARNING -> Icons.Default.Warning
                        HealthSeverity.CRITICAL -> Icons.Default.Error
                    }
                    val color = when (item.severity) {
                        HealthSeverity.OK -> MaterialTheme.colorScheme.primary
                        HealthSeverity.WARNING -> MaterialTheme.colorScheme.tertiary
                        HealthSeverity.CRITICAL -> MaterialTheme.colorScheme.error
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(severityIcon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                            Text(item.title, style = MaterialTheme.typography.titleSmall, color = color)
                        }
                        Text(item.detail, style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = {
            if (report.hasFixableIssues) {
                Button(onClick = onRepair, enabled = !isBusy) {
                    Text(bi("Sửa lỗi cấu trúc ngay", "Auto-Repair Issues", lang))
                }
            } else {
                TextButton(onClick = onDismiss) { Text(bi("Đóng", "Close", lang)) }
            }
        },
        dismissButton = {
            if (report.hasFixableIssues) {
                TextButton(onClick = onDismiss) { Text(bi("Đóng", "Close", lang)) }
            }
        }
    )
}

@Composable
private fun HeroPickerDialog(
    heroes: List<HeroOption>,
    selectedKeys: Set<String>,
    lang: AppLanguage,
    onToggle: (String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(heroes, query, lang) {
        if (query.isBlank()) heroes else heroes.filter {
            it.displayName.contains(query, ignoreCase = true) ||
                it.nameEn.contains(query, ignoreCase = true) ||
                it.key.contains(query, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.People, contentDescription = null) },
        title = {
            val countTxt = if (selectedKeys.isEmpty()) bi("Tất cả", "All", lang) else bi("${selectedKeys.size} tướng", "${selectedKeys.size} selected", lang)
            Text(bi("Chọn lẻ nhân vật áp dụng ($countTxt)", "Select Specific Heroes ($countTxt)", lang))
        },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(bi("Tìm tên tướng (VD: Hiệp sĩ, Knight, Sát thủ)...", "Search hero (e.g. Knight, Rogue, Assassin)...", lang)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    bi(
                        "Bỏ trống tất cả = áp dụng cho toàn bộ ${heroes.size} nhân vật.",
                        "Leave none selected = apply to all ${heroes.size} heroes.",
                        lang
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.38f).dp.coerceIn(110.dp, 300.dp)
                LazyColumn(modifier = Modifier.heightIn(max = maxListHeight)) {
                    items(filtered, key = { it.key }) { hero ->
                        val checked = hero.key in selectedKeys
                        val mainName = hero.localizedName(lang)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggle(hero.key) }
                                .padding(vertical = 2.dp)
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggle(hero.key) })
                            Column {
                                Text(mainName, style = MaterialTheme.typography.bodyMedium)
                                if (mainName != hero.key) {
                                    Text(
                                        hero.key,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(bi("Xong", "Done", lang)) }
        },
        dismissButton = {
            if (selectedKeys.isNotEmpty()) {
                TextButton(onClick = onClearAll) { Text(bi("Chọn tất cả (mặc định)", "Select All (Default)", lang)) }
            }
        }
    )
}

@Composable
private fun RollbackHistoryDialog(
    scan: QuickModScanResult,
    enabled: Boolean,
    sessions: List<QuickRollbackSession>,
    lang: AppLanguage,
    onRestore: (QuickRollbackSession) -> Unit,
    onDismiss: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.History, contentDescription = null) },
        title = { Text(bi("Lịch sử hoàn tác (${sessions.size})", "Rollback History (${sessions.size})", lang)) },
        text = {
            if (sessions.isEmpty()) {
                Text(
                    bi(
                        "Chưa có phiên sửa nhanh nào được lưu. Mỗi lần bấm 'Áp dụng', bản gốc sẽ được lưu tự động tại đây.",
                        "No rollback sessions yet. Original files are automatically saved here every time you tap 'Apply'.",
                        lang
                    )
                )
            } else {
                val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.42f).dp.coerceIn(110.dp, 320.dp)
                LazyColumn(modifier = Modifier.heightIn(max = maxListHeight)) {
                    items(sessions, key = { it.id }) { s ->
                        val reason = when {
                            s.missingCount > 0 -> bi(
                                "Có ${s.missingCount} bản gốc bị thiếu hoặc hỏng. Hãy tìm bản .skdb trong Sao lưu.",
                                "${s.missingCount} missing or damaged ${if (s.missingCount == 1) "original" else "originals"}. Look for a .skdb in Backups.", lang)
                            !scan.hasRoot -> bi("Cần quyền Root để khôi phục.", "Root access is required to restore.", lang)
                            s.packageName != scan.packageName -> bi("Hãy chuyển sang ${s.packageName}.",
                                "Switch to ${s.packageName}.", lang)
                            !s.matches(scan) -> bi("Hãy chuyển sang tài khoản của phiên này.",
                                "Switch to this session’s account.", lang)
                            else -> null
                        }
                        ListItem(
                            headlineContent = { Text(s.summary, style = MaterialTheme.typography.bodyMedium) },
                            supportingContent = {
                                Column {
                                    Text(
                                        "${fmt.format(Date(s.timestampMs))} • UID ${s.uid.ifBlank { bi("Khách", "Guest", lang) }} • ${s.entries.size} ${bi("tệp", if (s.entries.size == 1) "file" else "files", lang)}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    if (reason != null) Text(reason, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error)
                                }
                            },
                            trailingContent = {
                                TextButton(enabled = enabled && reason == null, onClick = { onRestore(s) }) {
                                    Text(bi("Khôi phục", "Restore", lang))
                                }
                            }
                        )
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(bi("Đóng", "Close", lang)) }
        }
    )
}

@Composable
private fun CloneUidDialog(
    targetUid: String,
    otherLocalUids: List<String>,
    skdbFiles: List<File>,
    lang: AppLanguage,
    onCloneLocal: (String) -> Unit,
    onImportSkdb: (File) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.SwapHoriz, contentDescription = null) },
        title = { Text(bi("Chuyển / Nhập Save sang UID $targetUid", "Clone / Import Save to UID $targetUid", lang)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    bi(
                        "Tự động đổi đuôi _UID_.data.new, đổi tiền tố playerprefs.xml sang '${targetUid}_' và loại bỏ hoàn toàn thông tin đăng nhập / biên lai tài khoản cũ.",
                        "Automatically remaps _UID_.data.new filenames, updates playerprefs.xml prefix to '${targetUid}_', and strips all old account tokens/receipts.",
                        lang
                    ),
                    style = MaterialTheme.typography.bodySmall
                )
                if (otherLocalUids.isNotEmpty()) {
                    Text(
                        bi("1. Chuyển từ UID khác có sẵn trên máy:", "1. Clone from another local UID:", lang),
                        style = MaterialTheme.typography.titleSmall
                    )
                    otherLocalUids.forEach { srcUid ->
                        OutlinedButton(
                            onClick = { onCloneLocal(srcUid) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(bi("Chuyển UID $srcUid → UID $targetUid", "Clone UID $srcUid → UID $targetUid", lang))
                        }
                    }
                }
                Text(
                    bi("2. Nạp từ bản sao lưu .skdb sang UID $targetUid:", "2. Import from .skdb backup into UID $targetUid:", lang),
                    style = MaterialTheme.typography.titleSmall
                )
                if (skdbFiles.isEmpty()) {
                    Text(
                        bi(
                            "Chưa có tệp .skdb nào trong thư mục Sao lưu (tab Backup).",
                            "No .skdb backup archives found yet (check Backups tab).",
                            lang
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    skdbFiles.take(8).forEach { file ->
                        OutlinedButton(
                            onClick = { onImportSkdb(file) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(bi("Nạp ${file.name} → UID $targetUid", "Import ${file.name} → UID $targetUid", lang), maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(bi("Đóng", "Close", lang)) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetectedFilesStrip(targets: QuickModTargets, lang: AppLanguage) {
    val emptyWord = bi("trống", "missing", lang)
    val badges = listOf(
        "game.data" to (targets.gameFile != null),
        "playerprefs.xml" to (targets.prefsFile != null),
        "item_data" to (targets.itemFile != null),
        "weapon_evo" to (targets.weaponEvolutionFile != null),
        "statistic" to (targets.statisticFile != null),
        "season" to (targets.seasonFile != null),
        "escape" to (targets.escapeSeasonFile != null),
        "monsrise" to (targets.monsriseFile != null),
        "misc" to (targets.miscFile != null)
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        badges.forEach { (label, found) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (found) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.height(14.dp).width(14.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                }
                Text(
                    text = if (found) label else "$label ($emptyWord)",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (found) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SavePreviewDialog(
    preview: QuickPreview, lang: AppLanguage, enabled: Boolean, onApply: () -> Unit, onDismiss: () -> Unit
) {
    var expanded by remember(preview) { mutableStateOf<String?>(null) }
    var page by remember(preview) { mutableStateOf(0) }
    val count = preview.files.size
    val created = preview.files.count { it.created }
    val modified = count - created
    val uid = preview.uid.ifBlank { bi("Khách", "Guest", lang) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(bi("Xem trước thay đổi", "Review changes", lang)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(preview.packageName, style = MaterialTheme.typography.bodySmall)
                    Text("UID $uid · " + if (preview.modern) bi("Định dạng mới", "Modern", lang)
                        else bi("Định dạng cũ", "Classic", lang), fontWeight = FontWeight.SemiBold)
                    Text(if (count == 0) bi("Không có thay đổi. Sẽ không ghi tệp hay tạo phiên hoàn tác.",
                        "No changes. No files or rollback session will be created.", lang)
                        else bi("Sửa $modified tệp · Tạo $created tệp", "Update $modified · Create $created", lang))
                    val fish = preview.fishChipsTarget
                    Text(
                        if (fish == null) bi("Cá khô · Giữ nguyên", "Fish Chips · Unchanged", lang)
                        else bi("Cá khô · Đặt thành $fish trong kho đồ", "Fish Chips · Set inventory to $fish", lang),
                        color = if (fish == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (fish != null) Text(
                        bi("Số dư trong game có thể khác. Sau khi vào game, quay lại và bấm Quét lại để đối chiếu.",
                            "The in-game balance may differ. After opening the game, return and tap Rescan to compare.", lang),
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (preview.backup && count > 0) Text(bi("Sao lưu .skdb trước khi ghi", "Back up to .skdb before writing", lang))
                }
                items(preview.skipped) { Text("• $it", color = MaterialTheme.colorScheme.error) }
                preview.files.forEach { file ->
                    val open = expanded == file.name
                    item(key = file.name) {
                        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth().clickable { page = 0; expanded = if (open) null else file.name }) {
                            Column(Modifier.padding(12.dp)) {
                                Text(file.name, fontWeight = FontWeight.SemiBold)
                                val action = if (file.created) bi("Tạo mới", "Create", lang) else bi("Sửa", "Update", lang)
                                val detail = if (open) bi("Thu gọn", "Collapse", lang) else bi("Xem chi tiết", "Details", lang)
                                Text("$action · $detail (${file.changes.size})", color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    if (open && file.changes.size > 200) item("page:${file.name}", "pager") {
                        val last = file.changes.lastIndex / 200
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { page = (page - 1).coerceAtLeast(0) }, enabled = page > 0) { Text(bi("Trước", "Previous", lang)) }
                            Text("${page + 1} / ${last + 1}")
                            TextButton(onClick = { page = (page + 1).coerceAtMost(last) }, enabled = page < last) { Text(bi("Sau", "Next", lang)) }
                        }
                    }
                    if (open) items(file.changes.subList(page * 200, minOf(file.changes.size, (page + 1) * 200)),
                        contentType = { "change" }) { change ->
                        Column(Modifier.padding(horizontal = 8.dp)) {
                            Text(change.field, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                            Text((change.before ?: "∅") + " → " + (change.after ?: "∅"))
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (count > 0) Button(onClick = onApply, enabled = enabled) {
                Text(bi("Áp dụng ($count)", "Apply ($count)", lang))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(bi("Đóng", "Close", lang)) } }
    )
}

@Composable
private fun OwnershipProtectionCard(
    skipProtected: Boolean,
    enabled: Boolean,
    lang: AppLanguage,
    onUpdate: ((QuickModPlan) -> QuickModPlan) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (skipProtected) colors.secondaryContainer.copy(alpha = 0.55f) else colors.errorContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, if (skipProtected) colors.secondary.copy(alpha = 0.4f) else colors.error.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            CheckRow(
                label = bi(
                    "Bỏ qua 6 vật phẩm kiểm tra quyền sở hữu 8.9.0 (khuyến nghị)",
                    "Skip 6 Soul Knight 8.9.0 server-verified items (recommended)",
                    lang
                ),
                checked = skipProtected,
                enabled = enabled
            ) { checked ->
                onUpdate { it.copy(skipProtectedOwnershipItems = checked) }
            }
            Text(
                text = if (skipProtected) bi(
                    "Đang bỏ qua 6 mục Thời Trang Rực Rỡ bị máy chủ xác thực trực tuyến: Cơ Giới Cơ Skin #10 (c_37_s_10), Tuần Lộc Cơ Bắp (pet_58), Hiệu ứng kết liễu #9–10, Skin weapon_012_s_1 & weapon_300_s_1.",
                    "Skipping 6 server-verified Shining Wardrobe items: Machina Skin #10 (c_37_s_10), Muscle Reindeer (pet_58), Kill Effects #9–10, weapon_012_s_1 & weapon_300_s_1.",
                    lang
                ) else bi(
                    "Đang ghi 6 mục Thời Trang Rực Rỡ vào save — máy chủ 8.9.0 vẫn khóa xác thực trực tuyến và có thể ghi nhận lệch save.",
                    "Writing 6 Shining Wardrobe items to local save — 8.9.0 still enforces online ownership checks and may flag discrepancy.",
                    lang
                ),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(start = 42.dp, end = 6.dp, bottom = 6.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroesAndRoomCard(
    plan: HeroesAndRoomOptions,
    totalHeroesCount: Int,
    totalPetsCount: Int,
    enabled: Boolean,
    lang: AppLanguage,
    onUpdate: ((QuickModPlan) -> QuickModPlan) -> Unit,
    onOpenHeroPicker: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    val flags = with(plan) { listOf(unlockHeroes, maxHeroLevels, unlockSkins, unlockSkills, unlockPets, enableRebornCard, maxRoomObjects) }
    EditGroup(Icons.Rounded.People, bi("Nhân vật và kỹ năng", "Heroes and skills", lang),
        flags.count { it }, flags.size, accent, lang) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(bi("Chọn nhân vật", "Choose heroes", lang), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            AssistChip(
                onClick = onOpenHeroPicker,
                enabled = enabled,
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = accent.copy(alpha = 0.14f),
                    labelColor = accent,
                    leadingIconContentColor = accent
                ),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                leadingIcon = { Icon(Icons.Default.People, contentDescription = null) },
                label = {
                    Text(
                        if (plan.selectedHeroes.isEmpty()) {
                            bi("Tất cả ($totalHeroesCount)", "All ($totalHeroesCount)", lang)
                        } else {
                            bi("Chọn lẻ (${plan.selectedHeroes.size})", "Picked (${plan.selectedHeroes.size})", lang)
                        }
                    )
                }
            )
        }
            if (plan.selectedHeroes.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Icon(
                        Icons.Default.People,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = bi(
                            "Đang chọn lẻ ${plan.selectedHeroes.size} nhân vật: ${plan.selectedHeroes.take(5).joinToString(", ")}${if (plan.selectedHeroes.size > 5) "…" else ""}",
                            "Targeting ${plan.selectedHeroes.size} selected hero(es): ${plan.selectedHeroes.take(5).joinToString(", ")}${if (plan.selectedHeroes.size > 5) "…" else ""}",
                            lang
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            val scopeSuffix = if (plan.selectedHeroes.isEmpty()) {
                bi("$totalHeroesCount nhân vật", "$totalHeroesCount heroes", lang)
            } else {
                bi("${plan.selectedHeroes.size} tướng đã chọn", "${plan.selectedHeroes.size} selected", lang)
            }
            CheckRow(bi("Mở khóa $scopeSuffix", "Unlock Heroes ($scopeSuffix)", lang), plan.unlockHeroes, enabled) {
                onUpdate { p -> p.copy(unlockHeroes = it) }
            }
            CheckRow(
                bi("Nâng nhân vật lên cấp 7", "Upgrade heroes to level 7", lang),
                plan.maxHeroLevels,
                enabled
            ) {
                onUpdate { p -> p.copy(maxHeroLevels = it, heroLevelTarget = 7) }
            }
            CheckRow(
                label = when {
                    plan.gemSkinsOnly -> bi(
                        "Mở trang phục mua bằng đá quý ($scopeSuffix)",
                        "Unlock Gem-Only Skins — No-IAP ($scopeSuffix)",
                        lang
                    )
                    plan.skipProtectedOwnershipItems -> bi(
                        "Mở trang phục ($scopeSuffix, bỏ qua Cơ Giới Cơ #10)",
                        "Unlock Hero Skins ($scopeSuffix, skips Machina #10)",
                        lang
                    )
                    else -> bi(
                        "Mở tất cả trang phục ($scopeSuffix)",
                        "Unlock All Hero Skins ($scopeSuffix)",
                        lang
                    )
                },
                checked = plan.unlockSkins,
                enabled = enabled
            ) {
                onUpdate { p -> p.copy(unlockSkins = it) }
            }
            if (plan.unlockSkins) {
                SubCheckRow(
                    bi("Chỉ mở trang phục mua bằng đá quý", "Gem skins only (No-IAP, skip paid/negative skins)", lang),
                    plan.gemSkinsOnly,
                    enabled
                ) {
                    onUpdate { p -> p.copy(gemSkinsOnly = it, skipRestrictedSkins = if (it) true else p.skipRestrictedSkins) }
                }
                if (!plan.gemSkinsOnly) {
                    SubCheckRow(
                        bi("Chỉ mở trang phục cơ bản (bỏ qua 0 và ≤ −6)", "Basic skins only (skip 0 / ≤ -6 slots)", lang),
                        plan.skipRestrictedSkins,
                        enabled
                    ) {
                        onUpdate { p -> p.copy(skipRestrictedSkins = it) }
                    }
                }
            }
            CheckRow(bi("Mở kỹ năng 1, 2 và 3 ($scopeSuffix)", "Unlock All Skills 1/2/3 ($scopeSuffix)", lang), plan.unlockSkills, enabled) {
                onUpdate { p -> p.copy(unlockSkills = it) }
            }
            val petsLabel = if (plan.skipProtectedOwnershipItems && totalPetsCount > 1) {
                bi(
                    "Mở khóa ${totalPetsCount - 1}/$totalPetsCount thú cưng (bỏ qua Tuần Lộc Cơ Bắp)",
                    "Unlock ${totalPetsCount - 1}/$totalPetsCount Pets (skips Muscle Reindeer)",
                    lang
                )
            } else {
                bi("Mở khóa $totalPetsCount thú cưng", "Unlock All $totalPetsCount Pets", lang)
            }
            CheckRow(petsLabel, plan.unlockPets, enabled) {
                onUpdate { p -> p.copy(unlockPets = it) }
            }
            CheckRow(bi("Bật thẻ hồi sinh miễn phí", "Enable Free Revive Card (rebornCard)", lang), plan.enableRebornCard, enabled) {
                onUpdate { p -> p.copy(enableRebornCard = it) }
            }
            CheckRow(bi("Nâng 5 vật dụng phòng khách lên cấp 5", "Max Level 5 All 5 Living Room Furniture", lang), plan.maxRoomObjects, enabled) {
                onUpdate { p -> p.copy(maxRoomObjects = it) }
            }
    }
}

@Composable
private fun CurrenciesCard(
    plan: CurrenciesOptions,
    localFish: Long?,
    enabled: Boolean,
    lang: AppLanguage,
    onUpdate: ((QuickModPlan) -> QuickModPlan) -> Unit
) {
    val flags = with(plan) { listOf(editGems, editFishChips, editSeasonCoins, editEscapeMoney) }
    EditGroup(Icons.Rounded.Diamond, bi("Tiền tệ", "Currencies", lang),
        flags.count { it }, flags.size, MaterialTheme.colorScheme.tertiary, lang) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CurrencyCheckRow(
                lang = lang,
                label = bi("Đá quý", "Gems", lang),
                checked = plan.editGems,
                value = plan.gemsValue,
                maxValue = SoulKnightQuickPatchEngine.MAX_GEMS,
                enabled = enabled,
                onChecked = { c -> onUpdate { it.copy(editGems = c) } },
                onValue = { v -> onUpdate { it.copy(gemsValue = v) } }
            )
            CurrencyCheckRow(
                lang = lang,
                label = bi("Cá khô (IAP, rủi ro cao)", "Fish Chips (High Risk — IAP Currency)", lang),
                checked = plan.editFishChips,
                value = plan.fishChipsValue,
                maxValue = SoulKnightQuickPatchEngine.MAX_FISH_CHIPS,
                enabled = enabled,
                onChecked = { c -> onUpdate { it.copy(editFishChips = c) } },
                onValue = { v -> onUpdate { it.copy(fishChipsValue = v) } }
            )
            Text(
                text = if (localFish == null) bi("Chưa đọc được Cá khô trong kho đồ.", "Fish Chips inventory unavailable.", lang)
                    else bi("Cá khô trong kho · $localFish", "Fish Chips in inventory · $localFish", lang),
                style = MaterialTheme.typography.bodySmall,
                color = if (localFish == null && plan.editFishChips) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)
            )
            CurrencyCheckRow(
                lang = lang,
                label = bi("Xu mùa giải", "Season Coins", lang),
                checked = plan.editSeasonCoins,
                value = plan.seasonCoinsValue,
                maxValue = SoulKnightQuickPatchEngine.MAX_SEASON_COINS,
                enabled = enabled,
                onChecked = { c -> onUpdate { it.copy(editSeasonCoins = c) } },
                onValue = { v -> onUpdate { it.copy(seasonCoinsValue = v) } }
            )
            CurrencyCheckRow(
                lang = lang,
                label = bi("Tiền sắt Đảo Điên", "Escape Iron Money", lang),
                checked = plan.editEscapeMoney,
                value = plan.escapeMoneyValue,
                maxValue = SoulKnightQuickPatchEngine.MAX_ESCAPE_MONEY,
                enabled = enabled,
                onChecked = { c -> onUpdate { it.copy(editEscapeMoney = c) } },
                onValue = { v -> onUpdate { it.copy(escapeMoneyValue = v) } }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InventoryAndGearCard(
    plan: InventoryAndGearOptions,
    counts: PresetCounts,
    enabled: Boolean,
    lang: AppLanguage,
    onUpdate: ((QuickModPlan) -> QuickModPlan) -> Unit
) {
    val flags = with(plan) { listOf(fullMaterials, fullSeeds, fullBlueprints, fullTickets, unlockGardenAndMoto, fullMythicWeapons, fullJewelry) }
    EditGroup(Icons.Rounded.Inventory2, bi("Kho đồ và trang bị", "Inventory and gear", lang),
        flags.count { it }, flags.size, MaterialTheme.colorScheme.secondary, lang) {
            CheckRow(
                bi(
                    "Thêm ${counts.materials} loại nguyên liệu, mảnh ghép, cơ giáp và băng nhạc (×${plan.materialQty})",
                    "Add All ${counts.materials} Materials, Fragments, Mech Parts, Skill Books & Tapes (x${plan.materialQty})",
                    lang
                ),
                plan.fullMaterials,
                enabled
            ) {
                onUpdate { p -> p.copy(fullMaterials = it) }
            }
            if (plan.fullMaterials) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(start = 40.dp, bottom = 4.dp)
                ) {
                    listOf(200, 500, 999).forEach { qty ->
                        FilterChip(
                            selected = plan.materialQty == qty,
                            onClick = { onUpdate { p -> p.copy(materialQty = qty) } },
                            enabled = enabled,
                            label = { Text("x$qty") }
                        )
                    }
                }
            }
            CheckRow(
                bi("Thêm ${counts.seeds} loại hạt giống (×${plan.seedQty})", "Add All ${counts.seeds} Garden Seeds (x${plan.seedQty})", lang),
                plan.fullSeeds,
                enabled
            ) {
                onUpdate { p -> p.copy(fullSeeds = it) }
            }
            CheckRow(
                bi("Mở ${counts.blueprints} bản vẽ (đã nghiên cứu)", "Unlock All ${counts.blueprints} Blueprints (Researched)", lang),
                plan.fullBlueprints,
                enabled
            ) {
                onUpdate { p -> p.copy(fullBlueprints = it) }
            }
            CheckRow(
                bi("Thêm ${counts.tickets} loại phiếu, vé dùng thử và lông vũ Boss Rush (×${plan.ticketQty}), kèm vé đặc biệt",
                    "Add ${counts.tickets} voucher types, trial tickets and Boss Rush feathers (×${plan.ticketQty}), plus special tickets", lang),
                plan.fullTickets,
                enabled
            ) {
                onUpdate { p -> p.copy(fullTickets = it) }
            }
            CheckRow(
                bi("Mở 6 ô vườn, xe máy và đòn tay không", "Unlock All 6 Garden Plots, Motorcycle & Bare-Hand Styles", lang),
                plan.unlockGardenAndMoto,
                enabled
            ) {
                onUpdate { p -> p.copy(unlockGardenAndMoto = it) }
            }
            CheckRow(
                bi("Mở ${counts.mythicWeapons} vũ khí thần thoại cấp 3", "Unlock All ${counts.mythicWeapons} Mythic Weapons (Lv.3)", lang),
                plan.fullMythicWeapons,
                enabled
            ) {
                onUpdate { p -> p.copy(fullMythicWeapons = it) }
            }
            CheckRow(
                bi("Mở ${counts.jewelry} trang sức (độ bền 100)", "Unlock All ${counts.jewelry} Jewelry (Legit Durability 100)", lang),
                plan.fullJewelry,
                enabled
            ) {
                onUpdate { p -> p.copy(fullJewelry = it) }
            }
    }
}

@Composable
private fun WeaponsAndModesCard(
    plan: WeaponsAndModesOptions,
    counts: PresetCounts,
    enabled: Boolean,
    lang: AppLanguage,
    onUpdate: ((QuickModPlan) -> QuickModPlan) -> Unit
) {
    val forgeVi = remember(counts.forgeWeapons) { String.format(Locale.GERMAN, "%,d", counts.forgeWeapons) }
    val forgeEn = remember(counts.forgeWeapons) { String.format(Locale.US, "%,d", counts.forgeWeapons) }
    val flags = with(plan) { listOf(fullWeaponEvolutions, unlockAllForgeWeapons, fullSeasonChipsAndSkills,
        expandEscapeStorage, fullMonsterRise, fullKillEffects, unlockAllGameModes, unlockEscapeMapsAndBase, unlockEscapeCraftBlueprints) }
    EditGroup(Icons.Rounded.SportsEsports, bi("Vũ khí và chế độ chơi", "Weapons and modes", lang),
        flags.count { it }, flags.size, MaterialTheme.colorScheme.primary, lang) {
            CheckRow(
                bi(
                    "Mở các chế độ chơi, sảnh và độ khó (Badass, Boss Rush, Cội Nguồn, Ma Trận, Tier 1–3)",
                    "Unlock All Game Modes, Lobby Areas & Tiers (Badass, Boss Rush, Origin, Matrix, Tier 1–3)",
                    lang
                ),
                plan.unlockAllGameModes,
                enabled
            ) {
                onUpdate { p -> p.copy(unlockAllGameModes = it) }
            }
            CheckRow(
                bi(
                    "Mở ${counts.escapeScenes} bản đồ, ${counts.escapeBeacons} trụ, ${counts.escapeHeroes} tướng, ${counts.escapeNpcs} NPC & ${counts.escapeUpgrades} nâng cấp Đảo Điên",
                    "Unlock All ${counts.escapeScenes} Escape Maps, ${counts.escapeBeacons} Beacons, ${counts.escapeHeroes} Heroes, ${counts.escapeNpcs} NPCs & ${counts.escapeUpgrades} Base Upgrades",
                    lang
                ),
                plan.unlockEscapeMapsAndBase,
                enabled
            ) {
                onUpdate { p -> p.copy(unlockEscapeMapsAndBase = it) }
            }
            CheckRow(
                bi(
                    "Mở ${counts.escapeCraftBlueprints} bản vẽ chế tạo Đảo Điên",
                    "Unlock All ${counts.escapeCraftBlueprints} Escape Workshop Craft Blueprints",
                    lang
                ),
                plan.unlockEscapeCraftBlueprints,
                enabled
            ) {
                onUpdate { p -> p.copy(unlockEscapeCraftBlueprints = it) }
            }
            CheckRow(
                bi(
                    "Tự tạo tệp Đảo Điên, Quái vật và Hiệu ứng còn thiếu",
                    "Auto-create missing Escape / Monster Rise / Misc files for fresh accounts",
                    lang
                ),
                plan.autoCreateMissingModeFiles,
                enabled
            ) {
                onUpdate { p -> p.copy(autoCreateMissingModeFiles = it) }
            }
            val weaponEvoLabel = if (plan.skipProtectedOwnershipItems && counts.weaponEvolutions > 1) {
                bi(
                    "Mở ${counts.weaponEvolutions - 1}/${counts.weaponEvolutions} vũ khí tiến hóa và trang phục (bỏ qua 2 skin 8.9.0)",
                    "Unlock ${counts.weaponEvolutions - 1}/${counts.weaponEvolutions} Weapon Evolutions & Skins (skips 2 8.9.0 skins)",
                    lang
                )
            } else {
                bi(
                    "Mở ${counts.weaponEvolutions} vũ khí tiến hóa và trang phục vũ khí",
                    "Unlock All ${counts.weaponEvolutions} Weapon Evolutions & Weapon Skins",
                    lang
                )
            }
            CheckRow(weaponEvoLabel, plan.fullWeaponEvolutions, enabled) {
                onUpdate { p -> p.copy(fullWeaponEvolutions = it) }
            }
            CheckRow(
                bi("Mở $forgeVi vũ khí tại bàn rèn và hầm (≥ 8 lần)", "Unlock All $forgeEn Weapons in Forge Table & Cellar (≥ 8 pickups)", lang),
                plan.unlockAllForgeWeapons,
                enabled
            ) {
                onUpdate { p -> p.copy(unlockAllForgeWeapons = it) }
            }
            CheckRow(
                bi("Mở ${counts.seasonChips} chip cấp 10 và kỹ năng mùa giải", "Max All ${counts.seasonChips} Season Chips (Lv.10) + Season Skills", lang),
                plan.fullSeasonChipsAndSkills,
                enabled
            ) {
                onUpdate { p -> p.copy(fullSeasonChipsAndSkills = it) }
            }
            CheckRow(
                bi("Mở rộng túi, kho và két Đảo Điên (70 / 320 / 2)", "Expand Escape Storage (70 Bag / 320 Warehouse / 2 Safe)", lang),
                plan.expandEscapeStorage,
                enabled
            ) {
                onUpdate { p -> p.copy(expandEscapeStorage = it) }
            }
            CheckRow(
                bi(
                    "Mở ${counts.monsters} quái vật Lv.5, ${counts.emblems} ấn ký Lv.8 & ${counts.monsterStages} màn Đấu trường Quái vật",
                    "Max ${counts.monsters} Monsters (Lv.5), ${counts.emblems} Emblems (Lv.8) & ${counts.monsterStages} Monster Rise Stages",
                    lang
                ),
                plan.fullMonsterRise,
                enabled
            ) {
                onUpdate { p -> p.copy(fullMonsterRise = it) }
            }
            val killEffectsLabel = if (plan.skipProtectedOwnershipItems && counts.killEffects > 2) {
                bi(
                    "Mở ${counts.killEffects - 2}/${counts.killEffects} hiệu ứng kết liễu (bỏ qua #9–10)",
                    "Unlock ${counts.killEffects - 2}/${counts.killEffects} Kill Effects (skips #9–10)",
                    lang
                )
            } else {
                bi(
                    "Mở ${counts.killEffects} hiệu ứng kết liễu",
                    "Unlock All ${counts.killEffects} Kill Effects",
                    lang
                )
            }
            CheckRow(killEffectsLabel, plan.fullKillEffects, enabled) {
                onUpdate { p -> p.copy(fullKillEffects = it) }
            }
    }
}

@Composable
private fun CheckRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp).toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(vertical = 2.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(10.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SubCheckRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp).toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(start = 16.dp, top = 2.dp, bottom = 2.dp)
    ) {
        Icon(
            Icons.Default.SubdirectoryArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(10.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SectionHeaderRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = tint)
    }
}

@Composable
private fun CurrencyCheckRow(
    lang: AppLanguage,
    label: String,
    checked: Boolean,
    value: Long?,
    maxValue: Long,
    enabled: Boolean,
    onChecked: (Boolean) -> Unit,
    onValue: (Long?) -> Unit
) {
    val fieldWidth = if (LocalConfiguration.current.screenWidthDp < 400) 116.dp else 135.dp
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Checkbox(checked = checked, onCheckedChange = onChecked, enabled = enabled)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f).clickable(enabled = enabled) { onChecked(!checked) }
        )
        if (!checked) {
            Box(Modifier.width(fieldWidth).heightIn(min = 56.dp), contentAlignment = Alignment.Center) {
                Text(
                    bi("Giữ nguyên", "Unchanged", lang),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Row
        }
        OutlinedTextField(
            value = value?.toString().orEmpty(),
            onValueChange = { raw -> onValue(parseCurrencyInput(raw, maxValue)) },
            isError = value == null,
            placeholder = { Text(bi("Nhập số", "Amount", lang)) },
            enabled = enabled,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(fieldWidth)
        )
    }
}

@Composable
private fun CloudSafetyAuditCard(plan: QuickModPlan, lang: AppLanguage) {
    val report = remember(plan, lang) { plan.evaluateCloudSafety(lang) }
    val containerColor = when {
        report.hasHighRisk -> MaterialTheme.colorScheme.errorContainer
        report.mediumWarnings.isNotEmpty() -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = when {
        report.hasHighRisk -> MaterialTheme.colorScheme.onErrorContainer
        report.mediumWarnings.isNotEmpty() -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onSecondaryContainer
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (report.hasHighRisk) Icons.Default.Warning else Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = contentColor
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (report.hasHighRisk) {
                        bi("Kiểm tra Cloud: Có mục rủi ro cao!", "Cloud Audit: High-risk option selected!", lang)
                    } else {
                        bi("Kiểm tra toàn vẹn cấu trúc Cloud Save", "Cloud Save Structural Integrity Audit", lang)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = contentColor
                )
            }
            report.highRiskWarnings.forEach { w ->
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Error, contentDescription = null, tint = contentColor, modifier = Modifier.padding(top = 2.dp).size(15.dp))
                    Text(w, style = MaterialTheme.typography.bodySmall, color = contentColor)
                }
            }
            report.mediumWarnings.forEach { w ->
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Warning, contentDescription = null, tint = contentColor, modifier = Modifier.padding(top = 2.dp).size(15.dp))
                    Text(w, style = MaterialTheme.typography.bodySmall, color = contentColor)
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            report.protections.forEach { p ->
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = contentColor, modifier = Modifier.padding(top = 1.dp).size(14.dp))
                    Text(p, style = MaterialTheme.typography.labelSmall, color = contentColor)
                }
            }
        }
    }
}
