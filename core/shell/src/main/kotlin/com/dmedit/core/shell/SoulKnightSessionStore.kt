package com.dmedit.core.shell

import com.dmedit.core.model.GameProfile
import com.dmedit.core.model.RootEnvironmentInfo
import com.dmedit.core.model.SaveFileEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class SoulKnightEnvironment(
    val root: RootEnvironmentInfo,
    val bundle: LoadedProfileBundle,
    val installed: List<String>,
    val pkg: String,
    val filesDir: String
)

internal data class FileStamp(val path: String, val size: Long, val inode: String, val modified: String, val changed: String)
internal data class AccountSnapshot(val summary: PrefsAccountSummary, val xml: String?)
internal data class TargetSnapshot(
    val dir: String, val names: List<String>, val stamps: List<FileStamp>?, val accounts: AccountSnapshot
) {
    fun unchanged(path: String, names: List<String>, stamps: List<FileStamp>?) =
        dir == path && stamps != null && stamps.isNotEmpty() && this.stamps == stamps && this.names == names
}

@Singleton
class SoulKnightSessionStore @Inject constructor(
    private val prober: AdaptiveRootProber,
    private val backend: AndroidRootBackend,
    private val profiles: ProfileRepository,
    private val settings: SettingsRepository,
    private val syncer: SoulKnightFormatSyncer
) {
    private val envLock = Mutex()
    private val filesLock = Mutex()
    internal val scanLock = Mutex()
    private val _environment = MutableStateFlow<SoulKnightEnvironment?>(null)
    val environment = _environment.asStateFlow()
    private val _active = MutableStateFlow(QuickModScanResult())
    val active = _active.asStateFlow()
    @Volatile internal var snapshot: TargetSnapshot? = null
        private set
    private val _filesRevision = MutableStateFlow(0L)
    val filesRevision = _filesRevision.asStateFlow()
    private var listing: Pair<String, List<SaveFileEntry>>? = null
    internal var manualUid: String? = null
        private set
    internal val counts = RevisionCache<PresetCounts>()

    suspend fun environment(refresh: Boolean = false, forceReprobe: Boolean = false) = withContext(Dispatchers.IO) {
        envLock.withLock {
            val config = settings.settings.first()
            val old = _environment.value
            val bundle = profiles.getSoulKnightBundle()
            val installed = if (old == null || refresh || forceReprobe) backend.resolveSoulKnightPackages(bundle.profile)
                else old.installed
            val pkg = selectGamePackage(installed, config.activePackageOverride) ?: bundle.profile.packages.first()
            if (old != null && !refresh && !forceReprobe && old.pkg == pkg) return@withLock old
            val root = prober.probe(config.useCustomToybox, config.customToyboxCommand, forceReprobe)
            val dir = backend.resolveGameFilesDir(root.activeUserId, pkg, bundle.profile)
            SoulKnightEnvironment(root, bundle, installed, pkg, dir).also {
                if (old != it || forceReprobe) invalidateFiles()
                _environment.value = it
            }
        }
    }

    suspend fun files(dir: String, profile: GameProfile, refresh: Boolean = false): Result<List<SaveFileEntry>> =
        filesLock.withLock {
            val cached = listing
            if (!refresh && cached?.first == dir) return@withLock Result.success(cached.second)
            backend.listDirectory(dir, profile).onSuccess {
                if (dir == environment.value?.filesDir) listing = dir to it
            }
        }

    private suspend fun invalidateFiles() = filesLock.withLock {
        if (listing != null) {
            listing = null
            _filesRevision.update { it + 1 }
        }
    }

    internal fun publish(result: QuickModScanResult, pinned: String?) {
        manualUid = pinned?.takeIf { it.equals(result.selectedUid, true) }
        _active.value = result
    }

    internal suspend fun targets(env: SoulKnightEnvironment, resume: Boolean): TargetSnapshot {
        val names = backend.listFileNamesByMtimeFast(env.filesDir)
        val stamps = backend.stamps(env.filesDir)
        val cached = snapshot
        val unchanged = cached?.unchanged(env.filesDir, names, stamps) == true
        if (resume && unchanged) return checkNotNull(cached)
        if (!unchanged) invalidateFiles()
        val prefs = syncer.accountSnapshot(env.bundle.profile, env.pkg)
        return TargetSnapshot(env.filesDir, names, stamps, prefs).also { snapshot = it }
    }

    suspend fun invalidateSnapshot() = scanLock.withLock {
        snapshot = null
        invalidateFiles()
    }

    suspend fun prefsXml(env: SoulKnightEnvironment, refresh: Boolean = false): String? = scanLock.withLock {
        val cached = snapshot
        if (!refresh && cached?.dir == env.filesDir) cached.accounts.xml
        else syncer.accountSnapshot(env.bundle.profile, env.pkg).xml
    }
}
