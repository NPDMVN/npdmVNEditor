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
import com.dmedit.core.shell.requireBackupSpace
import com.dmedit.core.shell.requireWritable
import com.dmedit.core.shell.RestorePreview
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

enum class BackupVerificationStatus {
    UNVERIFIED,
    VERIFIED,
    CORRUPTED,
    LEGACY
}

internal fun restoreMessage(count: Int, verified: Boolean) = if (verified)
    bi("Đã kiểm tra SHA-256 và khôi phục $count tệp.", "Verified SHA-256 and restored $count file(s).")
else bi("Đã khôi phục $count tệp Legacy. Gói này không có SHA-256 để đối chiếu.",
    "Restored $count legacy file(s). No SHA-256 checksums were available.")

data class PendingRestore(val archive: BackupArchiveInfo, val fingerprint: String, val preview: RestorePreview)

data class BackupsUiState(
    val pendingRestore: PendingRestore? = null,
    val isLoading: Boolean = true,
    val backupsDirPath: String = "",
    val sharedFolderPath: String? = null,
    val activeProfileId: String = "",
    val activeProfileName: String = "",
    val activePackageName: String = "",
    val unreadable: List<String> = emptyList(),
    val backups: List<BackupArchiveInfo> = emptyList(),
    val verificationStatus: Map<String, BackupVerificationStatus> = emptyMap(),
    val verifyingPath: String? = null,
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

    private val checks = mutableMapOf<String, ArchiveCheck>()
    private val restoreLock = kotlinx.coroutines.sync.Mutex()
    private val listLock = kotlinx.coroutines.sync.Mutex()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            session.environment.collect { env ->
                if (env != null && _uiState.value.activePackageName != env.pkg) {
                    _uiState.update { it.copy(activePackageName = env.pkg, availableGameFiles = emptyList(), hasSharedPrefs = false, pendingRestore = null) }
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
        val unreadable = mutableListOf<String>()
        val archiveList = dir.listFiles { f -> f.isFile && f.name.endsWith(RustCoreEngine.SKDB_EXTENSION, true) }
            .orEmpty().sortedByDescending { it.lastModified() }
            .mapNotNull { file ->
                runCatching {
                    rustCore.inspectBackup(file).also { require(it.entryNames.isNotEmpty()) }
                }.onFailure { unreadable += file.name }.getOrNull()
            }
        val livePaths = archiveList.map { it.filePath }.toSet()
        val invalidated = checks.keys.filter { it !in livePaths || !checks.getValue(it).stillMatches(File(it)) }
        invalidated.forEach { checks.remove(it) }
        val status = checks.mapValues { it.value.status }
        _uiState.update {
            it.copy(
                isLoading = false,
                backupsDirPath = dir.absolutePath,
                sharedFolderPath = env.root.sharedFolderPath,
                activeProfileId = env.bundle.profile.id,
                activeProfileName = env.bundle.profile.displayName,
                activePackageName = env.pkg,
                unreadable = unreadable,
                backups = archiveList,
                verificationStatus = status,
                statusMessage = it.statusMessage.takeIf { invalidated.isEmpty() }
            )
        }
    }

    fun verifyBackupIntegrity(archive: BackupArchiveInfo) {
        if (_uiState.value.verifyingPath != null) return
        if (archive.manifest == null || archive.isLegacySkdb) {
            _uiState.update { it.copy(statusMessage = bi("Legacy không có SHA-256.", "Legacy has no SHA-256.")) }
            return
        }
        val path = archive.filePath
        _uiState.update { it.copy(verifyingPath = path, errorMessage = null, statusMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            listLock.withLock {
                val stage = File(context.cacheDir, "verify_${System.nanoTime()}").apply { mkdirs() }
                val source = File(path)
                checks.remove(path)
                try {
                    val manifest = requireNotNull(archive.manifest)
                    val hash = source.archiveFingerprint()
                    check(rustCore.inspectBackup(source) == archive) {
                        bi("Gói đã thay đổi. Hãy làm mới.", "Backup changed. Refresh first.")
                    }
                    stage.requireBackupSpace(manifest.entries.sumOf { it.sizeBytes }, archive.entryNames.size)
                    val verified = runCatching {
                        val entries = rustCore.verifyAndExtractToStaging(source, null, stage)
                        check(entries.size == archive.entryNames.size)
                    }
                    check(source.archiveFingerprint() == hash) {
                        bi("Gói đã thay đổi khi kiểm tra.", "Backup changed during verification.")
                    }
                    val status = if (verified.isSuccess) BackupVerificationStatus.VERIFIED else BackupVerificationStatus.CORRUPTED
                    checks[path] = ArchiveCheck(hash, status)
                    verified.getOrThrow()
                    _uiState.update { it.copy(statusMessage = bi(
                        "Đã xác minh SHA-256 của ${archive.entryNames.size} tệp trong ${archive.fileName}.",
                        "Verified SHA-256 for ${archive.entryNames.size} files in ${archive.fileName}.")) }
                } catch (ex: Exception) {
                    _uiState.update { it.copy(errorMessage = bi("Không thể xác minh. ", "Verification failed. ") + ex.message) }
                } finally {
                    stage.deleteRecursively()
                    val status = checks.mapValues { it.value.status }
                    _uiState.update { it.copy(verifyingPath = null, verificationStatus = status) }
                }
            }
        }
    }

    suspend fun prepareBackup(): Boolean = withContext(Dispatchers.IO) {
        val env = session.environment()
        runCatching {
            check(env.root.hasRoot) { env.root.diagnosticMessage }
            val files = session.files(env.filesDir, env.bundle.profile, refresh = true).getOrThrow().filterNot { it.stat.isDirectory }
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

                val selected = s.availableGameFiles.filter { it.name in selectedFiles }
                check(selected.size == selectedFiles.size)
                stageDir.requireBackupSpace(selected.sumOf { it.stat.sizeBytes }, selected.size)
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
                val dir = storagePaths.getBackupsDir()
                val staged = stagedMap.values.toList() + listOfNotNull(stagedPrefsFile)
                dir.requireBackupSpace(staged.sumOf { it.length() }, staged.size)
                val targetFile = createUniqueBackup(dir, cleanBase) { output ->
                    rustCore.createBackupFromStaging(
                        targetFile = output,
                        profile = bundle.profile,
                        packageName = s.activePackageName,
                        stagedGameFiles = stagedMap,
                        sharedPrefsFileName = prefsName,
                        stagedSharedPrefsFile = stagedPrefsFile,
                        sanitizeAccountData = sanitizeAccount && stagedPrefsFile != null,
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

    fun previewRestore(archive: BackupArchiveInfo, selectedArchivePaths: Set<String>) {
        if (_uiState.value.isLoading || !restoreLock.tryLock()) return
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

                check(!archive.hasSharedEntries()) {
                    bi("Dùng Chuyển UID để nạp bản chia sẻ.", "Use Transfer UID to import a share copy.")
                }
                val source = File(archive.filePath)
                val fingerprint = source.archiveFingerprint()
                val fresh = rustCore.inspectBackup(source)
                check(fresh == archive) { bi("Gói đã thay đổi. Hãy làm mới.", "Backup changed. Refresh first.") }
                fresh.requireMatchingGame(bundle.profile.id, targetPkg)
                val target = engine.liveTarget(bundle.profile, targetPkg)
                target.installedGameVersion.requireWritable()
                fresh.manifest?.let { manifest ->
                    val selected = manifest.entries.filter { it.archivePath in selectedArchivePaths }
                    stageDir.requireBackupSpace(selected.sumOf { it.sizeBytes }, selected.size)
                }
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
                val preview = engine.previewRestore(bundle.profile, target, files)
                check(source.archiveFingerprint() == fingerprint) {
                    bi("Gói đã thay đổi. Hãy xem lại.", "Backup changed. Review again.")
                }
                _uiState.update { it.copy(isLoading = false, pendingRestore = PendingRestore(archive, fingerprint, preview)) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = bi("Không thể xem trước. ", "Cannot preview. ") + e.message) }
            } finally {
                stageDir.deleteRecursively()
                restoreLock.unlock()
            }
        }
    }

    fun cancelRestore() = _uiState.update { it.copy(pendingRestore = null) }

    fun confirmRestore(pending: PendingRestore) {
        if (_uiState.value.pendingRestore !== pending || !restoreLock.tryLock()) return
        _uiState.update { it.copy(isLoading = true, pendingRestore = null, statusMessage = null, errorMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val source = File(pending.archive.filePath)
                check(source.archiveFingerprint() == pending.fingerprint && rustCore.inspectBackup(source) == pending.archive) {
                    bi("Gói đã thay đổi. Hãy xem lại.", "Backup changed. Review again.")
                }
                val count = engine.applyRestore(pending.preview)
                _uiState.update { it.copy(isLoading = false, statusMessage = restoreMessage(count, pending.archive.manifest != null)) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, errorMessage = bi("Khôi phục thất bại. ", "Restore failed. ") + e.message) }
            } finally {
                restoreLock.unlock()
            }
        }
    }

    fun exportToSharedFolder(archive: BackupArchiveInfo, filtered: Boolean, selectedUid: String?) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val sharedDir = File(_uiState.value.sharedFolderPath ?: "/sdcard/Pictures", "dmedit_backups")
                check(sharedDir.isDirectory || sharedDir.mkdirs()) {
                    bi("Không tạo được thư mục chia sẻ.", "Cannot create shared folder.")
                }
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
                        val names = manifest.entries.filterNot { it.isSharedPrefs }.map { it.targetRelativePath }
                        val plan = sharePlan(names, selectedUid)
                        require(plan.isNotEmpty()) { bi("Không có tệp phù hợp để chia sẻ.", "No eligible files to share.") }
                        val selected = manifest.entries.filter { !it.isSharedPrefs && it.targetRelativePath in plan }
                        stage.requireBackupSpace(Math.multiplyExact(selected.sumOf { it.sizeBytes }, 3L), selected.size)
                        val extracted = rustCore.verifyAndExtractToStaging(source, selected.map { it.archivePath }.toSet(), stage)
                        check(extracted.size == selected.size)
                        val anonymizedFiles = LinkedHashMap<String, File>()
                        val ids = sourceUids(names)
                        for (item in extracted) {
                            val original = item.targetRelativePath
                            val shared = plan.getValue(original)
                            val rule = requireNotNull(rustCore.matchFileRule(profile, original))
                            val raw = File(item.extractedDiskPath).readBytes()
                            val text = rustCore.decryptBytes(profile, rule.codec, raw).decodeToString(throwOnInvalidSequence = true)
                            val cleaned = filteredJson(text, profile.sanitizer.jsonStripKeys, ids)
                            val bytes = rustCore.minifyJson(cleaned).getOrThrow().toByteArray()
                            val encoded = rustCore.encryptBytes(profile, rule.codec, bytes, raw)
                            check(rustCore.decryptBytes(profile, rule.codec, encoded).contentEquals(bytes))
                            anonymizedFiles[shared] = File(stage, "anon_$shared").apply { writeBytes(encoded) }
                        }
                        val output = File(stage, "shared_filtered_" + System.currentTimeMillis() + ".skdb")
                        rustCore.createBackupFromStaging(output, profile, manifest.packageName, anonymizedFiles,
                            sanitizeAccountData = true, appVersion = context.editorVersion())
                        val result = rustCore.inspectBackup(output)
                        check(result.entryNames.toSet() == anonymizedFiles.keys.map { "files/$it" }.toSet())
                        for ((name, disk) in anonymizedFiles) {
                            check(rustCore.verifyAndReadEntry(output, "files/$name").contentEquals(disk.readBytes()))
                        }
                        output
                    } else source
                    sharedDir.requireBackupSpace(file.length(), 1)
                    copyNewBackup(file, sharedDir, file.nameWithoutExtension).absolutePath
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
                val dest = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            tempFile.outputStream().use { output -> input.copyTo(output) }
                        } ?: error(bi("Không đọc được tệp đã chọn", "Unable to read the selected file."))
                        val info = rustCore.inspectBackup(tempFile)
                        require(info.entryNames.isNotEmpty()) { bi("Tệp backup .skdb trống, không chứa tệp save nào", "This .skdb backup contains no save files.") }
                        val dir = storagePaths.getBackupsDir()
                        dir.requireBackupSpace(tempFile.length(), 1)
                        copyNewBackup(tempFile, dir, name.removeSuffix(RustCoreEngine.SKDB_EXTENSION))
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
                    checks.remove(archive.filePath)
                    _uiState.update { state ->
                        state.copy(verificationStatus = state.verificationStatus - archive.filePath,
                            backups = state.backups.filterNot { it.filePath == archive.filePath },
                            statusMessage = bi("Đã xóa ", "Deleted ") + archive.fileName)
                    }
                } else {
                    _uiState.update { it.copy(errorMessage = bi("Không thể xóa ", "Cannot delete ") + archive.fileName) }
                }
            }
        }
    }
}
