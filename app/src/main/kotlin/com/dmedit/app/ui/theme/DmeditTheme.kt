package com.dmedit.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkPalette = darkColorScheme(
    primary = Color(0xFFADAFFF),
    onPrimary = Color(0xFF202357),
    primaryContainer = Color(0xFF33386C),
    onPrimaryContainer = Color(0xFFE2E2FF),
    secondary = Color(0xFF60D9BD),
    onSecondary = Color(0xFF00382F),
    secondaryContainer = Color(0xFF163D3B),
    onSecondaryContainer = Color(0xFFB7F6E8),
    tertiary = Color(0xFFFFC975),
    onTertiary = Color(0xFF452B00),
    tertiaryContainer = Color(0xFF49351F),
    onTertiaryContainer = Color(0xFFFFE3B7),
    background = Color(0xFF10131E),
    onBackground = Color(0xFFF3F4FC),
    surface = Color(0xFF1B1F2F),
    onSurface = Color(0xFFF3F4FC),
    surfaceVariant = Color(0xFF292F43),
    onSurfaceVariant = Color(0xFFB7BFD6),
    surfaceContainerLowest = Color(0xFF121521),
    surfaceContainerLow = Color(0xFF1B1F2F),
    surfaceContainer = Color(0xFF212637),
    surfaceContainerHigh = Color(0xFF292F43),
    surfaceContainerHighest = Color(0xFF333B51),
    outline = Color(0xFF8790AB),
    outlineVariant = Color(0xFF33394F),
    error = Color(0xFFFFADB3),
    onError = Color(0xFF56081B),
    errorContainer = Color(0xFF4B2330),
    onErrorContainer = Color(0xFFFFDFE2)
)

private val LightPalette = lightColorScheme(
    primary = Color(0xFF5149D9),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEAE9FF),
    onPrimaryContainer = Color(0xFF3732A7),
    secondary = Color(0xFF00735D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6F6ED),
    onSecondaryContainer = Color(0xFF005642),
    tertiary = Color(0xFF945100),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFF0DB),
    onTertiaryContainer = Color(0xFF6B3700),
    background = Color(0xFFF5F6FB),
    onBackground = Color(0xFF191D34),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF191D34),
    surfaceVariant = Color(0xFFECEFF7),
    onSurfaceVariant = Color(0xFF555F78),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF1F3FA),
    surfaceContainerHigh = Color(0xFFEBEFF7),
    surfaceContainerHighest = Color(0xFFE2E6F2),
    outline = Color(0xFF788099),
    outlineVariant = Color(0xFFE1E5F0),
    error = Color(0xFFBB2845),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFE9EB),
    onErrorContainer = Color(0xFF86162B)
)

private val type = Typography().run {
    copy(
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        titleSmall = titleSmall.copy(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold),
        bodyMedium = bodyMedium.copy(fontSize = 15.sp, lineHeight = 22.sp, letterSpacing = 0.sp),
        bodySmall = bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp, letterSpacing = 0.sp),
        labelSmall = labelSmall.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp),
        labelMedium = labelMedium.copy(letterSpacing = 0.sp)
    )
}
private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(20.dp)
)

@Composable
fun DmeditTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkPalette else LightPalette

    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(darkTheme, view) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
            @Suppress("DEPRECATION")
            run {
                window.statusBarColor = colors.background.toArgb()
                window.navigationBarColor = colors.surface.toArgb()
            }
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colors,
        typography = type,
        shapes = shapes,
        content = content
    )
}
