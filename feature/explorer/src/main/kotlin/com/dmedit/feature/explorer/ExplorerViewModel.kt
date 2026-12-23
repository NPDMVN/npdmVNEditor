package com.dmedit.feature.explorer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dmedit.core.model.AppSettings
import com.dmedit.core.model.RootEnvironmentInfo
import com.dmedit.core.model.SaveFileEntry
import com.dmedit.core.shell.AndroidRootBackend
import com.dmedit.core.shell.LoadedProfileBundle
import com.dmedit.core.shell.SoulKnightSessionStore
import com.dmedit.core.shell.SettingsRepository
import com.dmedit.core.shell.bi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ExplorerUiState(
    val isLoading: Boolean = true,
    val rootInfo: RootEnvironmentInfo = RootEnvironmentInfo(),
    val uid: String = "",
    val onlyUid: Boolean = false,
    val activeBundle: LoadedProfileBundle? = null,
    val activePackage: String = "",
    val installedPackages: List<String> = emptyList(),
    val currentDirPath: String = "",
    val entries: List<SaveFileEntry> = emptyList(),
    val searchQuery: String = "",
    val filterGameFiles: Boolean = true,
    val errorMessage: String? = null,
    val statusMessage: String? = null
) {
    val visibleEntries: List<SaveFileEntry> = entries.filter { entry ->
        (!filterGameFiles || entry.stat.isDirectory || entry.isGameRelevant) &&
            (!onlyUid || uid.isBlank() || entry.stat.isDirectory || entry.name.equals("game.data", true) ||
                uid.equals(extractUidFromShardName(entry.name), true)) &&
            (searchQuery.isBlank() || entry.name.contains(searchQuery, ignoreCase = true))
    }
}

