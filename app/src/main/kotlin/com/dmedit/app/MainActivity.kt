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
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dmedit.app.ui.theme.DmeditTheme
import com.dmedit.core.model.AppSettings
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
    val icon: ImageVector,
    val accentLight: Color,
    val accentDark: Color
) {
    QUICK_MOD("Sửa Nhanh", "Quick Mod", Icons.Default.Bolt, Color(0xFF0284C7), Color(0xFF22D3EE)),
    FILES("Tệp Save", "Save Files", Icons.Default.Folder, Color(0xFF9333EA), Color(0xFFC084FC)),
    BACKUPS("Backup", "Backups", Icons.Default.Archive, Color(0xFF059669), Color(0xFF34D399)),
    SPOOFER("Spoofer", "Spoofer", Icons.Default.Security, Color(0xFFEA580C), Color(0xFFFBBF24)),
    SETTINGS("Cài đặt", "Settings", Icons.Default.Settings, Color(0xFFDB2777), Color(0xFFF472B6));

    fun label(lang: AppLanguage): String = bi(labelVi, labelEn, lang)
    fun accent(darkTheme: Boolean): Color = if (darkTheme) accentDark else accentLight
}

private val PrismRainbowColors = listOf(
    Color(0xFF06B6D4),
    Color(0xFF6366F1),
    Color(0xFFD946EF),
    Color(0xFFF43F5E),
    Color(0xFFF59E0B),
    Color(0xFF10B981)
)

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

    private val incomingBackupUriFlow = MutableStateFlow<Uri?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestAllFilesAccessIfNeeded()

        val incomingUri = if (intent?.action == Intent.ACTION_VIEW) intent.data else null
        if (incomingUri != null) {
            incomingBackupUriFlow.value = incomingUri
        }
        val initialTab = if (incomingUri != null) MainTab.BACKUPS else MainTab.QUICK_MOD

        setContent {
            val settings by settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val systemDark = isSystemInDarkTheme()
            val useDarkTheme = when (settings.darkThemeMode) {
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

                Surface(modifier = Modifier.fillMaxSize()) {
                    DmeditRootApp(
                        initialTab = initialTab,
                        incomingBackupUri = liveIncomingUri,
                        onIncomingBackupUriConsumed = { incomingBackupUriFlow.value = null },
                        isWideScreen = isWideScreen,
                        darkTheme = useDarkTheme,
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
    darkTheme: Boolean,
    lang: AppLanguage
) {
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
                        val accent = tab.accent(darkTheme)
                        NavigationRailItem(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = accent,
                                selectedTextColor = accent,
                                indicatorColor = accent.copy(alpha = if (darkTheme) 0.22f else 0.16f),
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            icon = { Icon(tab.icon, contentDescription = tab.label(lang)) },
                            label = {
                                Text(
                                    text = tab.label(lang),
                                    maxLines = 1,
                                    softWrap = false,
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
                    .width(2.dp)
                    .background(Brush.verticalGradient(PrismRainbowColors))
            )
            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                TabContent(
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
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(Brush.horizontalGradient(PrismRainbowColors))
                    )
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        MainTab.entries.forEach { tab ->
                            val accent = tab.accent(darkTheme)
                            NavigationBarItem(
                                selected = activeTab == tab,
                                onClick = { activeTab = tab },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = accent,
                                    selectedTextColor = accent,
                                    indicatorColor = accent.copy(alpha = if (darkTheme) 0.22f else 0.16f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                icon = { Icon(tab.icon, contentDescription = tab.label(lang)) },
                                label = {
                                    Text(
                                        text = tab.label(lang),
                                        maxLines = 1,
                                        softWrap = false,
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
    activeTab: MainTab,
    isWideScreen: Boolean,
    incomingBackupUri: Uri?,
    onIncomingUriConsumed: () -> Unit,
    onOpenEditor: (EditorTarget) -> Unit
) {
    when (activeTab) {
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
