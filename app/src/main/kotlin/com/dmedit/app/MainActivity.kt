package com.dmedit.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dmedit.app.ui.theme.DmeditTheme
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.SaveableStateHolder
import com.dmedit.feature.editor.QuickModViewModel
import com.dmedit.core.shell.AppLanguage
import com.dmedit.core.shell.AppLocaleHolder
import com.dmedit.core.shell.SettingsRepository
import com.dmedit.core.shell.bi
import com.dmedit.feature.backups.BackupsScreen
import com.dmedit.feature.editor.DualEditorScreen
import com.dmedit.feature.editor.QuickModScreen
import com.dmedit.feature.explorer.ExplorerScreen
import com.dmedit.feature.settings.SettingsScreen
import com.dmedit.feature.spoofer.SpooferScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

private enum class MainTab(
    val labelVi: String,
    val labelEn: String,
    val icon: ImageVector
) {
    QUICK_MOD("Sửa nhanh", "Quick edit", Icons.Rounded.Bolt),
    FILES("Tệp", "Files", Icons.Rounded.Folder),
    BACKUPS("Sao lưu", "Backups", Icons.Rounded.Archive),
    SPOOFER("Spoofer", "Spoofer", Icons.Rounded.Security),
    SETTINGS("Cài đặt", "Settings", Icons.Rounded.Settings);

    fun label(lang: AppLanguage, short: Boolean = false): String = when {
        !short -> bi(labelVi, labelEn, lang)
        this == QUICK_MOD -> bi("Sửa", "Edit", lang)
        this == SPOOFER -> "ID"
        this == BACKUPS -> bi("Sao lưu", "Backups", lang)
        else -> bi(labelVi, labelEn, lang)
    }
}

private data class EditorTarget(
    val filePath: String,
    val profileId: String,
    val packageName: String,
    val archivePath: String? = null,
    val archiveEntryPath: String? = null
)

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settingsRepository: SettingsRepository

    private val quickMod by viewModels<QuickModViewModel>()
    private var wasBackgrounded = false

    override fun onStop() {
        wasBackgrounded = true
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (wasBackgrounded) {
            wasBackgrounded = false
            quickMod.onAppResumed()
        }
    }

    private val incomingBackupUriFlow = MutableStateFlow<Uri?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) requestAllFilesAccessIfNeeded()

        val incomingUri = if (intent?.action == Intent.ACTION_VIEW) intent.data else null
        if (incomingUri != null) {
            incomingBackupUriFlow.value = incomingUri
        }
        val initialTab = if (incomingUri != null) MainTab.BACKUPS else MainTab.QUICK_MOD

        setContent {
            val theme by settingsRepository.darkThemeModeFlow.collectAsStateWithLifecycle(initialValue = settingsRepository.initialTheme)
            if (theme == null) return@setContent
            val systemDark = isSystemInDarkTheme()
            val useDarkTheme = when (theme) {
                "dark" -> true
                "light" -> false
                else -> systemDark
            }
            DmeditTheme(darkTheme = useDarkTheme) {
                val lang by AppLocaleHolder.language.collectAsStateWithLifecycle()
                val liveIncomingUri by incomingBackupUriFlow.collectAsStateWithLifecycle()
                val windowSizeClass = calculateWindowSizeClass(this)
                val isWideScreen = windowSizeClass.widthSizeClass == WindowWidthSizeClass.Expanded ||
                    windowSizeClass.widthSizeClass == WindowWidthSizeClass.Medium

                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    DmeditRootApp(
                        initialTab = initialTab,
                        incomingBackupUri = liveIncomingUri,
                        onIncomingBackupUriConsumed = { incomingBackupUriFlow.value = null },
                        isWideScreen = isWideScreen,
                        lang = lang
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                incomingBackupUriFlow.value = uri
            }
        }
    }

    private fun requestAllFilesAccessIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        }
    }
}

