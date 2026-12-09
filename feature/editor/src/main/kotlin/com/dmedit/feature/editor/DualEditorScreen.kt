package com.dmedit.feature.editor

import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dmedit.core.model.ChangeType
import com.dmedit.core.model.DataFormat
import com.dmedit.core.shell.AppLanguage
import com.dmedit.core.shell.AppLocaleHolder
import com.dmedit.core.shell.bi
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.EditorSearcher
import io.github.rosemoe.sora.widget.schemes.SchemeDarcula

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DualEditorScreen(
    filePath: String,
    profileId: String,
    packageName: String,
    isWideScreen: Boolean,
    archivePath: String? = null,
    archiveEntryPath: String? = null,
    onNavigateBack: () -> Unit,
    viewModel: DualEditorViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val lang by AppLocaleHolder.language.collectAsStateWithLifecycle()
    val config = LocalConfiguration.current
    val compactTopBar = !isWideScreen || config.screenWidthDp < 680
    var soraRef by remember { mutableStateOf<CodeEditor?>(null) }
    var showUnsavedExitDialog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    val handleBackNavigation: () -> Unit = {
        if (state.isDirty && !state.isSaving) {
            showUnsavedExitDialog = true
        } else {
            onNavigateBack()
        }
    }

    BackHandler(enabled = state.isDirty && !state.isSaving) {
        showUnsavedExitDialog = true
    }

    // Automatically fall back from Split mode when rotating from landscape to narrow portrait
    LaunchedEffect(isWideScreen, state.displayMode) {
        if (!isWideScreen && state.displayMode == EditorDisplayMode.SPLIT) {
            viewModel.setDisplayMode(EditorDisplayMode.VISUAL)
        }
    }

    LaunchedEffect(filePath, profileId, archivePath, archiveEntryPath) {
        viewModel.openFile(
            filePath = filePath,
            profileId = profileId,
            packageName = packageName,
            isWideScreen = isWideScreen,
            archivePath = archivePath,
            archiveEntryPath = archiveEntryPath
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        modifier = Modifier.onPreviewKeyEvent { keyEvent ->
            if (keyEvent.type == KeyEventType.KeyDown && keyEvent.isCtrlPressed) {
                when (keyEvent.key) {
                    Key.S -> { viewModel.requestSave(); true }
                    Key.F -> { viewModel.toggleFindReplace(); true }
                    Key.Z -> { viewModel.undo(); true }
                    Key.Y -> { viewModel.redo(); true }
                    else -> false
                }
            } else {
                false
            }
        },
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = handleBackNavigation) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = bi("Quay lại", "Back", lang))
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = (if (state.isDirty) "• " else "") + state.fileName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${state.codecId.uppercase()} • ${state.format.name}" +
                                    (if (state.archivePath != null) bi(" • Trong .skdb", " • Inside .skdb", lang) else ""),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        if (!compactTopBar) {
                            if (state.format == DataFormat.JSON) {
                                val modes = listOf(EditorDisplayMode.VISUAL, EditorDisplayMode.SPLIT, EditorDisplayMode.RAW)
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.padding(end = 6.dp)) {
                                    modes.forEachIndexed { index, mode ->
                                        SegmentedButton(
                                            selected = state.displayMode == mode,
                                            onClick = { viewModel.setDisplayMode(mode) },
                                            shape = SegmentedButtonDefaults.itemShape(index, modes.size)
                                        ) {
                                            Text(
                                                text = when (mode) {
                                                    EditorDisplayMode.VISUAL -> "Visual"
                                                    EditorDisplayMode.SPLIT -> bi("2 khung", "Split", lang)
                                                    EditorDisplayMode.RAW -> "Raw"
                                                },
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                            IconButton(onClick = viewModel::undo, enabled = state.canUndo && !state.isSaving) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = bi("Hoàn tác (Ctrl+Z)", "Undo (Ctrl+Z)", lang))
                            }
                            IconButton(onClick = viewModel::redo, enabled = state.canRedo && !state.isSaving) {
                                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = bi("Làm lại (Ctrl+Y)", "Redo (Ctrl+Y)", lang))
                            }
                            IconButton(onClick = viewModel::toggleFindReplace) {
                                Icon(Icons.Default.Search, contentDescription = bi("Tìm & thay thế (Ctrl+F)", "Find & Replace (Ctrl+F)", lang))
                            }
                            if (state.format == DataFormat.JSON) {
                                IconButton(onClick = viewModel::beautifyJson, enabled = !state.isSaving) {
                                    Icon(Icons.Default.AutoFixHigh, contentDescription = bi("Định dạng JSON", "Format JSON", lang))
                                }
                            }
                            IconButton(onClick = viewModel::reloadFromDisk, enabled = !state.isLoading && !state.isSaving) {
                                Icon(Icons.Default.Refresh, contentDescription = bi("Tải lại từ đĩa", "Reload from disk", lang))
                            }
                            if (state.lastRollbackPath != null) {
                                IconButton(onClick = viewModel::rollbackLastSave, enabled = !state.isSaving) {
                                    Icon(Icons.Default.History, contentDescription = bi("Khôi phục bản gốc", "Rollback original", lang))
                                }
                            }
                            IconButton(onClick = viewModel::requestSave, enabled = !state.isSaving && !state.isLoading) {
                                Icon(
                                    imageVector = Icons.Default.Save,
                                    contentDescription = bi("Lưu (Ctrl+S)", "Save (Ctrl+S)", lang),
                                    tint = if (state.isDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        } else {
                            // Compact portrait TopAppBar: Undo + Save + Overflow Menu so filename is never crushed!
                            IconButton(onClick = viewModel::undo, enabled = state.canUndo && !state.isSaving) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = bi("Hoàn tác", "Undo", lang))
                            }
                            IconButton(onClick = viewModel::requestSave, enabled = !state.isSaving && !state.isLoading) {
                                Icon(
                                    imageVector = Icons.Default.Save,
                                    contentDescription = bi("Lưu", "Save", lang),
                                    tint = if (state.isDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Box {
                                IconButton(onClick = { showOverflowMenu = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = bi("Thêm công cụ", "More tools", lang))
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(bi("Làm lại (Redo)", "Redo", lang)) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = null) },
                                        enabled = state.canRedo && !state.isSaving,
                                        onClick = { showOverflowMenu = false; viewModel.redo() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(bi("Tìm & thay thế", "Find & Replace", lang)) },
                                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            if (state.displayMode == EditorDisplayMode.VISUAL) {
                                                viewModel.setDisplayMode(EditorDisplayMode.RAW)
                                            }
                                            viewModel.toggleFindReplace()
                                        }
                                    )
                                    if (state.format == DataFormat.JSON) {
                                        DropdownMenuItem(
                                            text = { Text(bi("Định dạng JSON đẹp", "Format JSON", lang)) },
                                            leadingIcon = { Icon(Icons.Default.AutoFixHigh, contentDescription = null) },
                                            enabled = !state.isSaving,
                                            onClick = { showOverflowMenu = false; viewModel.beautifyJson() }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(bi("Tải lại từ đĩa", "Reload from disk", lang)) },
                                        leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                                        enabled = !state.isLoading && !state.isSaving,
                                        onClick = { showOverflowMenu = false; viewModel.reloadFromDisk() }
                                    )
                                    if (state.lastRollbackPath != null) {
                                        DropdownMenuItem(
                                            text = { Text(bi("Khôi phục bản gốc", "Rollback original", lang)) },
                                            leadingIcon = { Icon(Icons.Default.History, contentDescription = null) },
                                            enabled = !state.isSaving,
                                            onClick = { showOverflowMenu = false; viewModel.rollbackLastSave() }
                                        )
                                    }
                                }
                            }
                        }
                    }
                )
                if (compactTopBar && state.format == DataFormat.JSON) {
                    val modes = if (isWideScreen) {
                        listOf(EditorDisplayMode.VISUAL, EditorDisplayMode.SPLIT, EditorDisplayMode.RAW)
                    } else {
                        listOf(EditorDisplayMode.VISUAL, EditorDisplayMode.RAW)
                    }
                    Surface(tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            modes.forEachIndexed { index, mode ->
                                SegmentedButton(
                                    selected = state.displayMode == mode,
                                    onClick = { viewModel.setDisplayMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(index, modes.size)
                                ) {
                                    Text(
                                        text = when (mode) {
                                            EditorDisplayMode.VISUAL -> "Visual"
                                            EditorDisplayMode.SPLIT -> bi("2 khung", "Split", lang)
                                            EditorDisplayMode.RAW -> "Raw"
                                        },
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding).imePadding()) {
            if (state.isSaving || state.isRepairingFormat) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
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
            }

            state.errorMessage?.let { err ->
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = viewModel::dismissErrorMessage) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = bi("Đóng lỗi", "Dismiss error", lang),
                                tint = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }

            state.statusMessage?.let { msg ->
                Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = msg,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = viewModel::dismissStatusMessage) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = bi("Đóng thông báo", "Dismiss notice", lang),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            state.newFormatConflict?.takeIf { it.hasBannerToShow }?.let { conflict ->
                Surface(color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            if (conflict.hasMovedBackupToRestore) {
                                Text(
                                    text = bi(
                                        "Tìm thấy ${conflict.movedBackupCount} tệp .data.new đã sao lưu trước đó. npdmVNEditor hỗ trợ giải mã native .data.new (AES-256) và tự đồng bộ game.data ↔ playerprefs.xml khi bấm Lưu!",
                                        "Found ${conflict.movedBackupCount} backed-up .data.new file(s). npdmVNEditor natively handles .data.new (AES-256) and auto-syncs game.data ↔ playerprefs.xml on Save!",
                                        lang
                                    ),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (conflict.hasRijConflict) {
                                Text(
                                    text = bi(
                                        "Bạn đang mở bản cũ (${state.fileName}) trong khi có bản .data.new mới hơn — hãy mở trực tiếp tệp .data.new để chỉnh (hỗ trợ AES-256 native) hoặc bấm 'Tắt .data.new'.",
                                        "You are editing legacy file (${state.fileName}) while a newer .data.new exists — open the .data.new file directly (native AES-256) or tap 'Disable .data.new'.",
                                        lang
                                    ),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (conflict.siblingGameDataFiles.isNotEmpty()) {
                                Text(
                                    text = bi(
                                        "Lưu ý: thư mục save còn có tệp theo tài khoản (${conflict.siblingGameDataFiles.joinToString(", ")}).",
                                        "Note: save folder also contains account-specific file(s): ${conflict.siblingGameDataFiles.joinToString(", ")}.",
                                        lang
                                    ),
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        if (conflict.hasMovedBackupToRestore) {
                            Button(
                                onClick = viewModel::restoreMovedNewFormat,
                                enabled = !state.isRepairingFormat && !state.isSaving
                            ) {
                                Text(bi("Khôi phục .data.new", "Restore .data.new", lang))
                            }
                        } else if (conflict.hasRijConflict) {
                            Button(
                                onClick = viewModel::switchToClassicSaveFormat,
                                enabled = !state.isRepairingFormat && !state.isSaving
                            ) {
                                Text(bi("Tắt .data.new", "Disable .data.new", lang))
                            }
                        }
                    }
                }
            }

            if (state.showFindReplace && state.displayMode != EditorDisplayMode.VISUAL) {
                FindReplaceBar(
                    editor = soraRef,
                    lang = lang,
                    onClose = viewModel::toggleFindReplace
                )
            }

            if (state.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                when (state.displayMode) {
                    EditorDisplayMode.VISUAL -> VisualFormEditorPane(
                        jsonRoot = state.jsonRoot,
                        schema = state.visualSchema,
                        catalog = state.itemCatalog,
                        isModernFormat = state.isModernFormatFile,
                        availablePresetKeys = state.availablePresetKeys,
                        onPatchField = viewModel::onVisualPatchField,
                        onPatchMapEntry = viewModel::onVisualPatchMapEntry,
                        onBatchMap = viewModel::onVisualBatchMap,
                        onBatchNestedPairs = viewModel::onVisualBatchNestedPairs,
                        onApplyPresetMerge = viewModel::onApplyPresetMerge,
                        modifier = Modifier.fillMaxSize()
                    )

                    EditorDisplayMode.RAW -> SoraCodeEditorPane(
                        text = state.rawText,
                        revision = state.revision,
                        onTextChanged = viewModel::onRawTextChanged,
                        onEditorCreated = { soraRef = it },
                        modifier = Modifier.fillMaxSize()
                    )

                    EditorDisplayMode.SPLIT -> Row(modifier = Modifier.fillMaxSize()) {
                        VisualFormEditorPane(
                            jsonRoot = state.jsonRoot,
                            schema = state.visualSchema,
                            catalog = state.itemCatalog,
                            isModernFormat = state.isModernFormatFile,
                            availablePresetKeys = state.availablePresetKeys,
                            onPatchField = viewModel::onVisualPatchField,
                            onPatchMapEntry = viewModel::onVisualPatchMapEntry,
                            onBatchMap = viewModel::onVisualBatchMap,
                            onBatchNestedPairs = viewModel::onVisualBatchNestedPairs,
                            onApplyPresetMerge = viewModel::onApplyPresetMerge,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        VerticalDivider()
                        SoraCodeEditorPane(
                            text = state.rawText,
                            revision = state.revision,
                            onTextChanged = viewModel::onRawTextChanged,
                            onEditorCreated = { soraRef = it },
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                }
            }
        }
    }

    if (state.showDiffDialog) {
        val visibleDiffs = remember(state.pendingDiffs) { state.pendingDiffs.take(100) }
        val hiddenCount = (state.pendingDiffs.size - visibleDiffs.size).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = viewModel::dismissDiffDialog,
            title = {
                Text(
                    bi(
                        "Kiểm tra thay đổi trước khi lưu (${state.pendingDiffs.size})",
                        "Review Changes Before Saving (${state.pendingDiffs.size})",
                        lang
                    )
                )
            },
            text = {
                if (state.pendingDiffs.isEmpty()) {
                    Text(
                        bi(
                            "Không có thay đổi nào so với bản gốc. Bạn vẫn muốn ghi lại tệp?",
                            "No changes compared to original file. Write anyway?",
                            lang
                        )
                    )
                } else {
                    val maxDiffHeight = (LocalConfiguration.current.screenHeightDp * 0.42f).dp.coerceIn(110.dp, 260.dp)
                    LazyColumn(modifier = Modifier.heightIn(max = maxDiffHeight)) {
                        items(visibleDiffs) { diff ->
                            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                                Text(
                                    text = "${diff.changeType.name}: ${diff.path}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = when (diff.changeType) {
                                        ChangeType.ADDED -> Color(0xFF10B981)
                                        ChangeType.REMOVED -> Color(0xFFF43F5E)
                                        ChangeType.MODIFIED -> Color(0xFFF59E0B)
                                    }
                                )
                                diff.oldValue?.let {
                                    Text("- $it", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                }
                                diff.newValue?.let {
                                    Text("+ $it", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                                }
                            }
                            HorizontalDivider()
                        }
                        if (hiddenCount > 0) {
                            item {
                                Text(
                                    text = bi(
                                        "... và còn $hiddenCount thay đổi khác.",
                                        "... and $hiddenCount more changes.",
                                        lang
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = viewModel::commitSave) { Text(bi("Mã hóa & Lưu", "Encrypt & Save", lang)) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDiffDialog) { Text(bi("Hủy", "Cancel", lang)) }
            }
        )
    }

    if (showUnsavedExitDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedExitDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary) },
            title = { Text(bi("Thay đổi chưa được lưu", "Unsaved Changes", lang)) },
            text = {
                Text(
                    bi(
                        "Tệp '${state.fileName}' đang có chỉnh sửa chưa lưu. Bạn muốn lưu trước khi thoát hay bỏ thay đổi?",
                        "'${state.fileName}' has unsaved changes. Save before closing or discard them?",
                        lang
                    )
                )
            },
            confirmButton = {
                Button(onClick = {
                    showUnsavedExitDialog = false
                    viewModel.requestSave()
                }) {
                    Text(bi("Lưu ngay", "Save", lang))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { showUnsavedExitDialog = false }) {
                        Text(bi("Ở lại", "Stay", lang))
                    }
                    TextButton(onClick = {
                        showUnsavedExitDialog = false
                        onNavigateBack()
                    }) {
                        Text(bi("Bỏ thay đổi", "Discard", lang), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        )
    }
}

@Composable
private fun SoraCodeEditorPane(
    text: String,
    revision: Long,
    onTextChanged: (String) -> Unit,
    onEditorCreated: (CodeEditor) -> Unit,
    modifier: Modifier = Modifier
) {
    val isProgrammaticUpdate = remember { mutableStateOf(false) }
    val lastAppliedRevision = remember { mutableStateOf(-1L) }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            CodeEditor(ctx).apply {
                typefaceText = Typeface.MONOSPACE
                setTextSize(13f)
                colorScheme = SchemeDarcula()
                isWordwrap = false
                isLineNumberEnabled = true
                setText(text)
                lastAppliedRevision.value = revision
                subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                    if (!isProgrammaticUpdate.value) {
                        onTextChanged(this.text.toString())
                    }
                }
                onEditorCreated(this)
            }
        },
        update = { editor ->
            if (lastAppliedRevision.value != revision && editor.text.toString() != text) {
                isProgrammaticUpdate.value = true
                editor.setText(text)
                lastAppliedRevision.value = revision
                isProgrammaticUpdate.value = false
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FindReplaceBar(
    editor: CodeEditor?,
    lang: AppLanguage,
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    var replaceText by remember { mutableStateOf("") }
    var matchCase by remember { mutableStateOf(false) }
    var useRegex by remember { mutableStateOf(false) }
    val isNarrow = LocalConfiguration.current.screenWidthDp < 600

    fun runSearch(q: String, mc: Boolean, rx: Boolean) {
        val searcher = editor?.searcher ?: return
        if (q.isEmpty()) {
            searcher.stopSearch()
        } else {
            runCatching { searcher.search(q, EditorSearcher.SearchOptions(!mc, rx)) }
        }
    }

    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (isNarrow) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { q -> query = q; runSearch(q, matchCase, useRegex) },
                        singleLine = true,
                        placeholder = { Text(bi("Tìm...", "Find...", lang)) },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { runCatching { editor?.searcher?.gotoPrevious() } }) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = bi("Trước", "Previous", lang))
                    }
                    IconButton(onClick = { runCatching { editor?.searcher?.gotoNext() } }) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = bi("Tiếp", "Next", lang))
                    }
                    IconButton(onClick = {
                        editor?.searcher?.stopSearch()
                        onClose()
                    }) {
                        Icon(Icons.Default.Close, contentDescription = bi("Đóng", "Close", lang))
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = replaceText,
                        onValueChange = { replaceText = it },
                        singleLine = true,
                        placeholder = { Text(bi("Thay bằng...", "Replace with...", lang)) },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { runCatching { editor?.searcher?.replaceAll(replaceText) } }) {
                        Text(bi("Thay hết", "Replace All", lang), maxLines = 1, softWrap = false)
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { q -> query = q; runSearch(q, matchCase, useRegex) },
                        singleLine = true,
                        placeholder = { Text(bi("Tìm...", "Find...", lang)) },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = replaceText,
                        onValueChange = { replaceText = it },
                        singleLine = true,
                        placeholder = { Text(bi("Thay bằng...", "Replace with...", lang)) },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { runCatching { editor?.searcher?.gotoPrevious() } }) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = bi("Trước", "Previous", lang))
                    }
                    IconButton(onClick = { runCatching { editor?.searcher?.gotoNext() } }) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = bi("Tiếp", "Next", lang))
                    }
                    TextButton(onClick = { runCatching { editor?.searcher?.replaceAll(replaceText) } }) {
                        Text(bi("Thay tất cả", "Replace All", lang), maxLines = 1, softWrap = false)
                    }
                    IconButton(onClick = {
                        editor?.searcher?.stopSearch()
                        onClose()
                    }) {
                        Icon(Icons.Default.Close, contentDescription = bi("Đóng", "Close", lang))
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = matchCase, onCheckedChange = { matchCase = it; runSearch(query, it, useRegex) })
                    Text(bi("Phân biệt hoa thường", "Match case", lang), style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = useRegex, onCheckedChange = { useRegex = it; runSearch(query, matchCase, it) })
                    Text("Regex", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
