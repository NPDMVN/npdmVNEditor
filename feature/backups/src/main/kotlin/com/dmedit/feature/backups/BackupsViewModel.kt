package com.dmedit.feature.backups

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.dmedit.core.model.BackupArchiveInfo
import com.dmedit.core.model.SaveFileEntry
import com.dmedit.core.nativebridge.RustCoreEngine
import com.dmedit.core.shell.AdaptiveRootProber
import com.dmedit.core.shell.AndroidRootBackend
import com.dmedit.core.shell.SoulKnightQuickPatchEngine
import com.dmedit.core.shell.AppStoragePaths
import com.dmedit.core.shell.ProfileRepository
import com.dmedit.core.shell.SoulKnightSessionStore
import com.dmedit.core.shell.SoulKnightFormatSyncer
import com.dmedit.core.shell.requireMatchingGame
import com.dmedit.core.shell.editorVersion
import com.dmedit.core.shell.bi
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

internal fun BackupArchiveInfo.dateLabel(): String {
    val time = manifest?.createdAtEpochMs?.takeIf { it > 0 } ?: lastModifiedMs
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(time))
}

internal fun BackupArchiveInfo.sourceLabel() = when {
    fileName.startsWith("imported_") -> bi("Nhập", "Imported")
    fileName.startsWith("auto_UID_") -> bi("Tự động", "Automatic")
    else -> bi("Khác", "Other")
}

internal fun BackupArchiveInfo.matchesFilter(query: String): Boolean {
    if (query.isBlank()) return true
    val fields = listOf(fileName, sourceLabel(), dateLabel(), manifest?.packageName.orEmpty()) + entryNames
    return query.trim().split(Regex("\\s+")).all { part -> fields.any { it.contains(part, true) } }
}

internal fun restoreMessage(count: Int, verified: Boolean) = if (verified)
    bi("Đã kiểm tra SHA-256 và khôi phục $count tệp.", "Verified SHA-256 and restored $count file(s).")
else bi("Đã khôi phục $count tệp Legacy. Gói này không có SHA-256 để đối chiếu.",
    "Restored $count legacy file(s). No SHA-256 checksums were available.")

