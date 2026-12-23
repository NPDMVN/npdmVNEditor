package com.dmedit.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dmedit.core.model.DataFormat
import com.dmedit.core.model.DiffEntry
import com.dmedit.core.model.GameProfile
import com.dmedit.core.model.ItemCatalog
import com.dmedit.core.model.VisualSchema
import com.dmedit.core.nativebridge.RustCoreEngine
import com.dmedit.core.nativebridge.RustDocumentSession
import com.dmedit.core.shell.withForgeWeapons
import com.dmedit.core.shell.AndroidRootBackend
import com.dmedit.core.shell.QuickModScanResult
import com.dmedit.core.shell.SoulKnightQuickPatchEngine
import com.dmedit.core.shell.NewFormatDiagnostic
import com.dmedit.core.shell.ProfileRepository
import com.dmedit.core.shell.SettingsRepository
import com.dmedit.core.shell.SoulKnightFormatSyncer
import com.dmedit.core.shell.bi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.io.File
import javax.inject.Inject

enum class EditorDisplayMode {
    VISUAL,
    RAW,
    SPLIT
}

data class EditorUiState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val readOnly: Boolean = false,
    val isRepairingFormat: Boolean = false,
    val fileName: String = "",
    val filePath: String = "",
    val archivePath: String? = null,
    val archiveEntryPath: String? = null,
    val packageName: String = "",
    val codecId: String = "plain",
    val format: DataFormat = DataFormat.TEXT,
    val rawText: String = "",
    val jsonRoot: JsonElement? = null,
    val visualSchema: VisualSchema? = null,
    val itemCatalog: ItemCatalog? = null,
    val availablePresetKeys: Set<String> = emptySet(),
    val displayMode: EditorDisplayMode = EditorDisplayMode.VISUAL,
    val isDirty: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val validationError: String? = null,
    val showDiffDialog: Boolean = false,
    val pendingDiffs: List<DiffEntry> = emptyList(),
    val showFindReplace: Boolean = false,
    val lastRollbackPath: String? = null,
    val newFormatConflict: NewFormatDiagnostic? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val revision: Long = 0L
) {
    val isModernFormatFile: Boolean
        get() = fileName.endsWith(".new", ignoreCase = true) || fileName.endsWith(".rij", ignoreCase = true)
}

