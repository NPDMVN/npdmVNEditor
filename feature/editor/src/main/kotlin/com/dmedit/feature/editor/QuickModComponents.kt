package com.dmedit.feature.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dmedit.core.shell.*

@Composable
internal fun EditorHeader(lang: AppLanguage, dark: Boolean, onLanguage: () -> Unit, onTheme: () -> Unit, onGuide: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val small = LocalConfiguration.current.let { it.screenWidthDp / it.fontScale < 365 }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp).heightIn(min = if (LocalConfiguration.current.screenHeightDp < 480) 50.dp else 60.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (!small) {
            Box(Modifier.size(34.dp).background(colors.primary, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SportsEsports, null, Modifier.size(25.dp), tint = colors.onPrimary)
            }
            Spacer(Modifier.width(9.dp))
        }
        Text("npdmVNEditor", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
            fontSize = if (small) 17.sp else 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.55).sp)
        TextButton(onClick = onLanguage, contentPadding = PaddingValues(horizontal = 6.dp),
            modifier = Modifier.widthIn(min = 48.dp), colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant)) {
            Icon(Icons.Rounded.Language, null, Modifier.size(18.dp))
            Spacer(Modifier.width(4.dp))
            Text(lang.shortBadge, fontWeight = FontWeight.SemiBold)
        }
        IconButton(onClick = onTheme) {
            Icon(if (dark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                if (dark) bi("Giao diện sáng", "Light theme", lang) else bi("Giao diện tối", "Dark theme", lang),
                tint = colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = onGuide) {
            Icon(Icons.AutoMirrored.Rounded.HelpOutline, bi("Hướng dẫn", "Guide", lang), tint = colors.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GameBanner(scan: QuickModScanResult, lang: AppLanguage, scanning: Boolean, busy: Boolean,
                        onInfo: () -> Unit, onSelectPackage: (String) -> Unit, onRefresh: () -> Unit,
                        uidListExpanded: Boolean, onToggleUids: () -> Unit) {
    val compact = LocalConfiguration.current.screenHeightDp < 480
    val ready = scan.hasRoot && scan.packageName.isNotEmpty()
    val text = when {
        scanning -> bi("Đang quét…", "Scanning…", lang)
        !scan.hasRoot -> bi("Chưa có Root", "No root access", lang)
        !ready -> bi("Chưa tìm thấy game", "Game unavailable", lang)
        scan.selectedUid.isBlank() -> bi("Khách", "Guest", lang)
        scan.selectedUid.equals(scan.detectedActiveUid, true) ->
            "UID ${scan.selectedUid}" + bi(" · Đang dùng", " · Active", lang)
        else -> "UID ${scan.selectedUid}"
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))) {
        TwilightBanner(Modifier.matchParentSize())
        Column(Modifier.padding(horizontal = 18.dp, vertical = if (compact) 8.dp else 14.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Soul Knight", Modifier.align(Alignment.CenterVertically), color = Color.White,
                    fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.5).sp)
                if (scan.selectedPackage.isNotBlank()) {
                    val canSwitch = scan.installedPackages.size > 1
                    var expanded by remember(scan.selectedPackage) { mutableStateOf(false) }
                    Box(Modifier.align(Alignment.CenterVertically)) {
                        Row(Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x770F1642))
                            .clickable(enabled = canSwitch && !scanning && !busy, role = Role.Button) { expanded = true }
                            .padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(gameEditionLabel(scan.selectedPackage, lang), color = Color.White,
                                style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false)
                            if (canSwitch) Icon(Icons.Rounded.ArrowDropDown, bi("Đổi bản game", "Switch edition", lang),
                                Modifier.size(20.dp), tint = Color.White)
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            scan.installedPackages.forEach { pkg ->
                                DropdownMenuItem(text = { Text(gameEditionLabel(pkg, lang)) },
                                    trailingIcon = { if (pkg == scan.selectedPackage) Icon(Icons.Rounded.Check, null) },
                                    onClick = { expanded = false; onSelectPackage(pkg) })
                            }
                        }
                    }
                }
                scan.installedGameVersion?.let { ver ->
                    val warnBadge = !ver.canWrite
                    val badgeText = if (warnBadge) "v${ver.versionName}!" else "v${ver.versionName}"
                    Box(
                        Modifier
                            .align(Alignment.CenterVertically)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (warnBadge) Color(0x887A2E00) else Color(0x550F1642))
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Text(
                            badgeText,
                            color = if (warnBadge) Color(0xFFFFD180) else Color(0xFFE6E6FF),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable(enabled = !scanning, onClick = onInfo)
                .heightIn(min = 36.dp).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(if (ready) Color(0xFF5DE0B5) else Color(0xFFFFC968), CircleShape))
                Spacer(Modifier.width(7.dp))
                Text(
                    text,
                    Modifier.weight(1f, fill = false),
                    color = Color(0xFFF2F1FF),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Rounded.Info, bi("Chi tiết trạng thái", "Status details", lang),
                    Modifier.size(16.dp), tint = Color(0xFFCECFF7))
            }
            Spacer(Modifier.height(5.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BannerButton(Icons.Rounded.Refresh, bi("Quét lại", "Rescan", lang), !scanning && !busy, onRefresh)
                if (scan.availableUids.size > 1) {
                    BannerButton(
                        if (uidListExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        if (uidListExpanded) bi("Ẩn UID cũ", "Hide old UIDs", lang)
                        else bi("Hiện UID cũ", "Show old UIDs", lang),
                        !scanning && !busy, onToggleUids
                    )
                }
            }
        }
    }
}

@Composable
private fun BannerButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = .16f),
            contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = .8f)),
        border = BorderStroke(1.dp, Color.White.copy(alpha = .25f))) {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun ToolShortcuts(
    lang: AppLanguage, scan: QuickModScanResult, busy: Boolean, blocked: Boolean,
    onHealth: () -> Unit, onUid: () -> Unit, onHistory: () -> Unit, onLaunch: () -> Unit
) {
    val ready = scan.hasRoot && scan.packageName.isNotBlank() && !busy
    Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Shortcut(Icons.Rounded.HealthAndSafety, bi("Kiểm tra", "Check", lang), ready, onHealth)
            Shortcut(Icons.Rounded.SwapHoriz, bi("Chuyển UID", "Transfer", lang),
                ready && !blocked && scan.installedGameVersion?.canWrite == true && scan.selectedUid.isNotBlank(), onUid)
            Shortcut(Icons.Rounded.History, bi("Lịch sử", "History", lang), !busy, onHistory)
            Shortcut(Icons.Rounded.PlayArrow, bi("Mở game", "Launch", lang), ready && !blocked, onLaunch)
        }
    }
}

