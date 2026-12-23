package com.dmedit.core.shell

import android.content.Context
import com.dmedit.core.model.FileStat
import com.dmedit.core.model.GameProfile
import com.dmedit.core.model.SaveFileEntry
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

interface FileSystemBackend {
    suspend fun listDirectory(dirPath: String, profile: GameProfile): Result<List<SaveFileEntry>>
    suspend fun statFile(path: String, includeSelinux: Boolean = false): FileStat?
    suspend fun readBytes(path: String): Result<ByteArray>
    suspend fun writeBytesTransactional(
        path: String,
        bytes: ByteArray,
        packageNameToStop: String? = null,
        createRollback: Boolean = true
    ): Result<File?>
    suspend fun deleteFile(path: String): Result<Unit>
    suspend fun renameFile(oldPath: String, newPath: String): Result<Unit>
    suspend fun exists(path: String): Boolean
    suspend fun forceStopPackage(packageName: String): Result<Unit>
    suspend fun softRebootSystemServer(): Result<Unit>
    suspend fun fullRebootDevice(): Result<Unit>
}

@Singleton
class AndroidRootBackend @Inject constructor(
    @ApplicationContext private val context: Context,
    private val rootProber: AdaptiveRootProber,
    private val gate: GameWriteGate
) : FileSystemBackend {

    private val stagingDir: File
        get() = File(context.cacheDir, "staging").apply { mkdirs() }

    private val rollbackDir: File
        get() = File(context.cacheDir, "rollback").apply { mkdirs() }

    fun resolveGameDataRoot(userId: Int, packageName: String): String =
        "/data/user/$userId/$packageName"

    fun resolveGameFilesDir(userId: Int, packageName: String, profile: GameProfile): String =
        "${resolveGameDataRoot(userId, packageName)}/${profile.paths.filesDir.trim('/')}"

    fun resolveSharedPrefsPath(userId: Int, packageName: String, profile: GameProfile): String =
        "${resolveGameDataRoot(userId, packageName)}/${profile.paths.resolveSharedPrefs(packageName).trimStart('/')}"

    fun resolveSsaidPath(userId: Int): String = "/data/system/users/$userId/settings_ssaid.xml"

    @Volatile private var matcher: Pair<GameProfile, SoulKnightFileMatcher>? = null

    fun matcherFor(profile: GameProfile): SoulKnightFileMatcher =
        matcher?.takeIf { it.first === profile }?.second
            ?: SoulKnightFileMatcher(profile).also { matcher = profile to it }

    private suspend fun listMetadata(dir: String): List<Pair<String, FileStat>> {
        val quoted = ShellEscaper.quote(dir)
        rootProber.rustHelperPath?.takeIf { it.isNotBlank() }?.let { helper ->
            val result = rootProber.execRoot("$helper ls $quoted")
            if (result.isSuccess) {
                runCatching { parseHelperListing(result.stdoutText) }.getOrNull()?.let { return it }
            }
        }
        // A non-matching glob remains literal on Android. Check it before calling stat.
        val stat = rootProber.buildToolCommand("stat", "-c '%a|%u|%g|%s|%F|%n' \"\$@\"")
        val result = rootProber.execRoot(
            "(cd $quoted && set -- ./* && { [ -e \"\$1\" ] || [ -L \"\$1\" ] || exit 0; $stat; })"
        )
        check(result.isSuccess) { bi("Không đọc được thư mục '$dir': ${result.stderrText}", "Cannot read directory '$dir': ${result.stderrText}") }
        return result.stdout.map(::parseStatRow)
    }

    override suspend fun listDirectory(dirPath: String, profile: GameProfile): Result<List<SaveFileEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanDir = dirPath.trimEnd('/').ifBlank { "/" }
                val rules = matcherFor(profile)
                val entries = listMetadata(cleanDir).mapNotNull { (name, stat) ->
                    if (name.isBlank() || name.startsWith('.') || '/' in name) return@mapNotNull null
                    val fullPath = File(cleanDir, name).path
                    val matchedRule = if (stat.isDirectory) null else rules.match(name)
                    SaveFileEntry(
                        name = name,
                        fullPath = fullPath,
                        relativePath = name,
                        stat = stat,
                        matchedRule = matchedRule,
                        isGameRelevant = matchedRule != null ||
                            name.endsWith(".data", ignoreCase = true) ||
                            name.endsWith(".xml", ignoreCase = true) ||
                            name.endsWith(".json", ignoreCase = true) ||
                            name.endsWith(".rij", ignoreCase = true) ||
                            name.endsWith(".new", ignoreCase = true)
                    )
                }

                entries.sortedWith(
                    compareBy<SaveFileEntry> { entry ->
                        val lower = entry.name.lowercase()
                        val hasSchema = !entry.matchedRule?.visualSchema.isNullOrBlank()
                        val isModern = lower.endsWith(".data.new") || lower.endsWith(".data.rij")
                        when {
                            !entry.stat.isDirectory && lower == "game.data" -> 0
                            !entry.stat.isDirectory && hasSchema && isModern -> 1
                            !entry.stat.isDirectory && isModern -> 2
                            !entry.stat.isDirectory && hasSchema -> 3
                            !entry.stat.isDirectory && entry.matchedRule != null -> 4
                            entry.stat.isDirectory -> 5
                            else -> 6
                        }
                    }.thenBy { it.name.lowercase() }
                )
            }
        }

    override suspend fun statFile(path: String, includeSelinux: Boolean): FileStat? = withContext(Dispatchers.IO) {
        val qPath = ShellEscaper.quote(path)
        var parsedStat: FileStat? = null

        // 1. Prefer native Rust root helper (`dmedit-helper stat`) for exact JSON stat output
        val helper = rootProber.rustHelperPath
        if (!helper.isNullOrBlank()) {
            val hRes = rootProber.execRoot("$helper stat $qPath")
            if (hRes.isSuccess && hRes.stdout.isNotEmpty()) {
                parsedStat = runCatching {
                    val obj = Json.parseToJsonElement(hRes.stdout.first().trim()) as? JsonObject ?: return@runCatching null
                    FileStat(
                        modeOctal = (obj["modeOctal"] as? JsonPrimitive)?.content ?: "660",
                        uid = (obj["uid"] as? JsonPrimitive)?.intOrNull ?: 0,
                        gid = (obj["gid"] as? JsonPrimitive)?.intOrNull ?: 0,
                        sizeBytes = (obj["sizeBytes"] as? JsonPrimitive)?.longOrNull ?: 0L,
                        isDirectory = (obj["isDirectory"] as? JsonPrimitive)?.booleanOrNull ?: false,
                        isSymlink = (obj["isSymlink"] as? JsonPrimitive)?.booleanOrNull ?: false
                    )
                }.getOrNull()
            }
        }

        // 2. Fallback to Toybox/BusyBox `stat`
        if (parsedStat == null) {
            val statCmd = rootProber.buildToolCommand("stat", "-c '%a %u %g %s %F' $qPath")
            val res = rootProber.execRoot(statCmd)
            if (res.isSuccess && res.stdout.isNotEmpty()) {
                val parts = res.stdout.first().trim().split(Regex("\\s+"), limit = 5)
                if (parts.size >= 4) {
                    val fileType = parts.getOrNull(4)?.lowercase().orEmpty()
                    parsedStat = FileStat(
                        modeOctal = parts[0],
                        uid = parts[1].toIntOrNull() ?: 0,
                        gid = parts[2].toIntOrNull() ?: 0,
                        sizeBytes = parts[3].toLongOrNull() ?: 0L,
                        isDirectory = fileType.contains("directory"),
                        isSymlink = fileType.contains("symbolic link")
                    )
                }
            }
        }

        val base = parsedStat ?: return@withContext null

        if (!includeSelinux) return@withContext base
        val selinuxRes = rootProber.execRoot("ls -Zd $qPath 2>/dev/null")
        val selinuxCtx = selinuxRes.stdout.firstOrNull()
            ?.trim()
            ?.split(Regex("\\s+"))
            ?.firstOrNull { it.contains(":") && it.startsWith("u:") }

        base.copy(selinuxContext = selinuxCtx)
    }

    override suspend fun readBytes(path: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val tempOut = File(stagingDir, "read_${System.nanoTime()}.bin")
            try {
                val qSrc = ShellEscaper.quote(path)
                val qDst = ShellEscaper.quote(tempOut.absolutePath)
                val cpCmd = rootProber.buildToolCommand("cp", "-f $qSrc $qDst")
                val chmodCmd = rootProber.buildToolCommand("chmod", "644 $qDst")
                val res = rootProber.execRoot("$cpCmd && $chmodCmd")
                check(res.isSuccess && tempOut.exists()) {
                    bi("Không thể đọc tệp '$path': ${res.stderrText}", "Cannot read file '$path': ${res.stderrText}")
                }
                tempOut.readBytes()
            } finally {
                tempOut.delete()
            }
        }
    }

    override suspend fun writeBytesTransactional(
        path: String,
        bytes: ByteArray,
        packageNameToStop: String?,
        createRollback: Boolean
    ): Result<File?> = withContext(Dispatchers.IO) {
        runCatching { gate.forPath(path) {
            val inferredPkg = extractPackageFromAppDataPath(path)
            if (!packageNameToStop.isNullOrBlank()) {
                forceStopPackage(packageNameToStop)
                if (!inferredPkg.isNullOrBlank() && inferredPkg != packageNameToStop) {
                    forceStopPackage(inferredPkg)
                }
            }

            val existingStat = statFile(path, includeSelinux = true)
            var rollbackFile: File? = null

            if (createRollback && existingStat != null && !existingStat.isDirectory) {
                val orig = readBytes(path).getOrThrow()
                val snapshot = File.createTempFile("rollback_", ".bin", rollbackDir)
                snapshot.writeBytes(orig)
                rollbackFile = snapshot
            }

            stagingDir.setReadable(true, false)
            stagingDir.setExecutable(true, false)
            val stageFile = File(stagingDir, "write_${System.nanoTime()}.bin")
            try {
                stageFile.writeBytes(bytes)
                stageFile.setReadable(true, false)
                val parentDir = File(path).parent ?: "/"
                val grandParentDir = File(parentDir).parent
                val tmpTarget = "$path.dmedit.${System.nanoTime()}.tmp"

                val qStage = ShellEscaper.quote(stageFile.absolutePath)
                val qTmpTarget = ShellEscaper.quote(tmpTarget)
                val qTarget = ShellEscaper.quote(path)
                val qParent = ShellEscaper.quote(parentDir)

                // Derive reliable owner UID/GID — auto-heal if file was previously owned by root (uid=0) inside /data/user|data/
                val needParent = existingStat == null || existingStat.uid == 0 || existingStat.selinuxContext == null
                val parentStat = if (needParent) statFile(parentDir, includeSelinux = true) else null
                val grandParentStat = if (needParent && (parentStat?.uid ?: 0) == 0)
                    grandParentDir?.let { statFile(it) } else null
                val isAppDataPath = path.startsWith("/data/user/") || path.startsWith("/data/data/")
                val targetUid = when {
                    existingStat != null && existingStat.uid > 0 -> existingStat.uid
                    parentStat != null && parentStat.uid > 0 -> parentStat.uid
                    isAppDataPath && grandParentStat != null && grandParentStat.uid > 0 -> grandParentStat.uid
                    else -> existingStat?.uid ?: 0
                }
                val targetGid = when {
                    existingStat != null && existingStat.gid > 0 -> existingStat.gid
                    parentStat != null && parentStat.gid > 0 -> parentStat.gid
                    isAppDataPath && grandParentStat != null && grandParentStat.gid > 0 -> grandParentStat.gid
                    else -> targetUid
                }
                val targetSelinux = existingStat?.selinuxContext ?: parentStat?.selinuxContext
                val modeToApply = if (existingStat != null && existingStat.modeOctal.matches(Regex("^[0-7]{3,4}$"))) {
                    existingStat.modeOctal
                } else {
                    "660"
                }

                // Step 1: Try native Rust `dmedit-helper atomic-write` first (zero Toybox quoting/flag quirks)
                var writeSucceeded = false
                var helperError = ""
                val helper = rootProber.rustHelperPath
                if (!helper.isNullOrBlank()) {
                    val hCmd = "$helper atomic-write $qStage $qTarget $modeToApply $targetUid $targetGid"
                    val hRes = rootProber.execRoot(hCmd)
                    if (hRes.isSuccess) {
                        writeSucceeded = true
                    } else {
                        helperError = hRes.stderrText.ifBlank { "exit=${hRes.exitCode}" }
                    }
                }

                // Step 2: POSIX shell fallback (mkdir -> cp && mv -> cat > && mv) — NEVER mask with trailing `|| true`!
                if (!writeSucceeded) {
                    val mkdirRes = rootProber.execRoot(rootProber.buildToolCommand("mkdir", "-p $qParent"))
                    check(mkdirRes.isSuccess) {
                        bi(
                            "Không tạo được thư mục '$parentDir': ${mkdirRes.stderrText.ifBlank { mkdirRes.stdoutText }}",
                            "Cannot create directory '$parentDir': ${mkdirRes.stderrText.ifBlank { mkdirRes.stdoutText }}"
                        )
                    }

                    val stage = rootProber.buildToolCommand("cp", "$qStage $qTmpTarget")
                    val owner = rootProber.buildToolCommand("chown", "$targetUid:$targetGid $qTmpTarget")
                    val mode = rootProber.buildToolCommand("chmod", "$modeToApply $qTmpTarget")
                    val replace = rootProber.buildToolCommand("mv", "-f $qTmpTarget $qTarget")
                    val writeRes = rootProber.execRoot(
                        "($stage || cat $qStage > $qTmpTarget) && $owner && $mode && sync && $replace"
                    )
                    if (!writeRes.isSuccess) {
                        rootProber.execRoot(rootProber.buildToolCommand("rm", "-f $qTmpTarget"))
                        error(bi("Ghi tệp thất bại", "Write failed") +
                            " '$path' helper=[$helperError] shell=[" + writeRes.stderrText + "]")
                    }
                }

                // Step 3: Restore SELinux context in an ISOLATED command so permissive/disabled SELinux never masks errors
                if (!targetSelinux.isNullOrBlank()) {
                    rootProber.execRoot("chcon ${ShellEscaper.quote(targetSelinux)} $qTarget 2>/dev/null")
                } else {
                    rootProber.execRoot("restorecon $qTarget 2>/dev/null")
                }

                // Step 4: Flush filesystem buffers on emulators (LDPlayer)
                rootProber.execRoot("sync 2>/dev/null")

                // Step 5: Mandatory post-write disk read-back verification!
                val verifyBytes = readBytes(path).getOrElse { err ->
                    error(bi("Đã ghi nhưng không đọc kiểm chứng lại được '$path': ${err.message}", "Written but failed to read back '$path': ${err.message}"))
                }
                check(verifyBytes.contentEquals(bytes)) {
                    bi(
                        "Xác thực ghi đĩa thất bại cho '$path' (mong đợi ${bytes.size} bytes, thực tế trên đĩa ${verifyBytes.size} bytes). Hãy kiểm tra quyền Root/SELinux.",
                        "Disk write verification failed for '$path' (expected ${bytes.size} bytes, actual ${verifyBytes.size} bytes). Check Root/SELinux permissions."
                    )
                }

                rollbackFile
            } finally {
                stageFile.delete()
            }
        } }
    }

    private fun extractPackageFromAppDataPath(path: String): String? {
        val m = Regex("^/data/(?:user/\\d+|data)/([^/]+)/").find(path)
        return m?.groupValues?.getOrNull(1)
    }

    override suspend fun deleteFile(path: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { gate.forPath(path) {
            val cmd = rootProber.buildToolCommand("rm", "-rf ${ShellEscaper.quote(path)}")
            val res = rootProber.execRoot(cmd)
            check(res.isSuccess) { bi("Xóa thất bại: ${res.stderrText}", "Delete failed: ${res.stderrText}") }
        } }
    }

    override suspend fun renameFile(oldPath: String, newPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching { gate.forPath(oldPath) {
            val cmd = rootProber.buildToolCommand(
                "mv",
                "-f ${ShellEscaper.quote(oldPath)} ${ShellEscaper.quote(newPath)}"
            )
            val res = rootProber.execRoot(cmd)
            check(res.isSuccess) { bi("Đổi tên thất bại: ${res.stderrText}", "Rename failed: ${res.stderrText}") }
        } }
    }

    override suspend fun exists(path: String): Boolean = withContext(Dispatchers.IO) {
        rootProber.execRoot("[ -e ${ShellEscaper.quote(path)} ]").isSuccess
    }

    internal suspend fun removeSaveFile(path: String) = gate.forPath(path) {
        val result = rootProber.execRoot(rootProber.buildToolCommand("rm", "-f ${ShellEscaper.quote(path)}"))
        check(result.isSuccess) { bi("Không xóa được $path", "Cannot remove $path") }
    }

    internal suspend fun checkStopped(packageName: String) {
        val result = rootProber.execRoot("ps -A 2>/dev/null || ps")
        if (!result.isSuccess || result.stdout.isEmpty() || result.stdout.any {
            val process = it.trim().substringAfterLast(' ')
            process == packageName || process.startsWith("$packageName:")
        }) throw RecoveryProblem("Hãy thoát hẳn game rồi thử lại.", "Close the game completely and retry.")
    }

    internal suspend fun readOptional(path: String): ByteArray? {
        val file = ShellEscaper.quote(path)
        val parent = ShellEscaper.quote(checkNotNull(File(path).parent))
        val res = rootProber.execRoot(
            "if [ -L $file ]; then echo unsafe; elif [ -f $file ]; then echo file; " +
                "elif [ -d $parent ] && [ -x $parent ] && [ ! -e $file ]; then echo absent; else echo unknown; fi"
        )
        check(res.isSuccess)
        return when (res.stdout.singleOrNull()?.trim()) {
            "file" -> readBytes(path).getOrThrow()
            "absent" -> null
            else -> error(bi("Không kiểm tra được $path", "Cannot verify $path"))
        }
    }

    override suspend fun forceStopPackage(packageName: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val qPkg = ShellEscaper.quote(packageName)
            val res = rootProber.execRoot("am force-stop $qPkg 2>/dev/null || killall $qPkg 2>/dev/null")
            check(res.isSuccess) { bi("Không dừng được tiến trình $packageName", "Cannot force-stop $packageName") }
        }
    }

    override suspend fun softRebootSystemServer(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val res = rootProber.execRoot("killall system_server || setprop ctl.restart zygote")
            check(res.isSuccess) { bi("Soft reboot thất bại: ${res.stderrText}", "Soft reboot failed: ${res.stderrText}") }
        }
    }

    override suspend fun fullRebootDevice(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val res = rootProber.execRoot("reboot")
            check(res.isSuccess) { bi("Reboot thất bại: ${res.stderrText}", "Reboot failed: ${res.stderrText}") }
        }
    }

    @Suppress("DEPRECATION")
    suspend fun resolveSoulKnightPackages(profile: GameProfile): List<String> = withContext(Dispatchers.IO) {
        profile.packages.filter { name ->
            runCatching { context.packageManager.getApplicationInfo(name, 0) }.isSuccess
        }
    }

    suspend fun listFileNamesByMtimeFast(dirPath: String): List<String> {
        val cmd = rootProber.buildToolCommand("ls", "-1t -p ${ShellEscaper.quote(dirPath)}")
        val res = rootProber.execRoot(cmd)
        check(res.isSuccess) { bi("Không đọc được $dirPath: ${res.stderrText}", "Cannot read $dirPath: ${res.stderrText}") }
        return res.stdout.filter { it.isNotEmpty() && !it.endsWith("/") && '/' !in it }
    }

    /** Include inode, nanosecond modification and change times. Never trust stamps for writes. */
    internal suspend fun stamps(filesDir: String): List<FileStamp>? {
        val prefs = ShellEscaper.quote(filesDir.substringBeforeLast('/') + "/shared_prefs")
        val files = ShellEscaper.quote(filesDir)
        val stat = rootProber.buildToolCommand("stat", "-c '%s|%i|%y|%z|%n' \"\$@\"")
        val res = rootProber.execRoot(
            "(set --; for f in $files/* $prefs/*.xml; do [ -f \"\$f\" ] && set -- \"\$@\" \"\$f\"; done; " +
                "[ \"\$#\" = 0 ] || $stat)"
        )
        if (!res.isSuccess) return null
        return runCatching { res.stdout.map { row ->
            val fields = row.split('|', limit = 5)
            require(fields.size == 5 && fields[2].contains('.'))
            FileStamp(fields[4], fields[0].toLong(), fields[1], fields[2], fields[3])
        } }.getOrNull()
    }
}