@HiltViewModel
class ExplorerViewModel @Inject constructor(
    private val rootBackend: AndroidRootBackend,
    private val session: SoulKnightSessionStore,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ExplorerUiState())
    val uiState: StateFlow<ExplorerUiState> = _uiState.asStateFlow()

    init {
        refreshAll()
        viewModelScope.launch {
            session.active.collect { scan ->
                _uiState.update { state ->
                    state.copy(uid = if (scan.packageName == state.activePackage) scan.selectedUid else "")
                }
            }
        }
        viewModelScope.launch {
            session.environment.collect { env ->
                val state = _uiState.value
                if (env != null && !state.isLoading && state.activeBundle != null &&
                    (state.activePackage != env.pkg || state.rootInfo != env.root || state.installedPackages != env.installed)) {
                    refreshAll()
                }
            }
        }
        viewModelScope.launch {
            session.filesRevision.drop(1).collect {
                val state = _uiState.value
                val env = session.environment.value
                if (env != null && env.root.hasRoot && !state.isLoading && state.currentDirPath == env.filesDir) {
                    session.files(env.filesDir, env.bundle.profile).onSuccess { list ->
                        _uiState.update { if (it.currentDirPath == env.filesDir) it.copy(entries = list) else it }
                    }
                }
            }
        }
    }

    fun refreshAll(forceReprobe: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val settings: AppSettings = settingsRepository.settings.first()
            val env = session.environment(forceReprobe = forceReprobe)
            val dir = if (env.root.hasRoot) env.filesDir else env.root.sharedFolderPath ?: "/sdcard/Download"
            _uiState.update {
                it.copy(rootInfo = env.root, activeBundle = env.bundle, activePackage = env.pkg,
                    installedPackages = env.installed, filterGameFiles = settings.filterGameFiles,
                    uid = session.active.value.takeIf { scan -> scan.packageName == env.pkg }?.selectedUid.orEmpty(),
                    currentDirPath = dir, entries = emptyList())
            }
            loadDirectory(dir, env.bundle, refresh = forceReprobe)
        }
    }

    fun toggleUid() = _uiState.update { it.copy(onlyUid = !it.onlyUid) }

    fun selectPackage(pkg: String) {
        if (pkg !in _uiState.value.installedPackages) return
        viewModelScope.launch {
            settingsRepository.setActiveProfile("chillyroom.soul_knight", pkg)
            refreshAll()
        }
    }

    fun openDirectory(path: String) {
        val bundle = _uiState.value.activeBundle ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(currentDirPath = path, errorMessage = null) }
            loadDirectory(path, bundle, refresh = true)
        }
    }

    fun navigateUp() {
        val current = _uiState.value.currentDirPath.trimEnd('/')
        val parent = current.substringBeforeLast('/', missingDelimiterValue = "")
        if (parent.isNotBlank()) {
            openDirectory(parent)
        }
    }

    fun jumpToGameFilesDir() {
        val s = _uiState.value
        val bundle = s.activeBundle ?: return
        if (s.activePackage.isBlank()) return
        openDirectory(rootBackend.resolveGameFilesDir(s.rootInfo.activeUserId, s.activePackage, bundle.profile))
    }

    fun jumpToSharedPrefsDir() {
        val s = _uiState.value
        if (s.activePackage.isBlank()) return
        openDirectory("${rootBackend.resolveGameDataRoot(s.rootInfo.activeUserId, s.activePackage)}/shared_prefs")
    }

    fun jumpToSharedEmulatorFolder() {
        val folder = _uiState.value.rootInfo.sharedFolderPath ?: "/sdcard/Pictures"
        openDirectory(folder)
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleFilterGameFiles() {
        val next = !_uiState.value.filterGameFiles
        _uiState.update { it.copy(filterGameFiles = next) }
        viewModelScope.launch { settingsRepository.setFilterGameFiles(next) }
    }

    fun deleteEntry(entry: SaveFileEntry) {
        viewModelScope.launch {
            rootBackend.deleteFile(entry.fullPath)
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = bi("Đã xóa ${entry.name}", "Deleted ${entry.name}")) }
                    session.invalidateSnapshot()
                    openDirectory(_uiState.value.currentDirPath)
                }
                .onFailure { e ->
                    _uiState.update { it.copy(errorMessage = e.message) }
                }
        }
    }

    fun renameEntry(entry: SaveFileEntry, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank() || trimmed == "." || trimmed == ".." || trimmed.contains('/') || trimmed.contains('\\')) {
            _uiState.update {
                it.copy(
                    errorMessage = bi(
                        "Tên tệp không hợp lệ (không được trống hoặc chứa '/', '\\', '..').",
                        "Invalid file name (must not be blank or contain '/', '\\', '..')."
                    )
                )
            }
            return
        }
        viewModelScope.launch {
            val parent = entry.fullPath.substringBeforeLast('/')
            val newPath = "$parent/$trimmed"
            rootBackend.renameFile(entry.fullPath, newPath)
                .onSuccess {
                    _uiState.update { it.copy(statusMessage = bi("Đã đổi tên thành $trimmed", "Renamed to $trimmed")) }
                    session.invalidateSnapshot()
                    openDirectory(_uiState.value.currentDirPath)
                }
                .onFailure { e ->
                    _uiState.update { it.copy(errorMessage = e.message) }
                }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private suspend fun loadDirectory(dirPath: String, bundle: LoadedProfileBundle, refresh: Boolean = false) {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        if (!_uiState.value.rootInfo.hasRoot) {
            _uiState.update {
                it.copy(
                    isLoading = false,
                    entries = emptyList(),
                    errorMessage = it.rootInfo.diagnosticMessage
                )
            }
            return
        }

        session.files(dirPath, bundle.profile, refresh)
            .onSuccess { list ->
                _uiState.update { if (it.currentDirPath != dirPath) it else it.copy(isLoading = false, entries = list) }
            }
            .onFailure { e ->
                _uiState.update {
                    if (it.currentDirPath != dirPath) return@update it
                    it.copy(
                        isLoading = false,
                        entries = emptyList(),
                        errorMessage = e.message ?: bi("Không đọc được thư mục", "Unable to read directory")
                    )
                }
            }
    }
}
