package com.dmedit.feature.spoofer

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.dmedit.core.shell.installedGameVersion
import com.dmedit.core.shell.requireWritable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dmedit.core.model.EmulatorType
import com.dmedit.core.model.SpooferState
import com.dmedit.core.nativebridge.RustCoreEngine
import com.dmedit.core.shell.AdaptiveRootProber
import com.dmedit.core.shell.AndroidRootBackend
import com.dmedit.core.shell.AppStoragePaths
import com.dmedit.core.shell.ProfileRepository
import com.dmedit.core.shell.SoulKnightSessionStore
import com.dmedit.core.shell.SoulKnightFormatSyncer
import com.dmedit.core.shell.bi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal fun SpooferState.afterRefresh(previous: SpooferState) =
    copy(statusMessage = previous.statusMessage.takeIf { packageName == previous.packageName })

@HiltViewModel
class SpooferViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val rustCore: RustCoreEngine,
    private val rootProber: AdaptiveRootProber,
    private val rootBackend: AndroidRootBackend,
    private val profileRepository: ProfileRepository,
    private val session: SoulKnightSessionStore,
    private val storagePaths: AppStoragePaths,
    private val formatSyncer: SoulKnightFormatSyncer
) : ViewModel() {

    private val operation = Mutex()
    private val _state = MutableStateFlow(SpooferState(isLoading = true))
    val state: StateFlow<SpooferState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            session.environment()
            session.environment.collect { env ->
                if (env != null) loadStatus(refresh = false)
            }
        }
    }

    fun refresh() = loadStatus(refresh = true)

    private fun loadStatus(refresh: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            operation.withLock {
                _state.update { it.copy(isLoading = true, errorMessage = null) }
                runCatching {
                    val env = session.environment()
                    val bundle = env.bundle
                    val rootInfo = env.root
                    check(rootInfo.hasRoot) { rootInfo.diagnosticMessage }
                    val pkg = env.pkg
                    val xml = session.prefsXml(env, refresh)
                    val foundAccountKeys = if (xml != null) {
                        withContext(Dispatchers.Default) {
                            rustCore.findAccountKeys(xml, bundle.profile.sanitizer)
                        }
                    } else {
                        emptyList()
                    }

                    val ssaidPath = rootBackend.resolveSsaidPath(rootInfo.activeUserId)
                    val inspection = runCatching {
                        val ssaidBytes = rootBackend.readBytes(ssaidPath).getOrThrow()
                        rustCore.inspectSsaid(ssaidBytes, pkg)
                    }
                    val origBackupFile = storagePaths.getSsaidBackupFile(rootInfo.activeUserId)

                    SpooferState(
                        packageName = pkg,
                        accountKeysFound = foundAccountKeys,
                        currentSsaid = inspection.getOrNull()?.entry?.value,
                        ssaidFormat = inspection.getOrNull()?.format ?: com.dmedit.core.model.SsaidFormat.UNKNOWN,
                        errorMessage = inspection.exceptionOrNull()?.let {
                            bi("Không đọc được SSAID. ", "Unable to read SSAID. ") + it.message
                        },
                        ssaidFilePath = ssaidPath,
                        hasOriginalSsaidBackup = inspection.isSuccess && origBackupFile.exists(),
                        isEmulator = rootInfo.emulatorType != EmulatorType.PHYSICAL_DEVICE,
                        isLoading = false
                    )
                }.onSuccess { loaded ->
                    if (loaded.packageName == session.environment.value?.pkg) _state.update { loaded.afterRefresh(it) }
                }.onFailure { e ->
                    _state.update { SpooferState(packageName = session.environment.value?.pkg.orEmpty(),
                        errorMessage = e.message).afterRefresh(it) }
                }
            }
        }
    }

    private fun <T> perform(action: suspend () -> T, message: (T) -> String) {
        val current = _state.value
        if (current.isLoading || current.packageName.isBlank() || !operation.tryLock()) return
        _state.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                check(current.packageName == session.environment().pkg) {
                    bi("Gói game đã thay đổi.", "Selected game changed.")
                }
                val result = action()
                _state.update { it.copy(statusMessage = message(result)) }
                refresh()
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, errorMessage = e.message) }
            } finally {
                operation.unlock()
            }
        }
    }

    fun clearAccountData() {
        perform(action = {
            val bundle = profileRepository.getSoulKnightBundle()
            val rootInfo = rootProber.probe()
            val pkg = _state.value.packageName
            check(pkg == session.environment().pkg)
            val prefsPath = formatSyncer.resolveActualPrefsPath(rootInfo.activeUserId, pkg, bundle.profile)
                ?: rootBackend.resolveSharedPrefsPath(rootInfo.activeUserId, pkg, bundle.profile)
            val xml = rootBackend.readBytes(prefsPath).getOrThrow().toString(Charsets.UTF_8)
            val cleaned = withContext(Dispatchers.Default) {
                rustCore.sanitizePlayerPrefs(xml, bundle.profile.sanitizer)
            }
            if (cleaned.removedKeys.isNotEmpty()) {
                context.installedGameVersion(pkg, bundle.profile).requireWritable()
                rootBackend.writeBytesTransactional(
                    path = prefsPath,
                    bytes = cleaned.xml.toByteArray(Charsets.UTF_8),
                    packageNameToStop = pkg,
                    createRollback = true
                ).getOrThrow()
            }
            session.invalidateSnapshot()
            cleaned.removedKeys.size
        }) { count ->
            bi("Đã xóa $count khóa tài khoản trong playerprefs.xml.",
                "Removed $count account keys from playerprefs.xml.")
        }
    }

    fun applyNewSsaid(newSsaidHex: String? = null) {
        perform(action = {
            val targetSsaid = newSsaidHex?.trim()?.ifBlank { null }
                ?: withContext(Dispatchers.Default) { rustCore.generateRandomSsaid() }
            val rootInfo = rootProber.probe()
            val s = _state.value
            val ssaidPath = s.ssaidFilePath.ifBlank { rootBackend.resolveSsaidPath(rootInfo.activeUserId) }
            val originalBytes = rootBackend.readBytes(ssaidPath).getOrThrow()

            val origBackup = storagePaths.getSsaidBackupFile(rootInfo.activeUserId)
            if (!origBackup.exists()) {
                withContext(Dispatchers.IO) { origBackup.writeBytes(originalBytes) }
            }

            // Rust ABX/XML update + strict in-memory round-trip verification!
            val verified = withContext(Dispatchers.Default) {
                rustCore.updateSsaidVerified(
                    originalBytes = originalBytes,
                    packageName = s.packageName,
                    newSsaid = targetSsaid
                )
            }

            rootBackend.writeBytesTransactional(
                path = ssaidPath,
                bytes = verified.updatedBytes,
                packageNameToStop = s.packageName,
                createRollback = true
            ).getOrThrow()

            verified.meta
        }) {
            bi("Đã đổi SSAID. Khởi động lại để áp dụng.", "SSAID changed. Restart to apply.")
        }
    }

    fun restoreOriginalSsaid() {
        perform(action = {
            val rootInfo = rootProber.probe()
            val origBackup = storagePaths.getSsaidBackupFile(rootInfo.activeUserId)
            check(origBackup.exists()) { bi("Chưa có bản sao lưu SSAID gốc", "No original SSAID backup found") }
            val bytes = withContext(Dispatchers.IO) { origBackup.readBytes() }
            withContext(Dispatchers.Default) { rustCore.inspectSsaid(bytes, _state.value.packageName) }
            val ssaidPath = rootBackend.resolveSsaidPath(rootInfo.activeUserId)
            rootBackend.writeBytesTransactional(
                path = ssaidPath,
                bytes = bytes,
                packageNameToStop = _state.value.packageName,
                createRollback = false
            ).getOrThrow()
        }) {
            bi("Đã khôi phục settings_ssaid.xml gốc.", "Original settings_ssaid.xml restored.")
        }
    }

    fun softReboot() {
        viewModelScope.launch(Dispatchers.IO) {
            rootBackend.softRebootSystemServer()
                .onFailure { e -> _state.update { it.copy(errorMessage = e.message) } }
        }
    }

    fun fullReboot() {
        viewModelScope.launch(Dispatchers.IO) {
            rootBackend.fullRebootDevice()
                .onFailure { e -> _state.update { it.copy(errorMessage = e.message) } }
        }
    }
}
