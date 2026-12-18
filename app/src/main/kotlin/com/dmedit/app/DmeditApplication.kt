package com.dmedit.app

import android.app.Application
import com.dmedit.core.shell.SoulKnightQuickPatchEngine
import dagger.hilt.android.HiltAndroidApp
import dagger.Lazy
import com.dmedit.core.shell.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class DmeditApplication : Application() {
    @Inject lateinit var saves: Lazy<SoulKnightQuickPatchEngine>
    @Inject lateinit var settings: Lazy<SettingsRepository>

    override fun onCreate() {
        super.onCreate()
        Thread.setDefaultUncaughtExceptionHandler(GlobalCrashHandler(this))
        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch { settings.get().warmAppearance() }
        scope.launch { saves.get().recoverPending() }
    }
}
