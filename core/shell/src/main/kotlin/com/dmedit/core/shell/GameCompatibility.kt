package com.dmedit.core.shell

import android.content.Context
import android.os.Build
import com.dmedit.core.model.GameProfile

enum class GameVersionCompatibility {
    VERIFIED,
    OLDER,
    NEWER_UNVERIFIED,
    UNKNOWN
}

data class InstalledGameVersion(
    val versionName: String,
    val versionCode: Long,
    val compatibility: GameVersionCompatibility,
    val supportedVersion: String
) {
    val canWrite: Boolean get() = compatibility == GameVersionCompatibility.VERIFIED && versionCode > 0L
    val isUnsupportedOlder: Boolean get() = compatibility == GameVersionCompatibility.OLDER

    fun summaryLabel(lang: AppLanguage): String = when (compatibility) {
        GameVersionCompatibility.VERIFIED -> bi(
            "$versionName ($versionCode) · Khớp chuẩn",
            "$versionName ($versionCode) · Verified",
            lang
        )
        GameVersionCompatibility.OLDER -> bi(
            "$versionName ($versionCode) · Không hỗ trợ (chỉ hỗ trợ $supportedVersion)",
            "$versionName ($versionCode) · Unsupported ($supportedVersion only)",
            lang
        )
        GameVersionCompatibility.NEWER_UNVERIFIED -> bi(
            "$versionName ($versionCode) · Mới hơn $supportedVersion (chưa kiểm chứng)",
            "$versionName ($versionCode) · Newer than $supportedVersion (unverified)",
            lang
        )
        GameVersionCompatibility.UNKNOWN -> "$versionName ($versionCode)"
    }
}

fun readOnlyReason(lang: AppLanguage = AppLocaleHolder.current) = bi(
    "Chỉ đọc và sao lưu. Chỉ có thể ghi vào Soul Knight 8.9.0 (80900). Hãy kiểm tra phiên bản và quét lại.",
    "Read and back up only. Writing requires Soul Knight 8.9.0 (80900). Check the version and rescan.",
    lang
)

fun InstalledGameVersion?.requireWritable() {
    check(this?.canWrite == true) { readOnlyReason() }
}

internal fun compareSemver(a: String, b: String): Int? {
    val pa = Regex("\\d+").findAll(a).mapNotNull { it.value.toIntOrNull() }.toList()
    val pb = Regex("\\d+").findAll(b).mapNotNull { it.value.toIntOrNull() }.toList()
    if (pa.isEmpty() || pb.isEmpty()) return null
    val len = maxOf(pa.size, pb.size)
    for (i in 0 until len) {
        val va = pa.getOrElse(i) { 0 }
        val vb = pb.getOrElse(i) { 0 }
        if (va != vb) return va.compareTo(vb)
    }
    return 0
}

fun evaluateGameCompatibility(
    installedVersionName: String?,
    installedVersionCode: Long?,
    supportedVersion: String,
    supportedVersionCodes: List<Long>
): InstalledGameVersion? {
    val name = installedVersionName?.trim().orEmpty()
    val code = installedVersionCode ?: 0L
    if (name.isEmpty() && code <= 0L) return null

    val compat = when {
        supportedVersionCodes.isNotEmpty() && code > 0L -> when {
            code in supportedVersionCodes -> if (supportedVersion.isBlank() || name == supportedVersion)
                GameVersionCompatibility.VERIFIED else GameVersionCompatibility.UNKNOWN
            code < supportedVersionCodes.min() -> GameVersionCompatibility.OLDER
            code > supportedVersionCodes.max() -> GameVersionCompatibility.NEWER_UNVERIFIED
            else -> GameVersionCompatibility.UNKNOWN
        }
        supportedVersion.isNotBlank() && name.isNotBlank() -> when (val cmp = compareSemver(name, supportedVersion)) {
            0 -> GameVersionCompatibility.UNKNOWN
            null -> GameVersionCompatibility.UNKNOWN
            else -> if (cmp < 0) GameVersionCompatibility.OLDER else GameVersionCompatibility.NEWER_UNVERIFIED
        }
        else -> GameVersionCompatibility.UNKNOWN
    }

    return InstalledGameVersion(
        versionName = name.ifBlank { "?" },
        versionCode = code,
        compatibility = compat,
        supportedVersion = supportedVersion.ifBlank { "8.9.0" }
    )
}

@Suppress("DEPRECATION")
fun Context.installedGameVersion(packageName: String, profile: GameProfile): InstalledGameVersion? {
    if (packageName.isBlank()) return null
    return runCatching {
        val info = packageManager.getPackageInfo(packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
        evaluateGameCompatibility(
            installedVersionName = info.versionName,
            installedVersionCode = code,
            supportedVersion = profile.supportedGameVersion,
            supportedVersionCodes = profile.supportedVersionCodes
        )
    }.getOrNull()
}
