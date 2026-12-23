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
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalConfiguration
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
    val scope = rememberCoroutineScope()
    var showCreateDialog by remember { mutableStateOf(false) }
    var inspectTarget by remember { mutableStateOf<BackupArchiveInfo?>(null) }
    var exportTarget by remember { mutableStateOf<BackupArchiveInfo?>(null) }
    var filter by remember { mutableStateOf("") }
    val visible = remember(state.backups, filter, lang) { state.backups.filter { it.matchesFilter(filter) } }
    var deleteTarget by remember { mutableStateOf<BackupArchiveInfo?>(null) }

    androidx.lifecycle.compose.LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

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
                onClick = { scope.launch { if (viewModel.prepareBackup()) showCreateDialog = true } },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Default.Add, contentDescription = bi("Tạo backup .skdb", "Create .skdb backup", lang))
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(bi("Sao lưu", "Backups", lang), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                OutlinedButton(onClick = { importPicker.launch(arrayOf("*/*")) },
                    contentPadding = PaddingValues(horizontal = 12.dp), shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Icon(Icons.Default.FileOpen, null, Modifier.size(18.dp))
                    Text(bi("  Nhập .skdb", "  Import .skdb", lang))
                }
                IconButton(onClick = viewModel::refresh) {
                    Icon(Icons.Default.Refresh, contentDescription = bi("Làm mới", "Refresh", lang))
                }
            }
            Text(state.backupsDirPath, style = MaterialTheme.typography.bodySmall, maxLines = 2,
                color = MaterialTheme.colorScheme.onSurfaceVariant, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))

            if (state.backups.isNotEmpty()) {
                OutlinedTextField(
                    value = filter, onValueChange = { filter = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(bi("Tên, UID, nguồn hoặc ngày YYYY-MM-DD", "Name, UID, source or YYYY-MM-DD", lang)) }
                )
            }
            if (state.unreadable.isNotEmpty()) {
                Text(bi("Không đọc được ", "Unreadable ", lang) + "(" + state.unreadable.size + ") " +
                    state.unreadable.joinToString(", "), modifier = Modifier.heightIn(max = 80.dp)
                    .verticalScroll(rememberScrollState()), color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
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
                state.backups.isEmpty() -> Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Archive, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(bi("Chưa có bản sao lưu", "No backups yet", lang), style = MaterialTheme.typography.titleMedium)
                    Text(bi("Nhấn + để tạo bản sao lưu hoặc nhập tệp .skdb có sẵn.",
                        "Tap + to create a backup or import an existing .skdb file.", lang),
                        Modifier.padding(top = 6.dp, bottom = 64.dp), textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
                visible.isEmpty() -> Text(bi("Không có gói phù hợp.", "No matching backups.", lang))
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(visible, key = { it.filePath }, contentType = { "backup" }) { archive ->
                        var rowMenuExpanded by remember(archive.filePath) { mutableStateOf(false) }
                        val verStatus = state.verificationStatus[archive.filePath]
                            ?: if (archive.isLegacySkdb) BackupVerificationStatus.LEGACY else BackupVerificationStatus.UNVERIFIED
                        val isVerifying = state.verifyingPath == archive.filePath
                        ListItem(
                            modifier = Modifier.clip(MaterialTheme.shapes.medium).clickable { inspectTarget = archive },
                            leadingContent = {
                                val badgeColor = when (verStatus) {
                                    BackupVerificationStatus.CORRUPTED -> MaterialTheme.colorScheme.error
                                    BackupVerificationStatus.VERIFIED -> MaterialTheme.colorScheme.primary
                                    BackupVerificationStatus.LEGACY -> MaterialTheme.colorScheme.tertiary
                                    BackupVerificationStatus.UNVERIFIED -> MaterialTheme.colorScheme.secondary
                                }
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
                                val statusBadge = when {
                                    isVerifying -> bi("Đang kiểm tra SHA-256…", "Verifying SHA-256…", lang)
                                    verStatus == BackupVerificationStatus.VERIFIED -> bi("✓ Đã xác minh SHA-256", "✓ SHA-256 verified", lang)
                                    verStatus == BackupVerificationStatus.CORRUPTED -> bi("✗ Hỏng / sai SHA-256", "✗ Corrupted / SHA-256 mismatch", lang)
                                    verStatus == BackupVerificationStatus.LEGACY -> bi("SKDB Legacy (không SHA-256)", "SKDB Legacy (no SHA-256)", lang)
                                    else -> bi("SKDB v2 (chưa kiểm tra)", "SKDB v2 (unverified)", lang)
                                }
                                val sanitized = " • " + archive.privacyLabel()
                                Text(
                                    text = archive.dateLabel() + " · " + archive.sourceLabel() + " · $statusBadge • ${archive.entryNames.size} ${bi("tệp", "files", lang)} • ${archive.sizeBytes / 1024} KB$sanitized",
                                    color = if (verStatus == BackupVerificationStatus.CORRUPTED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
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
                                                    text = { Text(bi("Kiểm tra SHA-256", "Verify SHA-256", lang)) },
                                                    leadingIcon = { Icon(Icons.Default.VerifiedUser, contentDescription = null) },
                                                    enabled = state.verifyingPath == null,
                                                    onClick = { rowMenuExpanded = false; viewModel.verifyBackupIntegrity(archive) }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text(bi("Xuất sang thư mục chia sẻ", "Export to Shared Folder", lang)) },
                                                    leadingIcon = { Icon(Icons.Default.FolderShared, contentDescription = null) },
                                                    onClick = { rowMenuExpanded = false; exportTarget = archive }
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
                                        IconButton(
                                            onClick = { viewModel.verifyBackupIntegrity(archive) },
                                            enabled = state.verifyingPath == null
                                        ) {
                                            Icon(Icons.Default.VerifiedUser, contentDescription = bi("Kiểm tra SHA-256", "Verify SHA-256", lang))
                                        }
                                        IconButton(onClick = { inspectTarget = archive }) {
                                            Icon(Icons.Default.Restore, contentDescription = bi("Khôi phục / Sửa", "Restore / Edit", lang))
                                        }
                                        IconButton(onClick = { exportTarget = archive }) {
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

    exportTarget?.let { archive ->
        val names = remember(archive) {
            archive.manifest?.entries.orEmpty().filterNot { it.isSharedPrefs }.map { it.targetRelativePath }
        }
        val uids = remember(names) { sourceUids(names) }
        var selectedUid by remember(archive) { mutableStateOf(uids.singleOrNull()) }
        var filtered by remember(archive) { mutableStateOf(archive.manifest != null) }
        val planned = remember(names, selectedUid) { runCatching { sharePlan(names, selectedUid) } }
        val kept = planned.getOrNull()?.size ?: 0
        AlertDialog(
            onDismissRequest = { exportTarget = null },
            title = { Text(bi("Xuất bản sao lưu", "Export backup", lang)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (archive.manifest != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = filtered, onCheckedChange = { filtered = it })
                            Text(bi("Tạo bản chia sẻ đã lọc", "Create a filtered share copy", lang))
                        }
                    }
                    if (filtered) {
                        if (uids.isNotEmpty()) {
                            Text(bi("Tài khoản nguồn", "Source account", lang), style = MaterialTheme.typography.titleSmall)
                            uids.forEach { uid ->
                                Row(Modifier.fillMaxWidth().clickable { selectedUid = uid }, verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = uid == selectedUid, onClick = { selectedUid = uid })
                                    Text(uid)
                                }
                            }
                        }
                        Text(bi("Bỏ XML, che UID trong tên tệp và lọc các trường tài khoản đã biết. Chỉ chia sẻ với người bạn tin cậy.",
                            "Omits XML, masks UIDs in filenames and removes known account fields. Share only with people you trust.", lang))
                        if (uids.size > 1) Text(bi("Gói nhiều UID sẽ bỏ cả game.data và tệp không rõ nguồn.",
                            "Multi-account exports exclude game.data and unscoped files.", lang))
                        if (planned.isFailure) {
                            Text(planned.exceptionOrNull()?.message.orEmpty(), color = MaterialTheme.colorScheme.error)
                        } else {
                            val excluded = archive.entryNames.size - kept
                            Text(bi("Xuất $kept tệp · Bỏ qua $excluded", "Export $kept files · Skip $excluded", lang))
                            val keptPaths = planned.getOrNull().orEmpty().keys.map { "files/$it" }
                            archive.entryNames.filterNot { it in keptPaths }.forEach {
                                Text("− $it", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    } else Text(bi("Gói gốc có thể chứa UID và thông tin đăng nhập. Hãy giữ riêng.",
                        "The original can contain UIDs and sign-in data. Keep it private.", lang),
                        color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = { TextButton(enabled = !filtered || kept > 0, onClick = {
                exportTarget = null
                viewModel.exportToSharedFolder(archive, filtered, selectedUid)
            }) { Text(bi("Xuất", "Export", lang)) } },
            dismissButton = { TextButton(onClick = { exportTarget = null }) { Text(bi("Hủy", "Cancel", lang)) } }
        )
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
                        Text(bi("Lọc thông tin tài khoản trong XML", "Filter account fields in XML", lang), modifier = Modifier.weight(1f))
                        Switch(checked = includePrefs && sanitizeAccount, enabled = includePrefs, onCheckedChange = { sanitizeAccount = it })
                    }
                    Text(bi("Bản cá nhân vẫn có thể chứa UID. Trùng tên sẽ tự thêm số.",
                        "Personal backups may contain UIDs. Duplicate names get a number.", lang),
                        style = MaterialTheme.typography.bodySmall)
                    if (state.hasSharedPrefs) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Checkbox(checked = includePrefs, onCheckedChange = { includePrefs = it })
                            Text(bi("Bao gồm playerprefs.xml", "Include playerprefs.xml", lang))
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    val maxDialogListH = (config.screenHeightDp * 0.28f).dp.coerceIn(96.dp, 190.dp)
                    LazyColumn(modifier = Modifier.heightIn(max = maxDialogListH)) {
                        items(state.availableGameFiles, key = { it.name }, contentType = { "save" }) { entry ->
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

    state.pendingRestore?.let { pending ->
        val plan = pending.preview
        val uid = plan.uid.ifBlank { bi("Khách", "Guest", lang) }
        AlertDialog(
            onDismissRequest = viewModel::cancelRestore,
            title = { Text(bi("Xem trước khôi phục", "Restore preview", lang)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(pending.archive.fileName, style = MaterialTheme.typography.titleMedium)
                    Text("${plan.packageName} · ${plan.version}")
                    Text("UID · $uid")
                    if (pending.archive.manifest == null) Text(bi("Legacy không có mã SHA-256.", "Legacy has no SHA-256.", lang),
                        color = MaterialTheme.colorScheme.error)
                    for ((label, names) in listOf(
                        bi("Ghi đè", "Overwrite", lang) to plan.overwritten,
                        bi("Tạo mới", "Create", lang) to plan.created,
                        bi("Giữ nguyên", "Unchanged", lang) to plan.unchanged
                    )) {
                        Text("$label (${names.size})", style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary)
                        for (name in names) Text(name, style = MaterialTheme.typography.bodySmall)
                    }
                    if (plan.count == 0) Text(bi("Không có thay đổi.", "No changes.", lang))
                }
            },
            confirmButton = {
                TextButton(enabled = plan.count > 0 && !state.isLoading, onClick = { viewModel.confirmRestore(pending) }) {
                    Text(bi("Khôi phục ${plan.count} tệp", "Restore ${plan.count} files", lang))
                }
            },
            dismissButton = { TextButton(onClick = viewModel::cancelRestore) { Text(bi("Hủy", "Cancel", lang)) } }
        )
    }

    inspectTarget?.let { archive ->
        var selectedEntries by remember(archive) { mutableStateOf(archive.entryNames.toSet()) }
        val profileId = archive.manifest?.gameProfileId ?: state.activeProfileId
        val pkgName = archive.manifest?.packageName ?: state.activePackageName
        val verStatus = state.verificationStatus[archive.filePath]
        val isCorrupted = verStatus == BackupVerificationStatus.CORRUPTED
        val shared = archive.hasSharedEntries()

        AlertDialog(
            onDismissRequest = { inspectTarget = null },
            title = { Text(archive.fileName + if (archive.manifest == null) bi(" · Legacy, thiếu SHA-256", " · Legacy, no SHA-256", lang) else "") },
            text = {
                Column {
                    Text(pkgName, style = MaterialTheme.typography.labelLarge)
                    if (shared) Text(bi("Để nạp bản chia sẻ, vào Sửa nhanh → Chuyển UID → Nạp .skdb.",
                        "For a share copy, open Quick Mod → Transfer UID → Import .skdb.", lang),
                        color = MaterialTheme.colorScheme.primary)
                    if (isCorrupted) {
                        Text(
                            bi("Gói này không vượt qua kiểm tra SHA-256 nên đã bị chặn khôi phục.", "This archive failed SHA-256 verification and cannot be restored.", lang),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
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
                        items(archive.entryNames, key = { it }, contentType = { "entry" }) { entryPath ->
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
                        viewModel.previewRestore(archive, selectedEntries)
                        inspectTarget = null
                    },
                    enabled = selectedEntries.isNotEmpty() && !isCorrupted && !shared && state.verifyingPath == null && !state.isLoading
                ) { Text(bi("Xem trước", "Preview", lang)) }
            },
            dismissButton = {
                Row {
                    if (archive.manifest != null) {
                        TextButton(
                            enabled = state.verifyingPath == null,
                            onClick = { viewModel.verifyBackupIntegrity(archive) }
                        ) { Text(bi("Kiểm tra SHA-256", "Verify SHA-256", lang)) }
                    }
                    TextButton(onClick = { inspectTarget = null }) { Text(bi("Đóng", "Close", lang)) }
                }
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