@HiltViewModel
class DualEditorViewModel @Inject constructor(
    private val rustCore: RustCoreEngine,
    private val rootBackend: AndroidRootBackend,
    private val profileRepository: ProfileRepository,
    private val settingsRepository: SettingsRepository,
    private val engine: SoulKnightQuickPatchEngine,
    private val formatSyncer: SoulKnightFormatSyncer
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val sessionMutex = Mutex()
    private var session: RustDocumentSession? = null
    private var openJob: Job? = null
    private val pending = PendingEdits(viewModelScope)

    fun flushEdits() = pending.flush()

    fun queueRawText(read: () -> String) {
        if (!_uiState.value.isDirty || !_uiState.value.canUndo) _uiState.update { it.copy(isDirty = true, canUndo = true) }
        pending.schedule("raw", 350) { onRawTextChanged(read()) }
    }

    fun editNumber(path: String, key: String?, value: JsonElement) {
        if (!_uiState.value.isDirty || !_uiState.value.canUndo) _uiState.update { it.copy(isDirty = true, canUndo = true) }
        pending.schedule("number:$path:$key", 250) {
            if (key == null) onVisualPatchField(path, value) else onVisualPatchMapEntry(path, key, value)
        }
    }
    private var activeProfile: GameProfile? = null
    private var openTarget: QuickModScanResult? = null
    private var originalRawBytes: ByteArray? = null
    private var presetPack: Map<String, JsonElement> = emptyMap()
    private var lastOpenProfileId: String = ""
    private var lastOpenIsWideScreen: Boolean = false

    fun openFile(
        filePath: String,
        profileId: String,
        packageName: String,
        isWideScreen: Boolean,
        archivePath: String? = null,
        archiveEntryPath: String? = null
    ) {
        lastOpenProfileId = profileId
        lastOpenIsWideScreen = isWideScreen
        pending.clear()
        openJob?.cancel()
        openJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            try {
                val bundle = profileRepository.getSoulKnightBundle()
                require(profileId.isBlank() || profileId == bundle.profile.id) { bi("Tệp không thuộc Soul Knight", "This file does not belong to Soul Knight.") }
                val profile = bundle.profile
                activeProfile = profile

                val fileName = File(archiveEntryPath ?: filePath).name
                val matchedRule = withContext(Dispatchers.Default) {
                    rootBackend.matcherFor(profile).match(fileName)
                }
                val codecId = matchedRule?.codec ?: "plain"
                val format = matchedRule?.format ?: inferFormatFromName(fileName)

                val schemaTask = async(Dispatchers.IO) {
                    matchedRule?.visualSchema?.let { profileRepository.loadVisualSchema(bundle, it) }
                }
                val catalogTask = async(Dispatchers.IO) {
                    schemaTask.await()?.catalogRef?.let { profileRepository.loadItemCatalog(bundle, it) }
                }
                val presetsTask = async(Dispatchers.IO) {
                    schemaTask.await()?.presetRef?.let { profileRepository.loadPresetPack(bundle, it) }.orEmpty()
                }
                openTarget = if (archivePath == null) engine.liveTarget(profile, packageName) else null
                val rawBytes = if (archivePath != null && archiveEntryPath != null) {
                    withContext(Dispatchers.IO) {
                        rustCore.verifyAndReadEntry(File(archivePath), archiveEntryPath)
                    }
                } else {
                    rootBackend.readBytes(filePath).getOrThrow()
                }
                originalRawBytes = rawBytes

                val hasKey = withContext(Dispatchers.Default) {
                    rustCore.hasValidCodecKey(profile, codecId)
                }

                val decodedText = withContext(Dispatchers.Default) {
                    val effectiveCodecId = if (hasKey) codecId else "plain"
                    val plainBytes = rustCore.decryptBytes(profile, effectiveCodecId, rawBytes)
                    val rawDecoded = plainBytes.toString(Charsets.UTF_8)
                    if (format == DataFormat.JSON) {
                        rustCore.beautifyJson(rawDecoded).getOrDefault(rawDecoded)
                    } else {
                        rawDecoded
                    }
                }

                val docSession = withContext(Dispatchers.Default) {
                    RustDocumentSession(rustCore, fileName, format, decodedText)
                }
                val schema = schemaTask.await()
                val catalog = catalogTask.await()
                val presets = presetsTask.await()
                session = docSession
                presetPack = presets

                val defaultMode = when {
                    format != DataFormat.JSON -> EditorDisplayMode.RAW
                    isWideScreen -> EditorDisplayMode.SPLIT
                    else -> EditorDisplayMode.VISUAL
                }

                val readOnly = archivePath == null && openTarget?.installedGameVersion?.canWrite != true
                val keyWarning = if (readOnly) com.dmedit.core.shell.readOnlyReason() else if (codecId != "plain" && !hasKey) {
                    bi("Codec '$codecId' chưa cấu hình khóa trong profile — đang mở ở chế độ raw.", "Missing key for $codecId. Opened in raw mode.")
                } else null

                _uiState.update {
                    EditorUiState(
                        isLoading = false,
                        fileName = fileName,
                        filePath = filePath,
                        archivePath = archivePath,
                        archiveEntryPath = archiveEntryPath,
                        packageName = packageName,
                        codecId = codecId,
                        format = format,
                        rawText = docSession.currentText,
                        jsonRoot = docSession.currentJson,
                        visualSchema = schema,
                        itemCatalog = catalog,
                        availablePresetKeys = presets.keys,
                        displayMode = defaultMode,
                        isDirty = docSession.isDirty,
                        canUndo = docSession.canUndo,
                        canRedo = docSession.canRedo,
                        statusMessage = keyWarning,
                        readOnly = readOnly,
                        revision = it.revision + 1
                    )
                }
                if (archivePath == null && isSoulKnightTarget(profile, filePath)) {
                    val conflict = runCatching {
                        formatSyncer.inspectNewFormatConflict(profile, packageName, filePath)
                    }.getOrNull()
                    if (session === docSession) _uiState.update { it.copy(newFormatConflict = conflict) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = bi("Lỗi mở tệp: ${e.message}", "Cannot open file. ${e.message}"))
                }
            }
        }
    }

    fun reloadFromDisk() {
        val state = _uiState.value
        if (state.filePath.isBlank()) return
        openFile(
            filePath = state.filePath,
            profileId = lastOpenProfileId.ifBlank { activeProfile?.id ?: "chillyroom.soul_knight" },
            packageName = state.packageName,
            isWideScreen = lastOpenIsWideScreen,
            archivePath = state.archivePath,
            archiveEntryPath = state.archiveEntryPath
        )
    }

    fun dismissStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun dismissErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun setDisplayMode(mode: EditorDisplayMode) {
        flushEdits()
        _uiState.update { it.copy(displayMode = mode) }
    }

    fun toggleFindReplace() {
        _uiState.update { it.copy(showFindReplace = !it.showFindReplace) }
    }

    fun onRawTextChanged(newText: String) {
        val s = session ?: return
        viewModelScope.launch {
            sessionMutex.withLock {
                withContext(Dispatchers.Default) { s.updateRawText(newText, pushHistory = true) }
                syncStateFromSessionAsync(incrementRevision = false)
            }
        }
    }

    fun onVisualPatchField(jsonPath: String, newValue: JsonElement) {
        flushEdits()
        val s = session ?: return
        viewModelScope.launch {
            sessionMutex.withLock {
                runCatching { withContext(Dispatchers.Default) { s.patchJsonPath(jsonPath, newValue) } }
                    .onSuccess { changed -> if (changed) syncStateFromSessionAsync(incrementRevision = true) }
                    .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
            }
        }
    }

    fun onVisualPatchMapEntry(mapPath: String, key: String, newValue: JsonElement) {
        flushEdits()
        val s = session ?: return
        viewModelScope.launch {
            sessionMutex.withLock {
                runCatching { withContext(Dispatchers.Default) { s.patchMapEntry(mapPath, key, newValue) } }
                    .onSuccess { changed -> if (changed) syncStateFromSessionAsync(incrementRevision = true) }
                    .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
            }
        }
    }

    fun onVisualBatchMap(mapPath: String, newValue: JsonElement) {
        flushEdits()
        val s = session ?: return
        viewModelScope.launch {
            sessionMutex.withLock {
                runCatching {
                    withContext(Dispatchers.Default) {
                        val materials = (s.currentJson as? JsonObject)?.get("materials") as? JsonObject
                        if (mapPath == "$.materials" && materials != null) {
                            s.patchJsonPath(mapPath, batchMaterials(materials, newValue))
                        } else s.batchSetMap(mapPath, newValue)
                    }
                }
                    .onSuccess { changed ->
                        if (changed) {
                            syncStateFromSessionAsync(
                                incrementRevision = true,
                                status = bi("Đã cập nhật hàng loạt thành công!", "Batch update complete.")
                            )
                        }
                    }
                    .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
            }
        }
    }

    fun onVisualBatchNestedPairs(
        mapPath: String,
        groupKey: String?,
        valueField: String,
        newValue: JsonElement
    ) {
        flushEdits()
        val s = session ?: return
        viewModelScope.launch {
            sessionMutex.withLock {
                runCatching {
                    withContext(Dispatchers.Default) {
                        s.batchUpdateNestedPairs(mapPath, groupKey, valueField, newValue)
                    }
                }
                    .onSuccess { changed ->
                        if (changed) {
                            syncStateFromSessionAsync(
                                incrementRevision = true,
                                status = if (groupKey == null) bi("Đã mở khóa hàng loạt toàn bộ!", "Batch unlock complete.") else bi("Đã cập nhật $groupKey!", "Updated $groupKey.")
                            )
                        }
                    }
                    .onFailure { e -> _uiState.update { it.copy(errorMessage = e.message) } }
            }
        }
    }

    fun onApplyPresetMerge(
        targetPath: String,
        presetKey: String,
        legacyPresetKey: String?,
        dedupeKey: String?,
        overwriteExisting: Boolean,
        label: String
    ) {
        flushEdits()
        val s = session ?: return
        val state = _uiState.value
        val effectiveKey = if (!state.isModernFormatFile && !legacyPresetKey.isNullOrBlank() && legacyPresetKey in presetPack) {
            legacyPresetKey
        } else {
            presetKey
        }
        val presetElement = presetPack[effectiveKey]
        if (presetElement == null) {
            _uiState.update { it.copy(errorMessage = bi("Không tìm thấy gói preset '$effectiveKey'", "Preset not found ($effectiveKey).")) }
            return
        }

        viewModelScope.launch {
            sessionMutex.withLock {
                runCatching {
                    withContext(Dispatchers.Default) {
                        if (effectiveKey == "forge_weapons_all") {
                            val current = requireNotNull(s.currentJson as? JsonObject)
                            val next = current.withForgeWeapons(requireNotNull(presetElement as? JsonObject))
                            if (current == next) false else {
                                s.updateRawText(next.toString())
                                true
                            }
                        } else s.mergeJsonPreset(
                            targetPath = targetPath,
                            presetElement = if (targetPath == "$.materials" && presetElement is JsonObject)
                                JsonObject(presetElement.withoutFishChips()) else presetElement,
                            overwriteExisting = overwriteExisting,
                            dedupeKey = dedupeKey
                        )
                    }
                }
                    .onSuccess { changed ->
                        syncStateFromSessionAsync(
                            incrementRevision = changed,
                            status = if (changed) {
                                bi("✓ Đã áp dụng: $label — hãy bấm Lưu (Save) để ghi xuống đĩa!", "Applied $label. Tap Save to write the changes.")
                            } else {
                                bi("Đã có đầy đủ toàn bộ mục của '$label'!", "All items in $label are already present.")
                            }
                        )
                    }
                    .onFailure { e -> _uiState.update { it.copy(errorMessage = bi("Áp dụng preset thất bại: ${e.message}", "Could not apply preset. ${e.message}")) } }
            }
        }
    }

    fun undo() {
        flushEdits()
        val s = session ?: return
        viewModelScope.launch {
            sessionMutex.withLock {
                val ok = withContext(Dispatchers.Default) { s.undo() }
                if (ok) syncStateFromSessionAsync(incrementRevision = true)
            }
        }
    }

    fun redo() {
        flushEdits()
        val s = session ?: return
        viewModelScope.launch {
            sessionMutex.withLock {
                val ok = withContext(Dispatchers.Default) { s.redo() }
                if (ok) syncStateFromSessionAsync(incrementRevision = true)
            }
        }
    }

    fun beautifyJson() {
        flushEdits()
        val s = session ?: return
        viewModelScope.launch {
            sessionMutex.withLock {
                val res = withContext(Dispatchers.Default) { s.beautify() }
                res.onSuccess { syncStateFromSessionAsync(incrementRevision = true, status = bi("Đã định dạng JSON (Rust Core)", "JSON formatted.")) }
                    .onFailure { e -> _uiState.update { it.copy(errorMessage = bi("JSON không hợp lệ: ${e.message}", "Invalid JSON. ${e.message}")) } }
            }
        }
    }

    fun requestSave() {
        if (_uiState.value.readOnly) return
        flushEdits()
        val s = session ?: return
        if (_uiState.value.isSaving) return
        viewModelScope.launch {
            sessionMutex.withLock {
                val validation = withContext(Dispatchers.Default) { s.validate() }
                if (!validation.isValid) {
                    _uiState.update { it.copy(validationError = validation.errorMessage, errorMessage = validation.errorMessage) }
                    return@launch
                }
                val settings = settingsRepository.settings.first()
                if (settings.showDiffBeforeSave) {
                    val diffs = withContext(Dispatchers.Default) { s.computeDiffs() }
                    _uiState.update { it.copy(showDiffDialog = true, pendingDiffs = diffs, validationError = null) }
                } else {
                    commitSave()
                }
            }
        }
    }

    fun dismissDiffDialog() {
        _uiState.update { it.copy(showDiffDialog = false) }
    }

    fun commitSave() {
        val s = session ?: return
        val profile = activeProfile ?: return
        val state = _uiState.value
        if (state.isSaving) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSaving = true,
                    showDiffDialog = false,
                    errorMessage = null,
                    statusMessage = bi("Đang mã hóa & xác thực ghi đĩa...", "Encrypting and verifying…")
                )
            }
            try {
                val settings = settingsRepository.settings.first()
                val textSnapshot = sessionMutex.withLock {
                    val validation = withContext(Dispatchers.Default) { s.validate() }
                    check(validation.isValid) {
                        validation.errorMessage ?: bi("Nội dung không hợp lệ — hủy lưu để bảo vệ tệp!", "Invalid content. Save cancelled.")
                    }
                    s.currentText
                }
                val encodedBytes = withContext(Dispatchers.Default) {
                    val effectiveId = if (rustCore.hasValidCodecKey(profile, state.codecId)) {
                        state.codecId
                    } else {
                        "plain"
                    }
                    val textToEncode = if (state.format == DataFormat.JSON && effectiveId != "plain") {
                        rustCore.minifyJson(textSnapshot).getOrThrow()
                    } else {
                        textSnapshot
                    }
                    val plainBytes = textToEncode.toByteArray(Charsets.UTF_8)
                    val encoded = rustCore.encryptBytes(profile, effectiveId, plainBytes, originalRawBytes)
                    if (effectiveId != "plain") {
                        val verifyPlain = rustCore.decryptBytes(profile, effectiveId, encoded)
                        check(verifyPlain.contentEquals(plainBytes)) {
                            bi("Kiểm chứng mã hóa ngược thất bại cho ${state.fileName} ($effectiveId) — đã hủy ghi để bảo vệ save!", "Round-trip verification failed for ${state.fileName} ($effectiveId). Write cancelled.")
                        }
                    }
                    encoded
                }

                if (state.archivePath != null && state.archiveEntryPath != null) {
                    withContext(Dispatchers.IO) {
                        rustCore.updateBackupEntry(
                            File(state.archivePath),
                            state.archiveEntryPath,
                            encodedBytes
                        )
                    }
                    val dirtyAfter = sessionMutex.withLock {
                        if (s.currentText == textSnapshot) s.markSaved()
                        s.isDirty
                    }
                    originalRawBytes = encodedBytes
                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            isDirty = dirtyAfter,
                            statusMessage = bi("✓ Đã mã hóa, kiểm chứng ngược & lưu vào .skdb (${encodedBytes.size} bytes)!", "Verified and saved ${encodedBytes.size} bytes to .skdb.")
                        )
                    }
                } else {
                    val saved = engine.saveManual(profile, checkNotNull(openTarget), state.filePath,
                        checkNotNull(originalRawBytes), encodedBytes, settings.forceStopGameBeforeWrite,
                        settings.autoBackupBeforeSave)
                    val dirtyAfter = sessionMutex.withLock {
                        if (s.currentText == textSnapshot) s.markSaved()
                        s.isDirty
                    }
                    originalRawBytes = encodedBytes

                    val postStat = runCatching { rootBackend.statFile(state.filePath) }.getOrNull()
                    val refreshedConflict = if (isSoulKnightTarget(profile, state.filePath)) {
                        runCatching {
                            formatSyncer.inspectNewFormatConflict(profile, state.packageName, state.filePath)
                        }.getOrNull()
                    } else {
                        null
                    }
                    val statSuffix = postStat?.let { " • uid=${it.uid} • mode=${it.modeOctal}" } ?: ""

                    _uiState.update {
                        it.copy(
                            isSaving = false,
                            isDirty = dirtyAfter,
                            lastRollbackPath = saved?.id,
                            newFormatConflict = refreshedConflict,
                            errorMessage = null,
                            statusMessage = bi("✓ Đã mã hóa (${state.codecId.uppercase()}), kiểm chứng ngược & ghi đĩa (${encodedBytes.size} bytes$statSuffix)!", "Verified and saved ${encodedBytes.size} bytes (${state.codecId.uppercase()}).")
                        )
                    }
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        statusMessage = null,
                        errorMessage = bi("Lưu thất bại: ${e.message}", "Save failed. ${e.message}")
                    )
                }
            }
        }
    }

    fun restoreMovedNewFormat() {
        val profile = activeProfile ?: return
        val state = _uiState.value
        val target = openTarget ?: return
        if (state.isRepairingFormat || state.isSaving) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRepairingFormat = true,
                    errorMessage = null,
                    statusMessage = bi("Đang khôi phục các tệp .data.new từ backup...", "Restoring .data.new files from backup…")
                )
            }
            engine.restoreLatestMovedNewFormat(profile, target, state.filePath)
                .onSuccess { res ->
                    openTarget = runCatching { engine.liveTarget(profile, state.packageName) }.getOrNull()
                        ?.takeIf { it.selectedUid == target.selectedUid } ?: target
                    val refreshed = runCatching {
                        formatSyncer.inspectNewFormatConflict(profile, state.packageName, state.filePath)
                    }.getOrNull()
                    _uiState.update {
                        it.copy(
                            isRepairingFormat = false,
                            newFormatConflict = refreshed,
                            statusMessage = bi("✓ Đã khôi phục ${res.restoredFilesCount} tệp .data.new và bật lại ${res.enabledFlagsCount} cờ OpenRijTest!", "Restored ${res.restoredFilesCount} files and enabled ${res.enabledFlagsCount} OpenRijTest flags.")
                        )
                    }
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            isRepairingFormat = false,
                            statusMessage = null,
                            errorMessage = bi("Khôi phục .data.new thất bại: ${e.message}", "Could not restore .data.new. ${e.message}")
                        )
                    }
                }
        }
    }

    fun switchToClassicSaveFormat() {
        val profile = activeProfile ?: return
        val state = _uiState.value
        val target = openTarget ?: return
        if (state.isRepairingFormat || state.isSaving) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRepairingFormat = true,
                    errorMessage = null,
                    statusMessage = bi("Đang sao lưu .data.new/.data.rij và chuyển sang Classic Save...", "Backing up .data.new and .data.rij before switching to Classic…")
                )
            }
            engine.switchToClassicFormat(profile, target, state.filePath)
                .onSuccess { res ->
                    openTarget = runCatching { engine.liveTarget(profile, state.packageName) }.getOrNull()
                        ?.takeIf { it.selectedUid == target.selectedUid } ?: target
                    val refreshed = runCatching {
                        formatSyncer.inspectNewFormatConflict(profile, state.packageName, state.filePath)
                    }.getOrNull()
                    _uiState.update {
                        it.copy(
                            isRepairingFormat = false,
                            newFormatConflict = refreshed,
                            statusMessage = bi("✓ Đã chuyển Classic Save (di chuyển ${res.movedFilesCount} tệp vào backup, tắt ${res.clearedFlagsCount} cờ OpenRijTest). Hãy mở lại game!", "Switched to Classic. Backed up ${res.movedFilesCount} files and disabled ${res.clearedFlagsCount} OpenRijTest flags. Reopen the game.")
                        )
                    }
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            isRepairingFormat = false,
                            statusMessage = null,
                            errorMessage = bi("Chuyển Classic Save thất bại: ${e.message}", "Could not switch to Classic. ${e.message}")
                        )
                    }
                }
        }
    }

    fun rollbackLastSave() {
        val rollbackPath = _uiState.value.lastRollbackPath ?: return
        if (_uiState.value.isSaving) return
        val profile = activeProfile ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, errorMessage = null) }
            runCatching {
                engine.undoManual(profile, _uiState.value.packageName, rollbackPath)
            }.onSuccess {
                _uiState.update { it.copy(isSaving = false, lastRollbackPath = null) }
                reloadFromDisk()
                _uiState.update { it.copy(statusMessage = bi("✓ Đã khôi phục bản gốc trước khi lưu!", "Original file restored.")) }
            }.onFailure { e ->
                _uiState.update { it.copy(isSaving = false, errorMessage = bi("Rollback thất bại: ${e.message}", "Rollback failed. ${e.message}")) }
            }
        }
    }

    private suspend fun syncStateFromSessionAsync(incrementRevision: Boolean, status: String? = null) {
        val s = session ?: return
        val valRes = if (s.currentJson != null && incrementRevision) null else
            withContext(Dispatchers.Default) { runCatching { s.validate() }.getOrNull() }
        val invalidErr = if (valRes?.isValid == false) valRes.errorMessage else null
        _uiState.update { prev ->
            prev.copy(
                rawText = s.currentText,
                jsonRoot = s.currentJson,
                isDirty = s.isDirty,
                canUndo = s.canUndo,
                canRedo = s.canRedo,
                validationError = invalidErr,
                errorMessage = invalidErr,
                statusMessage = status ?: prev.statusMessage,
                revision = if (incrementRevision) prev.revision + 1 else prev.revision
            )
        }
    }

    private fun isSoulKnightTarget(profile: GameProfile, filePath: String): Boolean =
        profile.id == "chillyroom.soul_knight" || filePath.contains("DungeonShooter", ignoreCase = true)

    private fun inferFormatFromName(name: String): DataFormat = when {
        name.endsWith(".xml", ignoreCase = true) -> DataFormat.XML
        name.endsWith(".json", ignoreCase = true) || name.endsWith(".data", ignoreCase = true) -> DataFormat.JSON
        else -> DataFormat.TEXT
    }
}
