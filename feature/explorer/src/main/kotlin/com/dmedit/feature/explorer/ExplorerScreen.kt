package com.dmedit.feature.explorer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dmedit.core.model.SaveFileEntry
import com.dmedit.core.shell.AppLanguage
import com.dmedit.core.shell.AppLocaleHolder
import com.dmedit.core.shell.bi
import com.dmedit.core.shell.gameEditionLabel
import java.util.Locale

@Composable
fun ExplorerScreen(
    onOpenFileForEdit: (filePath: String, profileId: String, packageName: String) -> Unit,
    viewModel: ExplorerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lang by AppLocaleHolder.language.collectAsStateWithLifecycle()
    var showPackagePicker by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<SaveFileEntry?>(null) }
    var deleteTarget by remember { mutableStateOf<SaveFileEntry?>(null) }
    var defaultShardWarningTarget by remember { mutableStateOf<SaveFileEntry?>(null) }

    val config = LocalConfiguration.current
    val isCompactWidth = config.screenWidthDp < 560

    val detectedUidList = remember(state.entries) {
        state.entries
            .filter { !it.stat.isDirectory }
            .mapNotNull { extractUidFromShardName(it.name) }
            .distinct()
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        if (config.screenHeightDp >= 520) {
            Text(bi("Tệp dữ liệu", "Save files", lang), style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(vertical = 8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text(bi("Tìm tệp Soul Knight…", "Search Soul Knight files…", lang)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) }
            )
            IconButton(onClick = { viewModel.refreshAll(forceReprobe = true) }) {
                Icon(Icons.Default.Refresh, contentDescription = bi("Làm mới", "Refresh", lang))
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        // Quick Path Chips (Optimized for LDPlayer workflow)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = state.filterGameFiles,
                    onClick = viewModel::toggleFilterGameFiles,
                    label = { Text(bi("Chỉ tệp game", "Game Files Only", lang)) },
                    leadingIcon = { Icon(Icons.Default.FilterList, contentDescription = null) }
                )
            }
            if (state.uid.isNotBlank()) item(key = "uid", contentType = "chip") {
                FilterChip(selected = state.onlyUid, onClick = viewModel::toggleUid, label = { Text("UID ${state.uid}") })
            }
            if (state.installedPackages.size > 1) item(key = "package", contentType = "chip") {
                Box {
                    AssistChip(onClick = { showPackagePicker = true }, label = { Text(gameEditionLabel(state.activePackage, lang)) })
                    DropdownMenu(expanded = showPackagePicker, onDismissRequest = { showPackagePicker = false }) {
                        state.installedPackages.forEach { pkg ->
                            DropdownMenuItem(text = { Text(gameEditionLabel(pkg, lang)) }, onClick = {
                                showPackagePicker = false
                                viewModel.selectPackage(pkg)
                            })
                        }
                    }
                }
            }
            item {
                AssistChip(
                    onClick = viewModel::jumpToGameFilesDir,
                    label = { Text(bi("Save Game (/files)", "Game Saves (/files)", lang)) },
                    leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null) }
                )
            }
            item {
                AssistChip(
                    onClick = viewModel::jumpToSharedPrefsDir,
                    label = { Text("PlayerPrefs XML") },
                    leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null) }
                )
            }
            item {
                AssistChip(
                    onClick = viewModel::jumpToSharedEmulatorFolder,
                    label = { Text(bi("Thư mục ${state.rootInfo.emulatorType.displayName}", "${state.rootInfo.emulatorType.displayName} Shared", lang)) },
                    leadingIcon = { Icon(Icons.Default.FolderShared, contentDescription = null) }
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Current directory
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    IconButton(onClick = viewModel::navigateUp) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            tint = MaterialTheme.colorScheme.primary,
                            contentDescription = bi("Thư mục cha", "Parent folder", lang)
                        )
                    }
                    Text(
                        text = state.currentDirPath.ifBlank { "/" },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!isCompactWidth) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${state.rootInfo.emulatorType.displayName} • ${state.rootInfo.kernelArch}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        state.errorMessage?.takeUnless { !state.rootInfo.hasRoot && (it == state.rootInfo.diagnosticMessage || it.contains("Root shell")) }?.let { err ->
            Text(
                text = err,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp)
            )
        }
        state.statusMessage?.let { msg ->
            Text(
                text = msg,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // File List
        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            state.visibleEntries.isEmpty() -> {
                Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    val restricted = !state.rootInfo.hasRoot
                    if (config.screenHeightDp > 540) {
                        Box(Modifier.size(68.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Folder, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    Text(if (restricted) bi("Chưa có quyền Root", "No root access", lang)
                        else bi("Không tìm thấy tệp", "No files found", lang), style = MaterialTheme.typography.titleMedium)
                    Text(if (restricted) bi("Cấp quyền Root rồi nhấn làm mới để đọc tệp game.",
                        "Grant root access, then refresh to read your game files.", lang)
                        else bi("Thử đổi bộ lọc hoặc chọn thư mục khác.", "Try another folder or change the filters.", lang),
                        textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            else -> {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(state.visibleEntries, key = { it.fullPath }, contentType = { "file" }) { entry ->
                        val isDefaultShadowShard = detectedUidList.isNotEmpty() &&
                            !entry.stat.isDirectory &&
                            isDefaultNoUidSoulKnightShard(entry.name)
                        FileEntryRow(
                            entry = entry,
                            lang = lang,
                            isDefaultShadowShard = isDefaultShadowShard,
                            onClick = {
                                if (entry.stat.isDirectory) {
                                    viewModel.openDirectory(entry.fullPath)
                                } else if (isDefaultShadowShard) {
                                    defaultShardWarningTarget = entry
                                } else {
                                    val profileId = state.activeBundle?.profile?.id ?: return@FileEntryRow
                                    onOpenFileForEdit(entry.fullPath, profileId, state.activePackage)
                                }
                            },
                            onRename = { renameTarget = entry },
                            onDelete = { deleteTarget = entry }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        var newName by remember(target) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(bi("Đổi tên tệp", "Rename File", lang)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text(bi("Tên mới", "New Name", lang)) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameEntry(target, newName.trim())
                    renameTarget = null
                }) { Text(bi("Lưu", "Save", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(bi("Hủy", "Cancel", lang)) }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(bi("Xác nhận xóa", "Confirm Delete", lang)) },
            text = { Text(bi("Bạn chắc chắn muốn xóa '${target.name}'?", "Are you sure you want to delete '${target.name}'?", lang)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteEntry(target)
                    deleteTarget = null
                }) { Text(bi("Xóa", "Delete", lang), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(bi("Hủy", "Cancel", lang)) }
            }
        )
    }

    defaultShardWarningTarget?.let { target ->
        val uidText = detectedUidList.joinToString(", ")
        AlertDialog(
            onDismissRequest = { defaultShardWarningTarget = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(bi("Cảnh báo: Tệp data mặc định (không UID)", "Warning: Default Save File (no UID)", lang)) },
            text = {
                Text(
                    bi(
                        "Tệp '${target.name}' là tệp mặc định (khách) KHÔNG có mã UID, trong khi thư mục này đã có save tài khoản UID ($uidText).\n\n" +
                            "Sửa tệp mặc định sẽ KHÔNG áp dụng vào tài khoản đang đăng nhập và dễ gây lệch dữ liệu / bị hệ thống phát hiện.\n\n" +
                            "Khuyến nghị: Đóng hộp thoại này và mở tệp có đuôi _${detectedUidList.firstOrNull().orEmpty()}_.data.new hoặc dùng tab 'Sửa Nhanh'!",
                        "'${target.name}' is a guest default file WITHOUT an Account UID, while this folder already has UID save(s): $uidText.\n\n" +
                            "Editing default files will NOT apply to your logged-in account and can trigger mismatches or bans.\n\n" +
                            "Recommended: Close this dialog and open the _${detectedUidList.firstOrNull().orEmpty()}_.data.new file or use the 'Quick Mod' tab!",
                        lang
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = { defaultShardWarningTarget = null }) {
                    Text(bi("Đóng (Khuyên dùng)", "Close (Recommended)", lang))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    val profileId = state.activeBundle?.profile?.id
                    defaultShardWarningTarget = null
                    if (profileId != null) {
                        onOpenFileForEdit(target.fullPath, profileId, state.activePackage)
                    }
                }) { Text(bi("Vẫn mở", "Open Anyway", lang), color = MaterialTheme.colorScheme.error) }
            }
        )
    }

}

@Composable
private fun FileEntryRow(
    entry: SaveFileEntry,
    lang: AppLanguage,
    isDefaultShadowShard: Boolean = false,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val iconAccent = when {
        entry.stat.isDirectory -> MaterialTheme.colorScheme.tertiary
        isDefaultShadowShard -> MaterialTheme.colorScheme.error
        entry.codecId != "plain" -> MaterialTheme.colorScheme.secondary
        entry.format.name == "XML" || entry.format.name == "JSON" -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.secondary
    }

    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(iconAccent.copy(alpha = 0.16f))
            ) {
                Icon(
                    imageVector = when {
                        entry.stat.isDirectory -> Icons.Default.Folder
                        isDefaultShadowShard -> Icons.Default.Warning
                        entry.codecId != "plain" -> Icons.Default.Lock
                        entry.format.name == "JSON" || entry.format.name == "XML" -> Icons.Default.Code
                        else -> Icons.Default.Description
                    },
                    contentDescription = null,
                    tint = iconAccent,
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        headlineContent = {
            Text(
                text = entry.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isDefaultShadowShard) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
        },
        supportingContent = {
            val meta = remember(entry, lang, isDefaultShadowShard) { buildString {
                if (isDefaultShadowShard) {
                    append(bi("DATA MẶC ĐỊNH (không UID — tránh sửa!) • ", "DEFAULT DATA (no UID — avoid editing!) • ", lang))
                }
                if (entry.stat.isDirectory) {
                    append(bi("Thư mục", "Folder", lang))
                } else {
                    append(formatFileSize(entry.stat.sizeBytes))
                    append(" • ")
                    append(entry.codecId.uppercase())
                    entry.matchedRule?.label?.let { append(" • $it") }
                    if (entry.visualSchemaPath != null) append(" • Visual Form")
                }
                append(" • ${entry.stat.modeOctal}")
            } }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = if (isDefaultShadowShard) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = bi("Tùy chọn", "Options", lang))
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(bi("Đổi tên", "Rename", lang)) },
                        leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, null) },
                        onClick = { menuExpanded = false; onRename() }
                    )
                    DropdownMenuItem(
                        text = { Text(bi("Xóa", "Delete", lang)) },
                        leadingIcon = { Icon(Icons.Default.Delete, null) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    )
}

private val UID_SHARD_REGEX =
    Regex("^[a-z0-9_]+_([0-9]+|[0-9a-z][0-9a-z-]{5,63})_\\.data(?:\\.(?:new|rij))?$", RegexOption.IGNORE_CASE)

internal fun extractUidFromShardName(fileName: String): String? {
    val uid = UID_SHARD_REGEX.matchEntire(fileName)?.groupValues?.getOrNull(1) ?: return null
    if (uid.equals("LOCAL", ignoreCase = true) || uid.none { it.isDigit() }) return null
    return uid
}

private val DEFAULT_NO_UID_SHARD_REGEX = Regex(
    "^(?:(?:item_data|season_data|escape_season_data|escape_run_save|statistic|weapon_evolution_data|misc_data|monsrise_data|bp_data|task|pvp_data|setting|mall_reload_data)\\.data(?:\\.(?:new|rij))?|[a-z0-9_]+_LOCAL\\.data(?:\\.(?:new|rij))?)$",
    RegexOption.IGNORE_CASE
)

private fun isDefaultNoUidSoulKnightShard(fileName: String): Boolean =
    DEFAULT_NO_UID_SHARD_REGEX.matches(fileName)

private fun formatFileSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
}
