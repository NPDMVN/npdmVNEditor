package com.dmedit.core.shell

import android.content.Context

fun Context.editorVersion(): String = runCatching {
    packageManager.getPackageInfo(packageName, 0).versionName
}.getOrNull()?.takeIf { it.isNotBlank() } ?: "?"