@Composable
private fun DmeditRootApp(
    initialTab: MainTab,
    incomingBackupUri: Uri?,
    onIncomingBackupUriConsumed: () -> Unit,
    isWideScreen: Boolean,
    lang: AppLanguage
) {
    val stateHolder = rememberSaveableStateHolder()
    var activeTab by rememberSaveable { mutableStateOf(initialTab) }
    var editorTarget by remember { mutableStateOf<EditorTarget?>(null) }

    LaunchedEffect(incomingBackupUri) {
        if (incomingBackupUri != null) {
            editorTarget = null
            activeTab = MainTab.BACKUPS
        }
    }

    BackHandler(enabled = editorTarget != null || activeTab != MainTab.QUICK_MOD) {
        if (editorTarget != null) {
            editorTarget = null
        } else {
            activeTab = MainTab.QUICK_MOD
        }
    }

    val config = LocalConfiguration.current
    val narrowLabels = config.screenWidthDp / config.fontScale < 360
    val useNavigationRail = isWideScreen || config.screenWidthDp >= 600
    val useTwoColumns = config.screenWidthDp >= 680

    val openTarget = editorTarget
    if (openTarget != null) {
        DualEditorScreen(
            filePath = openTarget.filePath,
            profileId = openTarget.profileId,
            packageName = openTarget.packageName,
            isWideScreen = useTwoColumns,
            archivePath = openTarget.archivePath,
            archiveEntryPath = openTarget.archiveEntryPath,
            onNavigateBack = { editorTarget = null }
        )
        return
    }

    if (useNavigationRail) {
        // Landscape / Tablet / LDPlayer wide layout with scrollable NavigationRail (safe on short phone landscape!)
        Row(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .displayCutoutPadding()
                .imePadding()
        ) {
            NavigationRail(
                modifier = Modifier.fillMaxHeight(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                windowInsets = WindowInsets(0, 0, 0, 0)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                ) {
                    MainTab.entries.forEach { tab ->
                        val accent = MaterialTheme.colorScheme.primary
                        NavigationRailItem(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = accent,
                                selectedTextColor = accent,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = {
                                Text(
                                    text = tab.label(lang, config.fontScale > 1.15f),
                                    style = MaterialTheme.typography.labelMedium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                TabContent(
                    stateHolder = stateHolder,
                    activeTab = activeTab,
                    isWideScreen = useTwoColumns,
                    incomingBackupUri = incomingBackupUri,
                    onIncomingUriConsumed = onIncomingBackupUriConsumed,
                    onOpenEditor = { editorTarget = it }
                )
            }
        }
    } else {
        // Portrait / Mobile compact layout using bottom NavigationBar with full safe-drawing & IME insets
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant)
                    )
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        MainTab.entries.forEach { tab ->
                            val accent = MaterialTheme.colorScheme.primary
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = accent,
                                    selectedTextColor = accent,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                icon = { Icon(tab.icon, contentDescription = null) },
                                label = {
                                    Text(
                                        text = tab.label(lang, narrowLabels),
                                        style = MaterialTheme.typography.labelMedium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .imePadding()
            ) {
                TabContent(
                    stateHolder = stateHolder,
                    activeTab = activeTab,
                    isWideScreen = false,
                    incomingBackupUri = incomingBackupUri,
                    onIncomingUriConsumed = onIncomingBackupUriConsumed,
                    onOpenEditor = { editorTarget = it }
                )
            }
        }
    }
}

@Composable
private fun TabContent(
    stateHolder: SaveableStateHolder,
    activeTab: MainTab,
    isWideScreen: Boolean,
    incomingBackupUri: Uri?,
    onIncomingUriConsumed: () -> Unit,
    onOpenEditor: (EditorTarget) -> Unit
) {
    Crossfade(targetState = activeTab, animationSpec = tween(160), label = "tabs") { tab ->
        stateHolder.SaveableStateProvider(tab.name) {
            when (tab) {
                MainTab.QUICK_MOD -> QuickModScreen(isWideScreen = isWideScreen)
                MainTab.FILES -> ExplorerScreen(
                    onOpenFileForEdit = { filePath, profileId, packageName ->
                        onOpenEditor(EditorTarget(filePath, profileId, packageName))
                    }
                )
                MainTab.BACKUPS -> BackupsScreen(
                    incomingBackupUri = incomingBackupUri,
                    onIncomingUriConsumed = onIncomingUriConsumed,
                    onEditInsideArchive = { archivePath, entryPath, profileId, packageName ->
                        onOpenEditor(
                            EditorTarget(
                                filePath = entryPath,
                                profileId = profileId,
                                packageName = packageName,
                                archivePath = archivePath,
                                archiveEntryPath = entryPath
                            )
                        )
                    }
                )
                MainTab.SPOOFER -> SpooferScreen()
                MainTab.SETTINGS -> SettingsScreen()
            }
        }
    }
}
