package com.dmedit.core.shell

import com.dmedit.core.model.SaveFileEntry

internal fun selectGamePackage(installed: List<String>, preferred: String?): String? =
    preferred?.takeIf { it in installed } ?: installed.firstOrNull()

fun gameEditionLabel(pkg: String, lang: AppLanguage): String = when (pkg) {
    "com.ChillyRoom.DungeonShooter" -> bi("Quốc tế", "Global", lang)
    "com.ChillyRoom.DungeonShooter.vn" -> "CH Play VN"
    "com.chillyroom.dungeonshooter.kt" -> "KT"
    else -> pkg
}

// A first launch may create SDK preferences before Unity has written any player data.
internal fun playerPrefsPath(primary: String, entries: List<SaveFileEntry>): String? {
    val files = entries.filterNot { it.stat.isDirectory || it.stat.isSymlink }
    return files.firstOrNull { it.fullPath == primary }?.fullPath
        ?: files.singleOrNull { it.name.equals("playerprefs.xml", true) ||
            it.name.endsWith(".playerprefs.xml", true) }?.fullPath
}