data class BackupsUiState(
    val isLoading: Boolean = true,
    val backupsDirPath: String = "",
    val sharedFolderPath: String? = null,
    val activeProfileId: String = "",
    val activeProfileName: String = "",
    val activePackageName: String = "",
    val unreadable: List<String> = emptyList(),
    val backups: List<BackupArchiveInfo> = emptyList(),
    val availableGameFiles: List<SaveFileEntry> = emptyList(),
    val hasSharedPrefs: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

@HiltViewModel
class BackupsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val rustCore: RustCoreEngine,
    private val rootProber: AdaptiveRootProber,
    private val engine: SoulKnightQuickPatchEngine,
    private val rootBackend: AndroidRootBackend,
    private val profileRepository: ProfileRepository,
    private val session: SoulKnightSessionStore,
    private val storagePaths: AppStoragePaths,
    private val formatSyncer: SoulKnightFormatSyncer
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupsUiState())
    val uiState: StateFlow<BackupsUiState> = _uiState.asStateFlow()

    private data class ArchiveKey(val path: String, val modified: Long, val length: Long)
    private val metadata = java.util.concurrent.ConcurrentHashMap<ArchiveKey, BackupArchiveInfo>()
    private val listLock = kotlinx.coroutines.sync.Mutex()

    init {
        refresh()
        viewModelScope.launch(Dispatchers.IO) {
            session.environment.collect { env ->
                if (env != null && _uiState.value.activePackageName != env.pkg) {
                    _uiState.update { it.copy(activePackageName = env.pkg, availableGameFiles = emptyList(), hasSharedPrefs = false) }
                }
            }
        }
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            listLock.withLock { readArchives() }
        }
    }

    private suspend fun readArchives() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        val env = session.environment()
        val dir = storagePaths.getBackupsDir()
        val keys = mutableSetOf<ArchiveKey>()
        val unreadable = mutableListOf<String>()
        val archiveList = dir.listFiles { f -> f.isFile && f.name.endsWith(RustCoreEngine.SKDB_EXTENSION, true) }
            .orEmpty().sortedByDescending { it.lastModified() }
            .mapNotNull { file ->
                val key = ArchiveKey(file.absolutePath, file.lastModified(), file.length())
                keys += key
                runCatching {
                    metadata.getOrPut(key) {
                        rustCore.inspectBackup(file).also { require(it.entryNames.isNotEmpty()) }
                    }
                }.onFailure { unreadable += file.name }.getOrNull()
            }
        metadata.keys.retainAll(keys)
        _uiState.update {
            it.copy(
                isLoading = false,
                backupsDirPath = dir.absolutePath,
                sharedFolderPath = env.root.sharedFolderPath,
                activeProfileId = env.bundle.profile.id,
                activeProfileName = env.bundle.profile.displayName,
                activePackageName = env.pkg,
                unreadable = unreadable,
                backups = archiveList
            )
        }
    }

    suspend fun prepareBackup(): Boolean = withContext(Dispatchers.IO) {
        val env = session.environment()
        runCatching {
            check(env.root.hasRoot) { env.root.diagnosticMessage }
            val files = session.files(env.filesDir, env.bundle.profile).getOrThrow().filterNot { it.stat.isDirectory }
            val prefs = formatSyncer.resolveActualPrefsPath(env.root.activeUserId, env.pkg, env.bundle.profile)
            check(env.pkg == session.environment().pkg)
            _uiState.update {
                it.copy(activePackageName = env.pkg, availableGameFiles = files, hasSharedPrefs = prefs != null)
            }
            true
        }.getOrElse { error ->
            _uiState.update { it.copy(errorMessage = error.message) }
            false
        }
    }

    fun createBackup(
        customName: String,
        selectedFiles: Set<String>,
        includeSharedPrefs: Boolean,
        sanitizeAccount: Boolean
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            val stageDir = File(context.cacheDir, "backup_stage_${System.nanoTime()}").apply { mkdirs() }
            try {
                val s = _uiState.value
                val bundle = profileRepository.getSoulKnightBundle()
                check(s.activePackageName == session.environment().pkg)
                val rootInfo = rootProber.probe()
                check(rootInfo.hasRoot) { bi("Cần quyền Root để đọc file save tạo backup", "Root is required to read game saves.") }

                val stagedMap = LinkedHashMap<String, File>()
                for ((idx, entry) in s.availableGameFiles.withIndex()) {
                    if (entry.name in selectedFiles) {
                        val bytes = rootBackend.readBytes(entry.fullPath).getOrThrow()
                        val out = File(stageDir, "f_$idx.bin")
                        withContext(Dispatchers.IO) { out.writeBytes(bytes) }
                        stagedMap[entry.name] = out
                    }
                }

                var prefsName: String? = null
                var stagedPrefsFile: File? = null
                if (includeSharedPrefs && s.hasSharedPrefs) {
                    val prefsPath = formatSyncer.resolveActualPrefsPath(
                        rootInfo.activeUserId,
                        s.activePackageName,
                        bundle.profile
                    ) ?: rootBackend.resolveSharedPrefsPath(
                        rootInfo.activeUserId,
                        s.activePackageName,
                        bundle.profile
                    )
                    val bytes = rootBackend.readBytes(prefsPath).getOrThrow()
                    prefsName = File(prefsPath).name
                    stagedPrefsFile = File(stageDir, "prefs.xml").also { f ->
                        withContext(Dispatchers.IO) { f.writeBytes(bytes) }
                    }
                }

                check(stagedMap.isNotEmpty() || stagedPrefsFile != null) { bi("Hãy chọn ít nhất 1 tệp để sao lưu", "Select at least one file to back up.") }

                val ts = SimpleDateFormat("yyyy_MM_dd_HH_mm_ss", Locale.US).format(Date())
                val defaultBase = "${bundle.profile.id}_$ts"
                val cleanBase = AppStoragePaths.sanitizeFileBaseName(
                    rawName = customName.trim().removeSuffix(RustCoreEngine.SKDB_EXTENSION),
                    fallback = defaultBase
                )
                val targetFile = File(storagePaths.getBackupsDir(), "$cleanBase${RustCoreEngine.SKDB_EXTENSION}")

                withContext(Dispatchers.IO) {
                    rustCore.createBackupFromStaging(
                        targetFile = targetFile,
                        profile = bundle.profile,
                        packageName = s.activePackageName,
                        stagedGameFiles = stagedMap,
                        sharedPrefsFileName = prefsName,
                        stagedSharedPrefsFile = stagedPrefsFile,
                        sanitizeAccountData = sanitizeAccount,
                        appVersion = context.editorVersion()
                    )
                }

                _uiState.update {
                    it.copy(
                        statusMessage = bi(
                            "Đã tạo backup .skdb v2 (Rust Core): ${targetFile.name}",
                            "Created .skdb v2 backup (Rust Core): ${targetFile.name}"
                        )
                    )
                }
                refresh()
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = bi("Tạo backup thất bại: ${e.message}", "Backup failed. ${e.message}")) }
            } finally {
                stageDir.deleteRecursively()
            }
        }
    }

    fun restoreBackup(archive: BackupArchiveInfo, selectedArchivePaths: Set<String>) {
        if (_uiState.value.isLoading) return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            val stageDir = File(context.cacheDir, "restore_stage_${System.nanoTime()}").apply { mkdirs() }
            try {
                val s = _uiState.value
                val rootInfo = rootProber.probe()
                check(rootInfo.hasRoot) { bi("Cần quyền Root để khôi phục dữ liệu vào game", "Root is required to restore game data.") }
                check(selectedArchivePaths.isNotEmpty()) { bi("Hãy chọn ít nhất 1 tệp để khôi phục", "Select at least one file to restore.") }

                val targetProfileId = archive.manifest?.gameProfileId ?: s.activeProfileId
                val bundle = profileRepository.getSoulKnightBundle()
                require(targetProfileId == bundle.profile.id) { bi("Lưu trữ không thuộc Soul Knight", "This archive does not belong to Soul Knight.") }
                val targetPkg = archive.manifest?.packageName?.ifBlank { null } ?: s.activePackageName
                check(targetPkg.isNotBlank()) { bi("Không xác định được gói game đích", "Unable to identify the target game.") }
                check(targetPkg == session.environment(refresh = true).pkg) {
                    bi("Chuyển sang $targetPkg trước khi khôi phục.", "Switch to $targetPkg before restoring.")
                }

                val fresh = rustCore.inspectBackup(File(archive.filePath))
                check(fresh == archive) { bi("Gói đã thay đổi. Hãy làm mới.", "Backup changed. Refresh first.") }
                fresh.requireMatchingGame(bundle.profile.id, targetPkg)
                val target = engine.liveTarget(bundle.profile, targetPkg)
                val extracted = withContext(Dispatchers.IO) {
                    rustCore.verifyAndExtractToStaging(File(archive.filePath), selectedArchivePaths, stageDir)
                }

                check(extracted.isNotEmpty() && extracted.size == selectedArchivePaths.size)
                val files = withContext(Dispatchers.IO) {
                    val staged = linkedMapOf<String, ByteArray>()
                    for (item in extracted) {
                        val name = item.targetRelativePath
                        check(File(name).name == name && name !in setOf("", ".", ".."))
                        val path = if (item.isSharedPrefs) {
                            checkNotNull(target.targets.prefsFile) { bi("Thiếu playerprefs.xml.", "Missing playerprefs.xml.") }
                        } else "${target.filesDir}/$name"
                        check(path !in staged)
                        staged[path] = File(item.extractedDiskPath).readBytes()
                    }
                    staged
                }
                val count = engine.restoreFiles(bundle.profile, target, files)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        statusMessage = restoreMessage(count, fresh.manifest != null)
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = bi("Khôi phục thất bại: ${e.message}", "Restore failed. ${e.message}")) }
            } finally {
                stageDir.deleteRecursively()
            }
        }
    }

    fun exportToSharedFolder(archive: BackupArchiveInfo, filtered: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val sharedDir = File(_uiState.value.sharedFolderPath ?: "/sdcard/Pictures", "dmedit_backups")
                sharedDir.mkdirs()
                val source = File(archive.filePath)
                check(rustCore.inspectBackup(source) == archive) {
                    bi("Gói đã thay đổi. Hãy làm mới.", "Backup changed. Refresh first.")
                }
                val stage = File(context.cacheDir, "export_" + System.nanoTime()).apply { mkdirs() }
                try {
                    val file = if (filtered) {
                        val manifest = requireNotNull(archive.manifest)
                        val profile = profileRepository.getSoulKnightBundle().profile
                        require(manifest.gameProfileId == profile.id && manifest.packageName in profile.packages)
                        val extracted = rustCore.verifyAndExtractToStaging(source, null, stage)
                        val files = extracted.filterNot { it.isSharedPrefs }.associate {
                            it.targetRelativePath to File(it.extractedDiskPath)
                        }
                        require(files.isNotEmpty()) { bi("Không có tệp game để xuất.", "No game files to export.") }
                        // Never publish the original XML, even temporarily in shared storage.
                        val output = File(stage, "filtered_" + System.currentTimeMillis() + ".skdb")
                        rustCore.createBackupFromStaging(output, profile, manifest.packageName, files,
                            sanitizeAccountData = true, appVersion = context.editorVersion())
                        output
                    } else source
                    val dest = File(sharedDir, file.name)
                    check(dest.createNewFile()) { bi("Tệp đích đã tồn tại.", "Destination file already exists.") }
                    try {
                        file.inputStream().use { input -> dest.outputStream().use { input.copyTo(it) } }
                    } catch (e: Exception) {
                        dest.delete()
                        throw e
                    }
                    dest.absolutePath
                } finally {
                    stage.deleteRecursively()
                }
            }.onSuccess { destPath ->
                _uiState.update { it.copy(statusMessage = bi("Đã xuất $destPath", "Exported $destPath"), errorMessage = null) }
            }.onFailure { e ->
                _uiState.update { it.copy(errorMessage = bi("Xuất thất bại. ", "Export failed. ") + e.message) }
            }
        }
    }

    fun importBackupUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val tempFile = File(context.cacheDir, "import_check_${System.nanoTime()}${RustCoreEngine.SKDB_EXTENSION}")
                val name = "imported_${System.currentTimeMillis()}${RustCoreEngine.SKDB_EXTENSION}"
                val dest = File(storagePaths.getBackupsDir(), name)
                withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            tempFile.outputStream().use { output -> input.copyTo(output) }
                        } ?: error(bi("Không đọc được tệp đã chọn", "Unable to read the selected file."))
                        val info = rustCore.inspectBackup(tempFile)
                        require(info.entryNames.isNotEmpty()) { bi("Tệp backup .skdb trống, không chứa tệp save nào", "This .skdb backup contains no save files.") }
                        tempFile.copyTo(dest, overwrite = true)
                    } finally {
                        tempFile.delete()
                    }
                }
                dest.name
            }.onSuccess { importedName ->
                _uiState.update {
                    it.copy(
                        statusMessage = bi("Đã nhập backup: $importedName", "Imported backup: $importedName")
                    )
                }
                refresh()
            }.onFailure { e ->
                _uiState.update {
                    it.copy(
                        errorMessage = bi(
                            "Tệp backup không hợp lệ: ${e.message}",
                            "Invalid backup archive: ${e.message}"
                        )
                    )
                }
            }
        }
    }

    fun deleteBackup(archive: BackupArchiveInfo) {
        viewModelScope.launch(Dispatchers.IO) {
            listLock.withLock {
                if (File(archive.filePath).delete()) {
                    metadata.keys.removeAll { it.path == archive.filePath }
                    _uiState.update { state ->
                        state.copy(backups = state.backups.filterNot { it.filePath == archive.filePath },
                            statusMessage = bi("Đã xóa ", "Deleted ") + archive.fileName)
                    }
                } else {
                    _uiState.update { it.copy(errorMessage = bi("Không thể xóa ", "Cannot delete ") + archive.fileName) }
                }
            }
        }
    }
}
