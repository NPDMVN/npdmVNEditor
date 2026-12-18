package com.dmedit.feature.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dmedit.core.model.AppSettings
import com.dmedit.core.model.RootEnvironmentInfo
import com.dmedit.core.nativebridge.RustCoreEngine
import com.dmedit.core.shell.SoulKnightSessionStore
import com.dmedit.core.shell.bi
import com.dmedit.core.shell.AppLanguage
import com.dmedit.core.shell.AppStoragePaths
import com.dmedit.core.shell.PresetOverrideInfo
import com.dmedit.core.shell.ProfileRepository
import com.dmedit.core.shell.SettingsRepository
import com.dmedit.core.shell.SoulKnightAdvancedTools
import com.dmedit.core.shell.SoulKnightQuickPatchEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal fun presetSummary(info: PresetOverrideInfo, lang: AppLanguage): String {
    if (!info.hasOverride) return bi("Bộ tích hợp 8.8.1 gồm 33 nhóm tài nguyên và màn chơi.",
        "The built-in 8.8.1 pack includes 33 resource and mode groups.", lang)
    val groups = info.presetGroupsCount
    val entries = info.totalEntriesCount
    return bi("Bộ mở rộng có $groups nhóm và $entries mục, gộp vào bộ 8.8.1.",
        "The extension adds $groups groups and $entries entries to the 8.8.1 pack.", lang)
}

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val rootInfo: RootEnvironmentInfo = RootEnvironmentInfo(),
    val activePackage: String? = null,
    val rustCoreBanner: String = "",
    val presetOverrideInfo: PresetOverrideInfo = PresetOverrideInfo(),
    val isBusyPreset: Boolean = false,
    val latestCrashLog: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val rustCore: RustCoreEngine,
    private val settingsRepository: SettingsRepository,
    private val session: SoulKnightSessionStore,
    private val profileRepository: ProfileRepository,
    private val storagePaths: AppStoragePaths,
    private val quickEngine: SoulKnightQuickPatchEngine,
    private val advancedTools: SoulKnightAdvancedTools
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.settings.collectLatest { s ->
                _uiState.update { it.copy(settings = s) }
            }
        }
        viewModelScope.launch {
            session.environment.collect { env ->
                if (env != null) _uiState.update { it.copy(rootInfo = env.root, activePackage = env.pkg.takeIf { it in env.installed }) }
            }
        }
        refreshDiagnostics(forceReprobe = false)
    }

    fun refreshDiagnostics(forceReprobe: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            val info = session.environment(forceReprobe = forceReprobe).root
            val logFile = storagePaths.getLatestLogFile()
            val logText = withContext(Dispatchers.IO) {
                if (logFile.exists()) logFile.readText(Charsets.UTF_8).takeLast(8_000) else null
            }
            val presetInfo = profileRepository.getPresetOverrideInfo("chillyroom.soul_knight")
            _uiState.update {
                it.copy(
                    rootInfo = info,
                    rustCoreBanner = rustCore.coreBanner(),
                    presetOverrideInfo = presetInfo,
                    latestCrashLog = logText
                )
            }
        }
    }

    fun toggleFilterFiles(enabled: Boolean) = viewModelScope.launch(Dispatchers.IO) { settingsRepository.setFilterGameFiles(enabled) }
    fun toggleForceStop(enabled: Boolean) = viewModelScope.launch(Dispatchers.IO) { settingsRepository.setForceStopBeforeWrite(enabled) }
    fun toggleAutoBackup(enabled: Boolean) = viewModelScope.launch(Dispatchers.IO) { settingsRepository.setAutoBackupBeforeSave(enabled) }
    fun toggleShowDiff(enabled: Boolean) = viewModelScope.launch(Dispatchers.IO) { settingsRepository.setShowDiffBeforeSave(enabled) }
    fun setLanguage(language: AppLanguage) = viewModelScope.launch(Dispatchers.IO) { settingsRepository.setLanguage(language) }
    fun setDarkThemeMode(mode: String) = viewModelScope.launch(Dispatchers.IO) { settingsRepository.setDarkThemeMode(mode) }

    fun updateCustomToybox(enabled: Boolean, command: String) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setCustomToybox(enabled, command)
            refreshDiagnostics()
        }
    }

    fun importSoulKnightPresetJson(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusyPreset = true, errorMessage = null, statusMessage = null) }
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    ?: error(bi("Không đọc được tệp Preset JSON", "Unable to read preset JSON"))
                profileRepository.importPresetOverrideJson("chillyroom.soul_knight", raw).getOrThrow()
            }.onSuccess { info ->
                _uiState.update {
                    it.copy(
                        isBusyPreset = false,
                        presetOverrideInfo = info,
                        statusMessage = presetSummary(info, com.dmedit.core.shell.AppLocaleHolder.current)
                    )
                }
            }.onFailure { e ->
                _uiState.update {
                    it.copy(
                        isBusyPreset = false,
                        errorMessage = bi("Nạp preset thất bại. ", "Preset import failed. ") + e.message
                    )
                }
            }
        }
    }

    fun extractPresetsFromLiveSoulKnightSave() {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isBusyPreset = true, errorMessage = null, statusMessage = bi("Đang quét save Soul Knight trên máy để trích xuất vật phẩm mới...", "Scanning local saves for new items…")) }
            val settings = settingsRepository.settings.first()
            val scan = quickEngine.scan(packageOverride = settings.activePackageOverride)
            advancedTools.extractPresetsFromLiveSave(scan)
                .onSuccess { res ->
                    _uiState.update {
                        it.copy(
                            isBusyPreset = false,
                            presetOverrideInfo = res.overrideInfo,
                            statusMessage = bi("✓ Đã trích xuất ${res.extractedGroups} nhóm (${res.details.joinToString(", ")}) vào gói Preset cục bộ!", "Extracted ${res.extractedGroups} groups into the local preset.")
                        )
                    }
                }
                .onFailure { e ->
                    _uiState.update {
                        it.copy(
                            isBusyPreset = false,
                            statusMessage = null,
                            errorMessage = bi("Trích xuất Preset thất bại: ${e.message}", "Preset extraction failed. ${e.message}")
                        )
                    }
                }
        }
    }

    fun resetSoulKnightPresetOverride() {
        viewModelScope.launch(Dispatchers.IO) {
            profileRepository.clearPresetOverride("chillyroom.soul_knight")
            val info = profileRepository.getPresetOverrideInfo("chillyroom.soul_knight")
            _uiState.update {
                it.copy(
                    presetOverrideInfo = info,
                    statusMessage = bi("✓ Đã khôi phục gói Preset mặc định tích hợp (8.8.1).", "Restored the built-in 8.8.1 pack.")
                )
            }
        }
    }
}
