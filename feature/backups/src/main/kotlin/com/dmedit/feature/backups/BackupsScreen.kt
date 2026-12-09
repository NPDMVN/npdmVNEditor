package com.dmedit.feature.backups

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dmedit.core.model.BackupArchiveInfo
import com.dmedit.core.shell.AppLocaleHolder
import com.dmedit.core.shell.bi

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BackupsScreen(
    incomingBackupUri: android.net.Uri? = null,
    onIncomingUriConsumed: () -> Unit = {},
    onEditInsideArchive: (archivePath: String, entryPath: String, profileId: String, packageName: String) -> Unit,
    viewModel: BackupsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lang by AppLocaleHolder.language.collectAsStateWithLifecycle()
    val config = LocalConfiguration.current
    val isCompactWidth = config.screenWidthDp < 520
    var showCreateDialog by remember { mutableStateOf(false) }
    var inspectTarget by remember { mutableStateOf<BackupArchiveInfo?>(null) }
    var deleteTarget by remember { mutableStateOf<BackupArchiveInfo?>(null) }

    androidx.compose.runtime.LaunchedEffect(incomingBackupUri) {
        if (incomingBackupUri != null) {
            viewModel.importBackupUri(incomingBackupUri)
            onIncomingUriConsumed()
        }
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::importBackupUri)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = Color(0xFF10B981),
                contentColor = Color.White
            ) {
                Icon(Icons.Default.Add, contentDescription = bi("Tạo backup .skdb", "Create .skdb backup", lang))
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(12.dp)) {
            // Vibrant Emerald-Cyan Header Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF059669), Color(0xFF0D9488), Color(0xFF0284C7))
                        )
                    )
                    .padding(12.dp)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Column(modifier = Modifier.weight(1f, fill = true)) {
                        Text(
                            bi("Quản lý Sao lưu (.skdb v2)", "Backup Manager (.skdb v2)", lang),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${state.activeProfileName} • ${state.backupsDirPath}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.88f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedButton(
                            onClick = { importPicker.launch(arrayOf("*/*")) },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color.White.copy(alpha = 0.18f),
                                contentColor = Color.White
                            ),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f))
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = null)
                            Text(bi(" Nhập .skdb", " Import .skdb", lang), maxLines = 1, softWrap = false)
                        }
                        IconButton(onClick = viewModel::refresh) {
                            Icon(Icons.Default.Refresh, tint = Color.White, contentDescription = bi("Làm mới", "Refresh", lang))
                        }
                    }
                }
            }

            state.errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            state.statusMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
            }

            Spacer(modifier = Modifier.height(8.dp))

            when {
                state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.backups.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        bi(
                            "Chưa có bản sao lưu .skdb nào. Nhấn '+' để tạo backup mới.",
                            "No .skdb backups yet. Tap '+' to create a new backup.",
                            lang
                        )
                    )
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(state.backups, key = { it.filePath }) { archive ->
                        var rowMenuExpanded by remember(archive.filePath) { mutableStateOf(false) }
                        ListItem(
                            modifier = Modifier.clickable { inspectTarget = archive },
                            leadingContent = {
                                val badgeColor = if (archive.isLegacySkdb) Color(0xFFF59E0B) else Color(0xFF10B981)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor.copy(alpha = 0.16f))
                                ) {
                                    Icon(
                                        Icons.Default.Archive,
                                        contentDescription = null,
                                        tint = badgeColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            },
                            headlineContent = {
                                Text(
                                    text = archive.fileName,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            supportingContent = {
                                val badge = if (archive.isLegacySkdb) "SKDB Legacy" else "SKDB v2 (SHA-256)"
                                val sanitized = if (archive.manifest?.sanitized == true) bi(" • Đã xóa Account ID", " • Account ID Stripped", lang) else ""
                                Text("$badge • ${archive.entryNames.size} ${bi("tệp", "files", lang)} • ${archive.sizeBytes / 1024} KB$sanitized")
                            },
                            trailingContent = {
                                if (isCompactWidth) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { inspectTarget = archive }) {
                                            Icon(Icons.Default.Restore, contentDescription = bi("Khôi phục / Sửa", "Restore / Edit", lang))
                                        }
                                        Box {
                                            IconButton(onClick = { rowMenuExpanded = true }) {
                                                Icon(Icons.Default.MoreVert, contentDescription = bi("Tùy chọn", "Options", lang))
                                            }
                                            DropdownMenu(
                                                expanded = rowMenuExpanded,
                                                onDismissRequest = { rowMenuExpanded = false }
                                            ) {
                                                DropdownMenuItem(
                                                    text = { Text(bi("Xuất sang thư mục chia sẻ", "Export to Shared Folder", lang)) },
                                                    leadingIcon = { Icon(Icons.Default.FolderShared, contentDescription = null) },
                                                    onClick = { rowMenuExpanded = false; viewModel.exportToSharedFolder(archive) }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(bi("Xóa", "Delete", lang), color = MaterialTheme.colorScheme.error) },
                                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                                    onClick = { rowMenuExpanded = false; deleteTarget = archive }
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Row {
                                        IconButton(onClick = { inspectTarget = archive }) {
                                            Icon(Icons.Default.Restore, contentDescription = bi("Khôi phục / Sửa", "Restore / Edit", lang))
                                        }
                                        IconButton(onClick = { viewModel.exportToSharedFolder(archive) }) {
                                            Icon(Icons.Default.FolderShared, contentDescription = bi("Xuất sang thư mục chia sẻ", "Export to Shared Folder", lang))
                                        }
                                        IconButton(onClick = { deleteTarget = archive }) {
                                            Icon(Icons.Default.Delete, contentDescription = bi("Xóa", "Delete", lang))
                                        }
                                    }
                                }
                            }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var includePrefs by remember { mutableStateOf(state.hasSharedPrefs) }
        var sanitizeAccount by remember { mutableStateOf(true) }
        var selectedFiles by remember(state.availableGameFiles) {
            mutableStateOf(state.availableGameFiles.filter { it.isGameRelevant }.map { it.name }.toSet())
        }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(bi("Tạo bản sao lưu .skdb v2", "Create .skdb v2 Backup", lang)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text(bi("Tên backup (để trống = tự đặt theo giờ)", "Backup name (blank = auto timestamp)", lang)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(bi("Tự động xóa Account / Cloud ID", "Strip Account / Cloud ID automatically", lang), modifier = Modifier.weight(1f))
                        Switch(checked = sanitizeAccount, onCheckedChange = { sanitizeAccount = it })
                    }
                    if (state.hasSharedPrefs) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Checkbox(checked = includePrefs, onCheckedChange = { includePrefs = it })
                            Text(bi("Bao gồm playerprefs.xml", "Include playerprefs.xml", lang))
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    val maxDialogListH = (config.screenHeightDp * 0.28f).dp.coerceIn(96.dp, 190.dp)
                    LazyColumn(modifier = Modifier.heightIn(max = maxDialogListH)) {
                        items(state.availableGameFiles, key = { it.name }) { entry ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = entry.name in selectedFiles,
                                    onCheckedChange = { checked ->
                                        selectedFiles = if (checked) selectedFiles + entry.name else selectedFiles - entry.name
                                    }
                                )
                                Text(entry.name, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createBackup(name, selectedFiles, includePrefs, sanitizeAccount)
                        showCreateDialog = false
                    },
                    enabled = selectedFiles.isNotEmpty() || (includePrefs && state.hasSharedPrefs)
                ) { Text(bi("Tạo Backup", "Create Backup", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text(bi("Hủy", "Cancel", lang)) }
            }
        )
    }

    inspectTarget?.let { archive ->
        var selectedEntries by remember(archive) { mutableStateOf(archive.entryNames.toSet()) }
        val profileId = archive.manifest?.gameProfileId ?: state.activeProfileId
        val pkgName = archive.manifest?.packageName ?: state.activePackageName

        AlertDialog(
            onDismissRequest = { inspectTarget = null },
            title = { Text(archive.fileName) },
            text = {
                Column {
                    Text(
                        text = bi(
                            "Chọn các tệp muốn khôi phục hoặc nhấn biểu tượng bút để chỉnh sửa trực tiếp bên trong .skdb:",
                            "Select files to restore or tap the edit icon to edit directly inside the .skdb archive:",
                            lang
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    val maxInspectListH = (config.screenHeightDp * 0.36f).dp.coerceIn(100.dp, 230.dp)
                    LazyColumn(modifier = Modifier.heightIn(max = maxInspectListH)) {
                        items(archive.entryNames) { entryPath ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = entryPath in selectedEntries,
                                    onCheckedChange = { checked ->
                                        selectedEntries = if (checked) selectedEntries + entryPath else selectedEntries - entryPath
                                    }
                                )
                                Text(
                                    text = entryPath,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = {
                                    inspectTarget = null
                                    onEditInsideArchive(archive.filePath, entryPath, profileId, pkgName)
                                }) {
                                    Icon(Icons.Default.Edit, contentDescription = bi("Sửa trực tiếp trong .skdb", "Edit inside .skdb", lang))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.restoreBackup(archive, selectedEntries)
                        inspectTarget = null
                    },
                    enabled = selectedEntries.isNotEmpty()
                ) { Text(bi("Khôi phục đã chọn", "Restore Selected", lang)) }
            },
            dismissButton = {
                TextButton(onClick = { inspectTarget = null }) { Text(bi("Đóng", "Close", lang)) }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(bi("Xác nhận xóa bản sao lưu", "Confirm Delete Backup", lang)) },
            text = {
                Text(
                    bi(
                        "Bạn chắc chắn muốn xóa vĩnh viễn tệp '${target.fileName}'? Hành động này không thể hoàn tác.",
                        "Permanently delete '${target.fileName}'? This action cannot be undone.",
                        lang
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteBackup(target)
                    deleteTarget = null
                }) {
                    Text(bi("Xóa", "Delete", lang), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(bi("Hủy", "Cancel", lang))
                }
            }
        )
    }
}
