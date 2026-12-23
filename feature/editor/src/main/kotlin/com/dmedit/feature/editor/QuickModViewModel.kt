package com.dmedit.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dmedit.core.nativebridge.RustCoreEngine
import com.dmedit.core.shell.AppLocaleHolder
import com.dmedit.core.shell.AppStoragePaths
import com.dmedit.core.shell.ProfileRepository
import com.dmedit.core.shell.QuickModPlan
import com.dmedit.core.shell.QuickModScanResult
import com.dmedit.core.shell.QuickRollbackSession
import com.dmedit.core.shell.SaveHealthReport
import com.dmedit.core.shell.SettingsRepository
import com.dmedit.core.shell.SoulKnightAdvancedTools
import com.dmedit.core.shell.SoulKnightQuickPatchEngine
import com.dmedit.core.shell.bi
import com.dmedit.core.shell.QuickPreview
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class QuickModUiState(
    val isScanning: Boolean = true,
    val isApplying: Boolean = false,
    val preview: QuickPreview? = null,
    val isBusyTool: Boolean = false,
    val scan: QuickModScanResult = QuickModScanResult(),
    val plan: QuickModPlan = QuickModPlan(),
    val preset: Preset? = null,
    val progressLogs: List<String> = emptyList(),
    val rollbackHistory: List<QuickRollbackSession> = emptyList(),
    val showRollbackHistory: Boolean = false,
    val pendingRollback: QuickRollbackSession? = null,
    val availableSkdbFiles: List<File> = emptyList(),
    val healthReport: SaveHealthReport? = null,
    val lastApplySucceeded: Boolean = false,
    val darkThemeMode: String = "system",
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class QuickModViewModel @Inject constructor(
    private val engine: SoulKnightQuickPatchEngine,
    private val advancedTools: SoulKnightAdvancedTools,
    private val settingsRepository: SettingsRepository,
    private val storagePaths: AppStoragePaths,
    private val profileRepository: ProfileRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(QuickModUiState())
    val pendingSaves = engine.pendingSaves
    val uiState: StateFlow<QuickModUiState> = _uiState.asStateFlow()

    private var hasCompletedInitialScan: Boolean = false

    init {
        rescan(followActiveAccount = true)
        viewModelScope.launch {
            profileRepository.presetRevision.drop(1).collect {
                val updatedCounts = engine.loadCurrentPresetCounts()
                _uiState.update { st -> st.copy(scan = st.scan.copy(presetCounts = updatedCounts)) }
            }
        }
        viewModelScope.launch {
            var previousPackage = settingsRepository.settings.first().activePackageOverride
            settingsRepository.settings.collect { s ->
                _uiState.update { st -> st.copy(darkThemeMode = s.darkThemeMode) }
                if (previousPackage != s.activePackageOverride) {
                    _uiState.update { it.copy(isScanning = true, preview = null, pendingRollback = null, healthReport = null) }
                    rescan(followActiveAccount = true)
                }
                previousPackage = s.activePackageOverride
            }
        }
    }

    fun toggleDarkTheme(currentlyDark: Boolean) {
        viewModelScope.launch {
            settingsRepository.setDarkThemeMode(if (currentlyDark) "light" else "dark")
        }
    }

    fun selectPackage(pkg: String) {
        val state = _uiState.value
        if (state.isApplying || state.isScanning || state.isBusyTool ||
            pkg !in state.scan.installedPackages || pkg == state.scan.selectedPackage) return
        viewModelScope.launch {
            settingsRepository.setActiveProfile("chillyroom.soul_knight", pkg)
        }
    }

    private fun QuickModUiState.forEdition(next: QuickModScanResult): QuickModUiState {
        if (scan.selectedPackage.isEmpty() || scan.selectedPackage == next.selectedPackage) return this
        return copy(preview = null, pendingRollback = null, healthReport = null,
            lastApplySucceeded = false, statusMessage = null, errorMessage = null, progressLogs = emptyList(),
            preset = null, plan = plan.deselectAll().copy(selectedHeroes = emptySet()))
    }

    fun rescan(preferredUid: String? = null, followActiveAccount: Boolean = false) {
        viewModelScope.launch {
            val previous = _uiState.value.scan
            val prevSelectedUid = previous.selectedUid
            _uiState.update { it.copy(isScanning = true, preview = null, errorMessage = null) }
            val effectivePreferredUid = if (followActiveAccount) null else preferredUid
            val result = engine.scan(preferredUid = effectivePreferredUid)
            val history = engine.loadRollbackHistory()
            val backups = loadSkdbList()

            hasCompletedInitialScan = true

            val switchedNotice = if (
                followActiveAccount &&
                previous.selectedPackage == result.selectedPackage &&
                prevSelectedUid.isNotBlank() &&
                result.selectedUid.isNotBlank() &&
                !prevSelectedUid.equals(result.selectedUid, ignoreCase = true)
            ) {
                bi(
                    "Đã chuyển sang tài khoản đang đăng nhập: UID ${result.selectedUid}",
                    "Switched to currently signed-in account: UID ${result.selectedUid}"
                )
            } else {
                null
            }

            _uiState.update { current ->
                val state = current.forEdition(result)
                state.copy(
                    isScanning = false,
                    scan = result,
                    rollbackHistory = history,
                    availableSkdbFiles = backups,
                    statusMessage = switchedNotice ?: state.statusMessage,
                    errorMessage = if (!result.hasRoot) result.rootMessage else null
                )
            }
        }
    }

    /**
     * Silently refreshes account/save state whenever the user returns to npdmVNEditor from Soul Knight.
     * Automatically switches to the newly signed-in UID if the active game account changed.
     */
    fun onAppResumed() {
        val current = _uiState.value
        if (!hasCompletedInitialScan || current.isScanning || current.isApplying || current.isBusyTool) return

        viewModelScope.launch {
            val finalScan = engine.scan(resume = true)
            val accountSwitched = current.scan.selectedPackage == finalScan.selectedPackage &&
                !current.scan.detectedActiveUid.equals(finalScan.detectedActiveUid, true)
            val prevSelected = _uiState.value.scan.selectedUid
            val switchedNotice = if (
                accountSwitched &&
                prevSelected.isNotBlank() &&
                finalScan.selectedUid.isNotBlank() &&
                !prevSelected.equals(finalScan.selectedUid, ignoreCase = true)
            ) {
                bi(
                    "Phát hiện đổi tài khoản trong game → tự chuyển sang UID ${finalScan.selectedUid}",
                    "Game account change detected → switched to UID ${finalScan.selectedUid}"
                )
            } else {
                null
            }

            _uiState.update { latest ->
                if (latest.isApplying || latest.isBusyTool || latest.isScanning || latest.scan != current.scan) {
                    latest
                } else {
                    val st = latest.forEdition(finalScan)
                    st.copy(
                        scan = finalScan,
                        errorMessage = if (!finalScan.hasRoot) finalScan.rootMessage else st.errorMessage?.takeUnless { it == st.scan.rootMessage },
                        preview = st.preview.takeIf { st.scan == finalScan },
                        statusMessage = switchedNotice ?: st.statusMessage
                    )
                }
            }
        }
    }

    fun selectUid(uid: String) {
        rescan(preferredUid = uid, followActiveAccount = false)
    }

    fun updatePlan(transform: (QuickModPlan) -> QuickModPlan) {
        _uiState.update { state ->
            val next = transform(state.plan)
            state.copy(plan = next, preview = null, preset = state.preset.takeIf {
                state.plan.copy(autoCreateSkdbBackup = next.autoCreateSkdbBackup) == next
            })
        }
    }

    fun toggleHeroSelection(heroKey: String) {
        _uiState.update { st ->
            val cur = st.plan.selectedHeroes
            val next = if (heroKey in cur) cur - heroKey else cur + heroKey
            st.copy(preset = null, preview = null, plan = st.plan.copy(selectedHeroes = next))
        }
    }

    fun clearHeroSelection() {
        _uiState.update { st -> st.copy(preset = null, preview = null, plan = st.plan.copy(selectedHeroes = emptySet())) }
    }

    fun toggleLanguage() {
        viewModelScope.launch {
            settingsRepository.setLanguage(AppLocaleHolder.current.toggled())
        }
    }

    fun selectNoIapSafe() {
        _uiState.update {
            it.copy(
                plan = QuickModPlan.noIapSafeDefaults(),
                preset = Preset.NO_IAP, preview = null, statusMessage = null, lastApplySucceeded = false
            )
        }
    }

    fun selectCloudSafe() {
        _uiState.update {
            it.copy(
                plan = QuickModPlan.cloudSafeDefaults(),
                preset = Preset.CLOUD, preview = null, statusMessage = null, lastApplySucceeded = false
            )
        }
    }

    fun selectAllMax() {
        _uiState.update {
            it.copy(
                plan = QuickModPlan.offlineDefaults().copy(
                    autoCreateSkdbBackup = it.plan.autoCreateSkdbBackup,
                    autoCreateMissingModeFiles = it.plan.autoCreateMissingModeFiles
                ),
                preset = Preset.OFFLINE, preview = null, statusMessage = null, lastApplySucceeded = false
            )
        }
    }

    fun selectNone() {
        _uiState.update {
            it.copy(preset = null, statusMessage = null, lastApplySucceeded = false,
                preview = null, plan = it.plan.deselectAll())
        }
    }

    private fun QuickModPlan.deselectAll() = copy(
        unlockHeroes = false,
        maxHeroLevels = false,
        unlockSkins = false,
        unlockSkills = false,
        unlockPets = false,
        enableRebornCard = false,
        maxRoomObjects = false,
        editGems = false,
        editFishChips = false,
        editSeasonCoins = false,
        editEscapeMoney = false,
        fullMaterials = false,
        fullSeeds = false,
        fullBlueprints = false,
        fullTickets = false,
        unlockGardenAndMoto = false,
        fullMythicWeapons = false,
        fullJewelry = false,
        fullWeaponEvolutions = false,
        unlockAllForgeWeapons = false,
        fullSeasonChipsAndSkills = false,
        expandEscapeStorage = false,
        fullMonsterRise = false,
        fullKillEffects = false,
        unlockAllGameModes = false,
        unlockEscapeMapsAndBase = false,
        unlockEscapeCraftBlueprints = false
    )

    fun retryRecovery() {
        val state = _uiState.value
        if (state.isBusyTool || state.isApplying || state.isScanning) return
        _uiState.update { it.copy(isBusyTool = true, preview = null, errorMessage = null) }
        viewModelScope.launch {
            try {
                engine.recoverPending()
            } finally {
                _uiState.update { it.copy(isBusyTool = false) }
                rescan(followActiveAccount = true)
            }
        }
    }

    fun reviewSelected() {
        val state = _uiState.value
        if (state.isApplying || state.isScanning || state.isBusyTool || state.plan.selectedCount == 0 ||
            state.plan.hasMissingCurrency) return
        if (state.scan.installedGameVersion?.canWrite != true) {
            _uiState.update { it.copy(errorMessage = com.dmedit.core.shell.readOnlyReason()) }
            return
        }
        _uiState.update {
            it.copy(isBusyTool = true, lastApplySucceeded = false, statusMessage = null, errorMessage = null)
        }
        viewModelScope.launch {
            val result = engine.previewPlan(state.scan, state.plan)
            _uiState.update {
                val stale = it.scan != state.scan || it.plan != state.plan
                it.copy(isBusyTool = false, preview = result.getOrNull()?.takeUnless { stale },
                    errorMessage = if (stale) bi("Lựa chọn đã đổi. Hãy xem trước lại.", "Selection changed. Review again.")
                    else result.exceptionOrNull()?.message)
            }
        }
    }

    fun dismissPreview() = _uiState.update { it.copy(preview = null) }

    fun confirmPreview() {
        val state = _uiState.value
        val preview = state.preview ?: return
        if (state.isApplying || state.isScanning || state.isBusyTool || preview.files.isEmpty() ||
            state.plan.hasMissingCurrency) return
        _uiState.update { it.copy(isApplying = true, preview = null, progressLogs = emptyList()) }
        viewModelScope.launch {
            val res = engine.applyPreview(preview)
            val refreshedHistory = engine.loadRollbackHistory()
            val refreshedBackups = loadSkdbList()
            res.onSuccess { applied ->
                val newScan = engine.scan(
                    preferredUid = state.scan.selectedUid.takeIf { it.isNotEmpty() },
                    packageOverride = state.scan.packageName.takeIf { it.isNotEmpty() }
                )
                val bkNote = applied.autoBackupPath?.let { " • Backup: ${File(it).name}" }.orEmpty()
                _uiState.update {
                    it.copy(
                        isApplying = false,
                        scan = newScan,
                        rollbackHistory = refreshedHistory,
                        availableSkdbFiles = refreshedBackups,
                        lastApplySucceeded = applied.complete,
                        progressLogs = applied.logs,
                        statusMessage = if (applied.complete) applied.summary() + bkNote else null,
                        errorMessage = if (applied.complete) null else applied.summary() + bkNote
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isApplying = false,
                        rollbackHistory = refreshedHistory,
                        availableSkdbFiles = refreshedBackups,
                        errorMessage = bi("Áp dụng thất bại: ${err.message}", "Apply failed: ${err.message}")
                    )
                }
            }
        }
    }

    fun showRollbackHistory(show: Boolean) {
        _uiState.update { it.copy(showRollbackHistory = show, pendingRollback = null) }
    }

    fun requestRollback(session: QuickRollbackSession?) {
        _uiState.update { it.copy(showRollbackHistory = false, pendingRollback = session) }
    }

    fun rollbackSession(session: QuickRollbackSession) {
        val state = _uiState.value
        if (state.isApplying || state.isBusyTool || state.isScanning) return
        if (!session.matches(state.scan) || session.missingCount != 0) {
            _uiState.update { it.copy(errorMessage = bi(
                "Hãy kiểm tra tài khoản và bản gốc trong Lịch sử hoàn tác.",
                "Check the account and originals in Rollback History."
            )) }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusyTool = true,
                    errorMessage = null,
                    statusMessage = bi(
                        "Đang khôi phục phiên '${session.summary}'...",
                        "Restoring session '${session.summary}'..."
                    )
                )
            }
            engine.rollbackSession(session, state.scan)
                .onSuccess { count ->
                    val history = engine.loadRollbackHistory()
                    val newScan = engine.scan(
                        preferredUid = state.scan.selectedUid.takeIf { it.isNotEmpty() },
                        packageOverride = state.scan.packageName.takeIf { it.isNotEmpty() }
                    )
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            scan = newScan,
                            rollbackHistory = history,
                            progressLogs = it.progressLogs + bi(
                                "[Hoàn tác] Đã khôi phục nguyên trạng $count tệp (${session.summary}).",
                                "[Rollback] Restored $count original file(s) (${session.summary})."
                            ),
                            statusMessage = bi(
                                "✓ Đã hoàn tác nguyên trạng $count tệp!",
                                "✓ Rolled back $count original file(s)!"
                            )
                        )
                    }
                }
                .onFailure { err ->
                    val history = engine.loadRollbackHistory()
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            rollbackHistory = history,
                            statusMessage = null,
                            errorMessage = bi("Hoàn tác thất bại: ${err.message}", "Rollback failed: ${err.message}")
                        )
                    }
                }
        }
    }

    fun runHealthCheck() {
        val state = _uiState.value
        if (state.isApplying || state.isBusyTool) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusyTool = true, errorMessage = null) }
            val report = advancedTools.auditSaveHealth(state.scan)
            _uiState.update { it.copy(isBusyTool = false, healthReport = report) }
        }
    }

    fun repairHealthIssues() {
        val state = _uiState.value
        if (state.isApplying || state.isBusyTool) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusyTool = true,
                    errorMessage = null,
                    statusMessage = bi("Đang chuẩn hóa cấu trúc Save...", "Repairing save structure...")
                )
            }
            advancedTools.repairSaveHealth(state.scan)
                .onSuccess { res ->
                    val newReport = advancedTools.auditSaveHealth(state.scan)
                    val history = engine.loadRollbackHistory()
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            healthReport = newReport,
                            rollbackHistory = history,
                            progressLogs = it.progressLogs + res.summaryLines,
                            statusMessage = bi(
                                "✓ Đã kiểm tra & chuẩn hóa ${res.fixedFilesCount} tệp!",
                                "✓ Audited & repaired ${res.fixedFilesCount} file(s)!"
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            statusMessage = null,
                            errorMessage = bi("Chuẩn hóa thất bại: ${err.message}", "Auto-repair failed: ${err.message}")
                        )
                    }
                }
        }
    }

    fun dismissHealthReport() {
        _uiState.update { it.copy(healthReport = null) }
    }

    fun cloneFromLocalUid(sourceUid: String) {
        val state = _uiState.value
        val targetUid = state.scan.selectedUid
        if (state.isApplying || state.isBusyTool || targetUid.isBlank()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusyTool = true,
                    errorMessage = null,
                    statusMessage = bi(
                        "Đang chuyển save từ UID $sourceUid → UID $targetUid...",
                        "Cloning save from UID $sourceUid → UID $targetUid..."
                    )
                )
            }
            advancedTools.cloneSaveBetweenUids(state.scan, sourceUid, targetUid)
                .onSuccess { res ->
                    val history = engine.loadRollbackHistory()
                    val newScan = engine.scan(preferredUid = targetUid, packageOverride = state.scan.packageName)
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            scan = newScan,
                            rollbackHistory = history,
                            lastApplySucceeded = true,
                            progressLogs = it.progressLogs + res.logs,
                            statusMessage = bi(
                                "✓ Đã chuyển ${res.copiedFilesCount} tệp & ${res.syncedPrefsKeys} khóa từ UID $sourceUid → UID $targetUid!",
                                "✓ Cloned ${res.copiedFilesCount} file(s) & ${res.syncedPrefsKeys} keys from UID $sourceUid → UID $targetUid!"
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            statusMessage = null,
                            errorMessage = bi("Chuyển UID thất bại: ${err.message}", "UID clone failed: ${err.message}")
                        )
                    }
                }
        }
    }

    fun importSkdbToCurrentUid(skdbFile: File) {
        val state = _uiState.value
        val targetUid = state.scan.selectedUid
        if (state.isApplying || state.isBusyTool || targetUid.isBlank()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusyTool = true,
                    errorMessage = null,
                    statusMessage = bi(
                        "Đang nạp ${skdbFile.name} sang UID $targetUid...",
                        "Importing ${skdbFile.name} into UID $targetUid..."
                    )
                )
            }
            advancedTools.importSkdbToActiveUid(state.scan, skdbFile, targetUid)
                .onSuccess { res ->
                    val history = engine.loadRollbackHistory()
                    val newScan = engine.scan(preferredUid = targetUid, packageOverride = state.scan.packageName)
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            scan = newScan,
                            rollbackHistory = history,
                            lastApplySucceeded = true,
                            progressLogs = it.progressLogs + res.logs,
                            statusMessage = bi(
                                "✓ Đã nạp ${res.copiedFilesCount} tệp từ ${skdbFile.name} sang UID $targetUid!",
                                "✓ Imported ${res.copiedFilesCount} file(s) from ${skdbFile.name} into UID $targetUid!"
                            )
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isBusyTool = false,
                            statusMessage = null,
                            errorMessage = bi(
                                "Nạp .skdb sang UID thất bại: ${err.message}",
                                "Import .skdb to UID failed: ${err.message}"
                            )
                        )
                    }
                }
        }
    }

    fun launchSoulKnight() {
        val pkg = _uiState.value.scan.packageName
        if (pkg.isBlank()) return
        viewModelScope.launch {
            val ok = engine.launchGame(pkg)
            if (!ok) {
                _uiState.update {
                    it.copy(
                        errorMessage = bi(
                            "Không thể mở tự động '$pkg' — hãy mở từ màn hình chính giả lập.",
                            "Could not auto-launch '$pkg' — please launch it from your home screen."
                        )
                    )
                }
            }
        }
    }

    private suspend fun loadSkdbList(): List<File> = withContext(Dispatchers.IO) {
        val dir = storagePaths.getBackupsDir()
        dir.listFiles { f -> f.isFile && f.name.endsWith(RustCoreEngine.SKDB_EXTENSION, ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }
}