@Composable
private fun RowScope.Shortcut(icon: ImageVector, label: String, enabled: Boolean, action: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable(enabled = enabled, role = Role.Button, onClick = action)
        .padding(vertical = 10.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(24.dp), tint = if (enabled) colors.primary else colors.outline)
        Spacer(Modifier.height(5.dp))
        Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
            color = if (enabled) colors.onSurface else colors.onSurfaceVariant)
    }
}

enum class Preset { NO_IAP, CLOUD, OFFLINE }

@Composable
internal fun PresetPicker(lang: AppLanguage, state: QuickModUiState, busy: Boolean, viewModel: QuickModViewModel) {
    val colors = MaterialTheme.colorScheme
    val compact = LocalConfiguration.current.let { it.screenWidthDp / it.fontScale < 360 }
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(bi("Cấu hình nhanh", "Presets", lang), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                fontSize = 18.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = viewModel::selectNone, enabled = !busy && state.plan.selectedCount > 0,
                contentPadding = PaddingValues(horizontal = 4.dp)) {
                Icon(Icons.Rounded.Deselect, null, Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(bi("Bỏ chọn", "Clear all", lang))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PresetTile(Icons.Rounded.Shield, "No-IAP", colors.secondary, state.preset == Preset.NO_IAP,
                !busy, viewModel::selectNoIapSafe)
            PresetTile(Icons.Rounded.Cloud, if (compact) "Cloud" else bi("Chuẩn Cloud", "Cloud", lang), colors.primary,
                state.preset == Preset.CLOUD, !busy, viewModel::selectCloudSafe)
            PresetTile(Icons.Rounded.Bolt, if (compact) "Offline" else "Full Offline", colors.tertiary, state.preset == Preset.OFFLINE,
                !busy, viewModel::selectAllMax)
        }
        val description = when (state.preset) {
            Preset.NO_IAP -> bi("Giữ nguyên vật phẩm trả phí và 6 mục kiểm tra quyền sở hữu 8.9.0. Chỉ mở trang phục mua bằng đá quý.",
                "Keeps paid items and the 6 server-verified 8.9.0 items unchanged. Only unlocks gem skins.", lang)
            Preset.CLOUD -> bi("Mở nhân vật, trang phục, vũ khí và tài nguyên; giữ nguyên Cá khô và bỏ qua 6 mục Thời Trang Rực Rỡ bị kiểm tra trực tuyến.",
                "Unlocks heroes, skins, weapons and resources; keeps Fish Chips unchanged and skips the 6 server-verified Shining Wardrobe items.", lang)
            Preset.OFFLINE -> bi("Mở toàn bộ nhân vật, trang bị, chế độ chơi và cả 6 mục sự kiện 8.9.0 để chơi ngoại tuyến.",
                "Unlocks all heroes, gear, modes and the 6 8.9.0 event items for offline play.", lang)
            null -> null
        }
        if (description != null) Text(description, color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun RowScope.PresetTile(icon: ImageVector, label: String, tint: Color, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(selected = selected, onClick = onClick, enabled = enabled, modifier = Modifier.weight(1f),
        shape = MaterialTheme.shapes.medium, color = if (selected) colors.primaryContainer else colors.surface,
        border = if (selected) BorderStroke(1.5.dp, colors.primary) else BorderStroke(1.dp, colors.outlineVariant)) {
        Box {
            Column(Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 13.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(38.dp).background(tint.copy(alpha = .11f), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(24.dp), tint = tint)
                }
                Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurface, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)
            }
            if (selected) Icon(Icons.Rounded.CheckCircle, null, Modifier.align(Alignment.TopEnd).padding(7.dp).size(16.dp), tint = colors.primary)
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun EditGroup(icon: ImageVector, title: String, count: Int, total: Int, tint: Color, lang: AppLanguage,
                       content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val reveal = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    val visibleHeight = with(LocalDensity.current) { 220.dp.toPx() }
    val colors = MaterialTheme.colorScheme
    val description = if (open) bi("Đã mở", "Expanded", lang) else bi("Đã thu gọn", "Collapsed", lang)
    Surface(Modifier.fillMaxWidth().bringIntoViewRequester(reveal), shape = MaterialTheme.shapes.medium, color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column {
            Row(Modifier.fillMaxWidth().semantics { stateDescription = description }
                .clickable(role = Role.Button) {
                    open = !open
                    if (open) scope.launch {
                        withFrameNanos { }
                        if (open) reveal.bringIntoView(Rect(0f, 0f, 1f, visibleHeight))
                    }
                }.padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(36.dp).background(tint.copy(alpha = .12f), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(21.dp), tint = tint)
                }
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text("$count/$total", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = colors.onSurfaceVariant)
            }
            ExpandableBody(open) {
                HorizontalDivider(color = colors.outlineVariant)
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
            }
        }
    }
}

@Composable
internal fun ExpandableBody(open: Boolean, body: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible = open,
        enter = expandVertically(tween(180)) + fadeIn(tween(160)),
        exit = shrinkVertically(tween(160)) + fadeOut(tween(160))
    ) { Column(content = body) }
}

@Composable
internal fun ReviewBar(plan: QuickModPlan, lang: AppLanguage, busy: Boolean, canReview: Boolean, canUndo: Boolean,
                       onToggleBackup: (Boolean) -> Unit, onUndo: () -> Unit, onReview: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val compact = LocalConfiguration.current.let { it.screenWidthDp / it.fontScale < if (canUndo) 425 else 350 }
    val backupLabel = bi("Tự sao lưu .skdb", "Auto backup .skdb", lang)
    Surface(Modifier.fillMaxWidth(), color = colors.surface) {
        Column {
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.weight(1f).heightIn(min = 48.dp).semantics { contentDescription = backupLabel }
                    .toggleable(plan.autoCreateSkdbBackup,
                    enabled = !busy, role = Role.Switch, onValueChange = onToggleBackup),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(plan.autoCreateSkdbBackup, onCheckedChange = null, enabled = !busy)
                    Text(if (compact) ".skdb" else bi("Sao lưu .skdb", "Auto .skdb", lang), style = MaterialTheme.typography.labelLarge)
                }
                if (canUndo) IconButton(onClick = onUndo) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, bi("Hoàn tác", "Undo", lang), tint = colors.primary)
                }
                Button(onClick = onReview, enabled = canReview, modifier = Modifier.weight(1.12f).heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(8.dp),
                    colors = ButtonDefaults.buttonColors(disabledContainerColor = colors.surfaceContainerHighest,
                        disabledContentColor = colors.onSurfaceVariant)) {
                    if (!compact) {
                        Icon(Icons.Rounded.Visibility, null, Modifier.size(19.dp))
                        Spacer(Modifier.width(7.dp))
                    }
                    val label = bi("Xem trước", "Review", lang)
                    Text(if (compact) label else "$label (${plan.selectedCount})", fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center)
                }
            }
        }
    }
}
