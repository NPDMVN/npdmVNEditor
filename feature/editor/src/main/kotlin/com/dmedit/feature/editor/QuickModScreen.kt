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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SelectAll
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dmedit.core.shell.AppLanguage
import com.dmedit.core.shell.AppLocaleHolder
import com.dmedit.core.shell.HealthSeverity
import com.dmedit.core.shell.HeroOption
import com.dmedit.core.shell.PresetCounts
import com.dmedit.core.shell.QuickModPlan
import com.dmedit.core.shell.QuickModTargets
import com.dmedit.core.shell.QuickRollbackSession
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
    val lang by AppLocaleHolder.language.collectAsStateWithLifecycle()
    val plan = state.plan
    val scan = state.scan
    val busy = state.isApplying || state.isBusyTool

    var showGuideDialog by remember { mutableStateOf(false) }
    var showHeroPickerDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var showCloneUidDialog by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onAppResumed()
    }

    val config = LocalConfiguration.current
    val isCompactWidth = config.screenWidthDp < 440
    val systemDark = isSystemInDarkTheme()
    val isCurrentlyDark = when (state.darkThemeMode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Vibrant Prism Gradient Top App Bar (compact height for landscape phones & emulators!)
        val headerGradient = Brush.horizontalGradient(
            listOf(
                Color(0xFF0284C7),
                Color(0xFF6366F1),
                Color(0xFFC026D3),
                Color(0xFFEC4899)
            )
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(headerGradient)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f))
                ) {
                    Icon(
                        Icons.Default.Bolt,
                        contentDescription = null,
                        tint = Color(0xFFFDE047),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        bi("npdmVNEditor • Sửa Nhanh", "npdmVNEditor • Quick Mod", lang),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (scan.hasRoot) {
                            val fmt = if (scan.preferModernFormat) "AES-256 (.data.new)" else "DES (.data)"
                            val author = bi("Nguyễn Phan Đức Mạnh", "Nguyễn Phan Đức Mạnh", lang)
                            "${scan.packageName} • $fmt • $author"
                        } else {
                            bi(
                                "Chưa có quyền Root • Nguyễn Phan Đức Mạnh",
                                "No Root access • Nguyễn Phan Đức Mạnh",
                                lang
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val headerIconMod = if (isCompactWidth) Modifier.size(38.dp) else Modifier
                AssistChip(
                    onClick = viewModel::toggleLanguage,
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = Color.White.copy(alpha = 0.2f),
                        labelColor = Color.White,
                        leadingIconContentColor = Color.White
                    ),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                    leadingIcon = { Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(lang.shortBadge, maxLines = 1, softWrap = false, fontWeight = FontWeight.SemiBold) }
                )
                IconButton(
                    onClick = { viewModel.toggleDarkTheme(isCurrentlyDark) },
                    modifier = headerIconMod
                ) {
                    Icon(
                        imageVector = if (isCurrentlyDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                        tint = if (isCurrentlyDark) Color(0xFFFDE047) else Color.White,
                        contentDescription = if (isCurrentlyDark) {
                            bi("Chuyển sang giao diện Sáng", "Switch to Light Mode", lang)
                        } else {
                            bi("Chuyển sang giao diện Tối", "Switch to Dark Mode", lang)
                        }
                    )
                }
                IconButton(onClick = { showGuideDialog = true }, modifier = headerIconMod) {
                    Icon(
                        Icons.Default.Info,
                        tint = Color.White,
                        contentDescription = bi("Ghi chú & Lưu ý quan trọng", "Notes & Guide", lang)
                    )
                }
                IconButton(
                    onClick = { viewModel.rescan(followActiveAccount = true) },
                    enabled = !busy,
                    modifier = headerIconMod
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        tint = Color.White,
                        contentDescription = bi("Quét lại save & đồng bộ UID", "Rescan save & sync UID", lang)
                    )
                }
            }
        }

        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        state.errorMessage?.let { err ->
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = err,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
        state.statusMessage?.let { msg ->
            Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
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
                    if (state.lastApplySucceeded && scan.packageName.isNotBlank()) {
                        TextButton(onClick = viewModel::launchSoulKnight) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(bi("Mở Game", "Launch", lang), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // Main Scrollable Content (includes Presets, Account UID Selector, Quick Tools & Checklists)
        if (state.isScanning) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Control Panel Card: Presets + UID Selector + Quick Tools + Detected Files
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val emeraldAccent = if (isCurrentlyDark) Color(0xFF34D399) else Color(0xFF059669)
                        val cyanAccent = if (isCurrentlyDark) Color(0xFF22D3EE) else Color(0xFF0284C7)
                        val magentaAccent = if (isCurrentlyDark) Color(0xFFE879F9) else Color(0xFFA21CAF)
                        val roseAccent = if (isCurrentlyDark) Color(0xFFFB7185) else Color(0xFFE11D48)

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AssistChip(
                                onClick = viewModel::selectNoIapSafe,
                                enabled = !busy,
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = emeraldAccent.copy(alpha = 0.14f),
                                    labelColor = emeraldAccent,
                                    leadingIconContentColor = emeraldAccent
                                ),
                                border = BorderStroke(1.dp, emeraldAccent.copy(alpha = 0.45f)),
                                leadingIcon = { Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text(bi("No-IAP (Nick chính)", "No-IAP (Main Acc)", lang), fontWeight = FontWeight.Medium) }
                            )
                            AssistChip(
                                onClick = viewModel::selectCloudSafe,
                                enabled = !busy,
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = cyanAccent.copy(alpha = 0.14f),
                                    labelColor = cyanAccent,
                                    leadingIconContentColor = cyanAccent
                                ),
                                border = BorderStroke(1.dp, cyanAccent.copy(alpha = 0.45f)),
                                leadingIcon = { Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text(bi("Chuẩn Cloud", "Cloud Safe", lang), fontWeight = FontWeight.Medium) }
                            )
                            AssistChip(
                                onClick = viewModel::selectAllMax,
                                enabled = !busy,
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = magentaAccent.copy(alpha = 0.14f),
                                    labelColor = magentaAccent,
                                    leadingIconContentColor = magentaAccent
                                ),
                                border = BorderStroke(1.dp, magentaAccent.copy(alpha = 0.45f)),
                                leadingIcon = { Icon(Icons.Default.SelectAll, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text("Full Offline", fontWeight = FontWeight.Medium) }
                            )
                            AssistChip(
                                onClick = viewModel::selectNone,
                                enabled = !busy,
                                colors = AssistChipDefaults.assistChipColors(
                                    containerColor = roseAccent.copy(alpha = 0.12f),
                                    labelColor = roseAccent,
                                    leadingIconContentColor = roseAccent
                                ),
                                border = BorderStroke(1.dp, roseAccent.copy(alpha = 0.4f)),
                                leadingIcon = { Icon(Icons.Default.Deselect, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text(bi("Bỏ chọn", "Clear All", lang)) }
                            )
                        }

                        if (scan.availableUids.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = bi("Tài khoản UID:", "Account UID:", lang),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                                scan.availableUids.forEach { uid ->
                                    val isLiveActive = uid.isNotBlank() && uid.equals(scan.detectedActiveUid, ignoreCase = true)
                                    val chipLabel = when {
                                        uid.isBlank() -> bi("Khách (không UID)", "Guest (no UID)", lang)
                                        isLiveActive && scan.availableUids.size > 1 -> bi("UID $uid (Đang dùng)", "UID $uid (Active)", lang)
                                        else -> "UID $uid"
                                    }
                                    FilterChip(
                                        selected = uid.equals(scan.selectedUid, ignoreCase = true),
                                        onClick = { viewModel.selectUid(uid) },
                                        enabled = !busy,
                                        label = { Text(chipLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                            if (scan.selectedUid.isNotBlank()) {
                                val isManualDifferentFromActive = scan.detectedActiveUid.isNotBlank() &&
                                    !scan.selectedUid.equals(scan.detectedActiveUid, ignoreCase = true)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isManualDifferentFromActive) Icons.Default.Warning else Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = if (isManualDifferentFromActive) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (isManualDifferentFromActive) {
                                            bi(
                                                "Đang chọn thủ công UID ${scan.selectedUid} (game đang đăng nhập UID ${scan.detectedActiveUid} — bấm Làm mới để tự chuyển)",
                                                "Manually selected UID ${scan.selectedUid} (game is signed in as UID ${scan.detectedActiveUid} — tap Refresh to sync)",
                                                lang
                                            )
                                        } else {
                                            bi(
                                                "Khóa chặt theo UID ${scan.selectedUid} — tuyệt đối KHÔNG sửa các file mặc định không có UID",
                                                "Locked strictly to UID ${scan.selectedUid} — NEVER touches default no-UID files",
                                                lang
                                            )
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isManualDifferentFromActive) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AssistChip(
                                onClick = viewModel::runHealthCheck,
                                enabled = scan.hasRoot && !busy,
                                leadingIcon = { Icon(Icons.Default.HealthAndSafety, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text(bi("Khám sức khỏe Save", "Save Health Check", lang)) }
                            )
                            AssistChip(
                                onClick = { showCloneUidDialog = true },
                                enabled = scan.hasRoot && scan.selectedUid.isNotBlank() && !busy,
                                leadingIcon = { Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text(bi("Chuyển / Nhập UID", "Clone / Import UID", lang)) }
                            )
                            AssistChip(
                                onClick = { showHistoryDialog = true },
                                enabled = !busy,
                                leadingIcon = { Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text(bi("Lịch sử hoàn tác (${state.rollbackHistory.size})", "Rollback History (${state.rollbackHistory.size})", lang)) }
                            )
                            AssistChip(
                                onClick = viewModel::launchSoulKnight,
                                enabled = scan.packageName.isNotBlank() && !busy,
                                leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                label = { Text(bi("Mở Soul Knight", "Launch Soul Knight", lang)) }
                            )
                        }

                        DetectedFilesStrip(targets = scan.targets, lang = lang)
                    }
                }

                ImportantNotesCard(
                    selectedUid = scan.selectedUid,
                    targets = scan.targets,
                    autoCreateEnabled = plan.autoCreateMissingModeFiles,
                    lang = lang,
                    onOpenFullGuide = { showGuideDialog = true }
                )

                if (isWideScreen) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            HeroesAndRoomCard(
                                plan = plan,
                                totalHeroesCount = scan.availableHeroes.size.coerceAtLeast(42),
                                totalPetsCount = scan.availablePetsCount.coerceAtLeast(58),
                                enabled = !busy,
                                lang = lang,
                                onUpdate = viewModel::updatePlan,
                                onOpenHeroPicker = { showHeroPickerDialog = true }
                            )
                            CurrenciesCard(plan, !busy, lang, viewModel::updatePlan)
                        }
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            InventoryAndGearCard(plan, scan.presetCounts, !busy, lang, viewModel::updatePlan)
                            WeaponsAndModesCard(plan, scan.presetCounts, !busy, lang, viewModel::updatePlan)
                        }
                    }
                } else {
                    HeroesAndRoomCard(
                        plan = plan,
                        totalHeroesCount = scan.availableHeroes.size.coerceAtLeast(42),
                        totalPetsCount = scan.availablePetsCount.coerceAtLeast(58),
                        enabled = !busy,
                        lang = lang,
                        onUpdate = viewModel::updatePlan,
                        onOpenHeroPicker = { showHeroPickerDialog = true }
                    )
                    CurrenciesCard(plan, !busy, lang, viewModel::updatePlan)
                    InventoryAndGearCard(plan, scan.presetCounts, !busy, lang, viewModel::updatePlan)
                    WeaponsAndModesCard(plan, scan.presetCounts, !busy, lang, viewModel::updatePlan)
                }

                CloudSafetyAuditCard(plan = plan, lang = lang)

                if (state.progressLogs.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(bi("Nhật ký áp dụng", "Execution Log", lang), style = MaterialTheme.typography.titleSmall)
                            HorizontalDivider()
                            state.progressLogs.forEach { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }

        // Responsive Sticky Bottom Action Bar with Vibrant Prism Gradient Apply Button
        val canApply = scan.hasRoot && !state.isScanning && !busy && plan.selectedCount > 0
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xFF06B6D4),
                                    Color(0xFF6366F1),
                                    Color(0xFFD946EF),
                                    Color(0xFFF59E0B)
                                )
                            )
                        )
                )
                if (isCompactWidth) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        FilterChip(
                            selected = plan.autoCreateSkdbBackup,
                            onClick = { viewModel.updatePlan { it.copy(autoCreateSkdbBackup = !it.autoCreateSkdbBackup) } },
                            enabled = !busy,
                            label = { Text(bi("Backup .skdb", "Auto .skdb", lang), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
                        )
                        if (state.rollbackHistory.isNotEmpty()) {
                            OutlinedButton(
                                onClick = viewModel::rollbackLatestSession,
                                enabled = !busy
                            ) {
                                Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(bi("Hoàn tác", "Rollback", lang), maxLines = 1, softWrap = false)
                            }
                        }
                        VibrantApplyButton(
                            label = bi("Áp dụng (${plan.selectedCount})", "Apply (${plan.selectedCount})", lang),
                            enabled = canApply,
                            onClick = viewModel::applySelected
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        FilterChip(
                            selected = plan.autoCreateSkdbBackup,
                            onClick = { viewModel.updatePlan { it.copy(autoCreateSkdbBackup = !it.autoCreateSkdbBackup) } },
                            enabled = !busy,
                            label = { Text(bi("Tự backup .skdb", "Auto .skdb", lang), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        if (state.rollbackHistory.isNotEmpty()) {
                            OutlinedButton(
                                onClick = viewModel::rollbackLatestSession,
                                enabled = !busy
                            ) {
                                Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(bi("Hoàn tác", "Rollback", lang), maxLines = 1, softWrap = false)
                            }
                        }
                        VibrantApplyButton(
                            label = bi("Áp dụng (${plan.selectedCount})", "Apply (${plan.selectedCount})", lang),
                            enabled = canApply,
                            onClick = viewModel::applySelected
                        )
                    }
                }
            }
        }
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
            isBusy = busy,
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

    if (showHistoryDialog) {
        RollbackHistoryDialog(
            sessions = state.rollbackHistory,
            lang = lang,
            onRestore = { session ->
                showHistoryDialog = false
                viewModel.rollbackSession(session)
            },
            onDismiss = { showHistoryDialog = false }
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

@Composable
private fun ImportantNotesCard(
    selectedUid: String,
    targets: QuickModTargets,
    autoCreateEnabled: Boolean,
    lang: AppLanguage,
    onOpenFullGuide: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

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
                        "Lưu ý & Miễn trừ trách nhiệm (bấm để ${if (expanded) "thu gọn" else "xem"})",
                        "Notes & Disclaimer (tap to ${if (expanded) "collapse" else "view"})",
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
            if (expanded) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text(
                    bi(
                        "• Cách dùng nhanh: Đăng nhập game → chọn mục cần sửa → bấm 'Áp dụng' → mở game chơi.",
                        "• Quick steps: Sign in to the game → pick options → tap 'Apply' → launch game.",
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
                        "npdmVNEditor v1.3.2 (Soul Knight 8.8.1) • Được tạo bởi Nguyễn Phan Đức Mạnh",
                        "npdmVNEditor v1.3.2 (Soul Knight 8.8.1) • Created by Nguyễn Phan Đức Mạnh",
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
                        "1. Mở Soul Knight, đăng nhập tài khoản trước rồi thoát game.\n" +
                            "2. Mở npdmVNEditor, chọn gói phù hợp ('No-IAP' cho nick chính hoặc 'Full Offline' để mở hết).\n" +
                            "3. Bấm 'Áp dụng' rồi mở game chơi. Nếu muốn quay lại như cũ, bấm 'Hoàn tác'.",
                        "1. Open Soul Knight, sign in to your account, then close the game.\n" +
                            "2. Open npdmVNEditor and pick a preset ('No-IAP' for main account or 'Full Offline' to unlock all).\n" +
                            "3. Tap 'Apply' and launch the game. Tap 'Rollback' anytime to restore.",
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
                        "• Luôn dùng tab Sửa Nhanh để app tự chọn đúng tài khoản (UID hiện tại: ${selectedUid.ifBlank { "chưa phát hiện" }}).\n" +
                            "• Không tự ý sửa các tệp tô đỏ 'DATA MẶC ĐỊNH' ở tab Tệp Save.\n" +
                            "• Không nên chỉnh Cá khô (Fish Chips) vì đây là tiền nạp thật.\n" +
                            "• Nên chạy 'Khám sức khỏe Save' trước khi tải dữ liệu lên Cloud.",
                        "• Use Quick Mod so the app locks onto your exact account (current UID: ${selectedUid.ifBlank { "none" }}).\n" +
                            "• Do not edit red-flagged 'DEFAULT DATA' files in Save Files.\n" +
                            "• Avoid modifying Fish Chips (real-money currency).\n" +
                            "• Run 'Save Health Check' before uploading to Cloud.",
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
    sessions: List<QuickRollbackSession>,
    lang: AppLanguage,
    onRestore: (QuickRollbackSession) -> Unit,
    onDismiss: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.History, contentDescription = null) },
        title = { Text(bi("Lịch sử hoàn tác bền vững (${sessions.size})", "Persistent Rollback History (${sessions.size})", lang)) },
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
                        ListItem(
                            headlineContent = { Text(s.summary, style = MaterialTheme.typography.bodyMedium) },
                            supportingContent = {
                                Text(
                                    "${fmt.format(Date(s.timestampMs))} • UID ${s.uid.ifBlank { bi("Khách", "Guest", lang) }} • ${s.entries.size} ${bi("tệp", "files", lang)}",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            trailingContent = {
                                TextButton(onClick = { onRestore(s) }) {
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
private fun VibrantApplyButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val gradient = Brush.horizontalGradient(
        if (enabled) {
            listOf(Color(0xFF06B6D4), Color(0xFF6366F1), Color(0xFFEC4899))
        } else {
            listOf(
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
            )
        }
    )
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            contentColor = Color.White,
            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        ),
        contentPadding = PaddingValues(0.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .background(gradient, shape = RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(label, maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun VibrantGroupCard(
    accentStart: Color,
    accentEnd: Color,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, accentStart.copy(alpha = 0.42f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Brush.horizontalGradient(listOf(accentStart, accentEnd)))
            )
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                content = content
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroesAndRoomCard(
    plan: QuickModPlan,
    totalHeroesCount: Int,
    totalPetsCount: Int,
    enabled: Boolean,
    lang: AppLanguage,
    onUpdate: ((QuickModPlan) -> QuickModPlan) -> Unit,
    onOpenHeroPicker: () -> Unit
) {
    val accent = Color(0xFF06B6D4)
    VibrantGroupCard(accentStart = accent, accentEnd = Color(0xFF3B82F6)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    bi("1. Tướng, Skin, Kỹ năng & Phòng khách", "1. Heroes, Skins, Skills & Living Room", lang),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    bi("Tự động đồng bộ game.data ↔ playerprefs.xml", "Auto-synced game.data ↔ playerprefs.xml", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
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
            CheckRow(bi("Mở khóa Nhân vật ($scopeSuffix)", "Unlock Heroes ($scopeSuffix)", lang), plan.unlockHeroes, enabled) {
                onUpdate { p -> p.copy(unlockHeroes = it) }
            }
            CheckRow(
                bi("Nâng cấp Max cấp độ nhân vật (Lv.7 chuẩn game)", "Upgrade Hero Levels to Max (Legit Lv.7)", lang),
                plan.maxHeroLevels,
                enabled
            ) {
                onUpdate { p -> p.copy(maxHeroLevels = it, heroLevelTarget = 7) }
            }
            CheckRow(
                label = when {
                    plan.gemSkinsOnly -> bi(
                        "Mở khóa Skin mua bằng Gems — No-IAP ($scopeSuffix)",
                        "Unlock Gem-Only Skins — No-IAP ($scopeSuffix)",
                        lang
                    )
                    else -> bi(
                        "Mở khóa Full 100% toàn bộ Skin tướng ($scopeSuffix)",
                        "Unlock Full 100% Hero Skins ($scopeSuffix)",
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
                    bi("Chỉ mở skin mua bằng Gems (No-IAP, bỏ qua skin nạp tiền)", "Gem skins only (No-IAP, skip paid/negative skins)", lang),
                    plan.gemSkinsOnly,
                    enabled
                ) {
                    onUpdate { p -> p.copy(gemSkinsOnly = it, skipRestrictedSkins = if (it) true else p.skipRestrictedSkins) }
                }
                if (!plan.gemSkinsOnly) {
                    SubCheckRow(
                        bi("Chỉ mở skin cơ bản (bỏ qua slot 0 / ≤ -6)", "Basic skins only (skip 0 / ≤ -6 slots)", lang),
                        plan.skipRestrictedSkins,
                        enabled
                    ) {
                        onUpdate { p -> p.copy(skipRestrictedSkins = it) }
                    }
                }
            }
            CheckRow(bi("Mở khóa Full Kỹ năng 1/2/3 ($scopeSuffix)", "Unlock All Skills 1/2/3 ($scopeSuffix)", lang), plan.unlockSkills, enabled) {
                onUpdate { p -> p.copy(unlockSkills = it) }
            }
            CheckRow(bi("Mở khóa Full $totalPetsCount Thú cưng", "Unlock All $totalPetsCount Pets", lang), plan.unlockPets, enabled) {
                onUpdate { p -> p.copy(unlockPets = it) }
            }
            CheckRow(bi("Bật Thẻ Hồi Sinh Miễn Phí (rebornCard)", "Enable Free Revive Card (rebornCard)", lang), plan.enableRebornCard, enabled) {
                onUpdate { p -> p.copy(enableRebornCard = it) }
            }
            CheckRow(bi("Nâng Max cấp 5 toàn bộ 5 đồ Phòng khách", "Max Level 5 All 5 Living Room Furniture", lang), plan.maxRoomObjects, enabled) {
                onUpdate { p -> p.copy(maxRoomObjects = it) }
            }
    }
}

@Composable
private fun CurrenciesCard(
    plan: QuickModPlan,
    enabled: Boolean,
    lang: AppLanguage,
    onUpdate: ((QuickModPlan) -> QuickModPlan) -> Unit
) {
    val accent = Color(0xFFF59E0B)
    VibrantGroupCard(accentStart = accent, accentEnd = Color(0xFFEA580C)) {
        Text(
            bi("2. Tiền tệ (tích ô nào mới sửa ô đó)", "2. Currencies (only checked fields are edited)", lang),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = accent
        )
        Spacer(modifier = Modifier.height(4.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            CurrencyCheckRow(
                label = bi("Đá quý (Gems)", "Gems", lang),
                checked = plan.editGems,
                value = plan.gemsValue,
                maxValue = SoulKnightQuickPatchEngine.MAX_GEMS,
                enabled = enabled,
                onChecked = { c -> onUpdate { it.copy(editGems = c) } },
                onValue = { v -> onUpdate { it.copy(gemsValue = v) } }
            )
            CurrencyCheckRow(
                label = bi("Cá khô / Fish Chips (Rủi ro cao — tiền IAP)", "Fish Chips (High Risk — IAP Currency)", lang),
                checked = plan.editFishChips,
                value = plan.fishChipsValue,
                maxValue = SoulKnightQuickPatchEngine.MAX_FISH_CHIPS,
                enabled = enabled,
                onChecked = { c -> onUpdate { it.copy(editFishChips = c) } },
                onValue = { v -> onUpdate { it.copy(fishChipsValue = v) } }
            )
            CurrencyCheckRow(
                label = bi("Xu Mùa giải (Season Coin)", "Season Coins", lang),
                checked = plan.editSeasonCoins,
                value = plan.seasonCoinsValue,
                maxValue = SoulKnightQuickPatchEngine.MAX_SEASON_COINS,
                enabled = enabled,
                onChecked = { c -> onUpdate { it.copy(editSeasonCoins = c) } },
                onValue = { v -> onUpdate { it.copy(seasonCoinsValue = v) } }
            )
            CurrencyCheckRow(
                label = bi("Tiền Sắt Đảo Điên (Escape Money)", "Escape Iron Money", lang),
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
    plan: QuickModPlan,
    counts: PresetCounts,
    enabled: Boolean,
    lang: AppLanguage,
    onUpdate: ((QuickModPlan) -> QuickModPlan) -> Unit
) {
    val accent = Color(0xFF10B981)
    VibrantGroupCard(accentStart = accent, accentEnd = Color(0xFF14B8A6)) {
        Text(
            bi("3. Kho đồ, Bản vẽ, Trang sức & Vườn", "3. Inventory, Blueprints, Jewelry & Garden", lang),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = accent
        )
        Text(
            bi("Tự sửa đúng tệp item_data theo UID & định dạng (.data.new / .data)", "Auto-targets UID item_data & format (.data.new / .data)", lang),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
            CheckRow(
                bi(
                    "Nạp Full ${counts.materials} Nguyên liệu, Mảnh phép, Mảnh skin, Cơ giáp & Băng nhạc (x${plan.materialQty})",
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
                bi("Nạp Full ${counts.seeds} Hạt giống vườn (x${plan.seedQty})", "Add All ${counts.seeds} Garden Seeds (x${plan.seedQty})", lang),
                plan.fullSeeds,
                enabled
            ) {
                onUpdate { p -> p.copy(fullSeeds = it) }
            }
            CheckRow(
                bi("Nạp & Mở khóa Full ${counts.blueprints} Bản vẽ (Researched)", "Unlock All ${counts.blueprints} Blueprints (Researched)", lang),
                plan.fullBlueprints,
                enabled
            ) {
                onUpdate { p -> p.copy(fullBlueprints = it) }
            }
            CheckRow(
                bi("Nạp Full ${counts.tickets} Phiếu vũ khí/hệ số (x${plan.ticketQty})", "Add All ${counts.tickets} Vouchers & Tickets (x${plan.ticketQty})", lang),
                plan.fullTickets,
                enabled
            ) {
                onUpdate { p -> p.copy(fullTickets = it) }
            }
            CheckRow(
                bi("Mở khóa Full 6 Ô Vườn, Xe Máy & Đòn tay không", "Unlock All 6 Garden Plots, Motorcycle & Bare-Hand Styles", lang),
                plan.unlockGardenAndMoto,
                enabled
            ) {
                onUpdate { p -> p.copy(unlockGardenAndMoto = it) }
            }
            CheckRow(
                bi("Mở khóa Full ${counts.mythicWeapons} Vũ khí Thần thoại cấp 3", "Unlock All ${counts.mythicWeapons} Mythic Weapons (Lv.3)", lang),
                plan.fullMythicWeapons,
                enabled
            ) {
                onUpdate { p -> p.copy(fullMythicWeapons = it) }
            }
            CheckRow(
                bi("Mở khóa Full ${counts.jewelry} Trang sức (độ bền chuẩn 100)", "Unlock All ${counts.jewelry} Jewelry (Legit Durability 100)", lang),
                plan.fullJewelry,
                enabled
            ) {
                onUpdate { p -> p.copy(fullJewelry = it) }
            }
    }
}

@Composable
private fun WeaponsAndModesCard(
    plan: QuickModPlan,
    counts: PresetCounts,
    enabled: Boolean,
    lang: AppLanguage,
    onUpdate: ((QuickModPlan) -> QuickModPlan) -> Unit
) {
    val forgeVi = String.format(Locale.GERMAN, "%,d", counts.forgeWeapons)
    val forgeEn = String.format(Locale.US, "%,d", counts.forgeWeapons)
    val accent = Color(0xFFA855F7)
    VibrantGroupCard(accentStart = accent, accentEnd = Color(0xFFEC4899)) {
        Text(
            bi("4. Màn chơi, Chế độ, Vũ khí & Mùa giải", "4. Stages, Modes, Weapons & Seasons", lang),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = accent
        )
        Text(
            bi("Tự động mở khóa các màn/chế độ & vá từng file chuyên biệt đúng UID", "Auto-unlocks modes/stages & patches UID shard files", lang),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(4.dp))
            CheckRow(
                bi(
                    "Mở Full Chế độ chơi, Sảnh & Độ khó (Badass, Boss Rush, Cội Nguồn, Ma Trận, Tier 1–3)",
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
                    "Mở Full ${counts.escapeScenes} Bản đồ, ${counts.escapeBeacons} Trụ, ${counts.escapeHeroes} Tướng, ${counts.escapeNpcs} NPC & ${counts.escapeUpgrades} Nâng cấp Đảo Điên (Escape)",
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
                    "Mở khóa Full ${counts.escapeCraftBlueprints} Bản vẽ chế tạo Workshop Đảo Điên",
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
                    "Tự khởi tạo file Đảo Điên / Quái vật / Hiệu ứng nếu nick mới chưa có",
                    "Auto-create missing Escape / Monster Rise / Misc files for fresh accounts",
                    lang
                ),
                plan.autoCreateMissingModeFiles,
                enabled
            ) {
                onUpdate { p -> p.copy(autoCreateMissingModeFiles = it) }
            }
            CheckRow(
                bi("Mở Full ${counts.weaponEvolutions} Vũ khí Tiến hóa & Skin vũ khí", "Unlock All ${counts.weaponEvolutions} Weapon Evolutions & Weapon Skins", lang),
                plan.fullWeaponEvolutions,
                enabled
            ) {
                onUpdate { p -> p.copy(fullWeaponEvolutions = it) }
            }
            CheckRow(
                bi("Mở Rèn & Sổ tay Full $forgeVi Vũ khí (Bàn Rèn + Hầm ≥ 8 lần)", "Unlock All $forgeEn Weapons in Forge Table & Cellar (≥ 8 pickups)", lang),
                plan.unlockAllForgeWeapons,
                enabled
            ) {
                onUpdate { p -> p.copy(unlockAllForgeWeapons = it) }
            }
            CheckRow(
                bi("Nạp Full ${counts.seasonChips} Chip Lv.10 + Kỹ năng Mùa giải", "Max All ${counts.seasonChips} Season Chips (Lv.10) + Season Skills", lang),
                plan.fullSeasonChipsAndSkills,
                enabled
            ) {
                onUpdate { p -> p.copy(fullSeasonChipsAndSkills = it) }
            }
            CheckRow(
                bi("Mở rộng Túi/Kho/Két Đảo Điên (70 / 320 / 2 — chuẩn game)", "Expand Escape Storage (70 Bag / 320 Warehouse / 2 Safe)", lang),
                plan.expandEscapeStorage,
                enabled
            ) {
                onUpdate { p -> p.copy(expandEscapeStorage = it) }
            }
            CheckRow(
                bi("Nạp Full ${counts.monsters} Quái vật Lv.5, ${counts.emblems} Ấn ký Lv.8 & ${counts.monsterStages} Màn Quái vật", "Max ${counts.monsters} Monsters (Lv.5), ${counts.emblems} Emblems (Lv.8) & ${counts.monsterStages} Monster Rise Stages", lang),
                plan.fullMonsterRise,
                enabled
            ) {
                onUpdate { p -> p.copy(fullMonsterRise = it) }
            }
            CheckRow(
                bi("Mở khóa Full ${counts.killEffects} Hiệu ứng kết liễu (misc_data)", "Unlock All ${counts.killEffects} Kill Effects (misc_data)", lang),
                plan.fullKillEffects,
                enabled
            ) {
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
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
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
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(start = 16.dp, top = 2.dp, bottom = 2.dp)
    ) {
        Icon(
            Icons.Default.SubdirectoryArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Checkbox(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
        Text(text = label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SectionHeaderRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = tint)
    }
}

@Composable
private fun CurrencyCheckRow(
    label: String,
    checked: Boolean,
    value: Long,
    maxValue: Long,
    enabled: Boolean,
    onChecked: (Boolean) -> Unit,
    onValue: (Long) -> Unit
) {
    var text by remember(value) { mutableStateOf(value.toString()) }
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
        OutlinedTextField(
            value = text,
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }
                if (digits.isEmpty()) {
                    text = ""
                } else {
                    val parsed = digits.toLongOrNull() ?: maxValue
                    val clamped = parsed.coerceIn(0L, maxValue)
                    text = clamped.toString()
                    onValue(clamped)
                }
            },
            enabled = enabled && checked,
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
