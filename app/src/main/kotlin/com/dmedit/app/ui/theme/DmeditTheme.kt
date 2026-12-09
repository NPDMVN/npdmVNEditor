package com.dmedit.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// Vibrant Arcade Prism — Dark (Deep Midnight Indigo + Electric Cyan, Neon Magenta, Solar Gold)
private val DarkPalette = darkColorScheme(
    primary = Color(0xFF22D3EE),
    onPrimary = Color(0xFF042F3B),
    primaryContainer = Color(0xFF0E3A5D),
    onPrimaryContainer = Color(0xFFCFFAFE),
    secondary = Color(0xFFE879F9),
    onSecondary = Color(0xFF3B0764),
    secondaryContainer = Color(0xFF2E164E),
    onSecondaryContainer = Color(0xFFF5D0FE),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF451A03),
    tertiaryContainer = Color(0xFF4D2B08),
    onTertiaryContainer = Color(0xFFFEF3C7),
    background = Color(0xFF090817),
    onBackground = Color(0xFFF3F4FF),
    surface = Color(0xFF121028),
    onSurface = Color(0xFFF3F4FF),
    surfaceVariant = Color(0xFF1F1B3D),
    onSurfaceVariant = Color(0xFFB4B0D6),
    surfaceContainerLowest = Color(0xFF060510),
    surfaceContainerLow = Color(0xFF121028),
    surfaceContainer = Color(0xFF181533),
    surfaceContainerHigh = Color(0xFF211D42),
    surfaceContainerHighest = Color(0xFF2B2654),
    outline = Color(0xFF635B96),
    outlineVariant = Color(0xFF363062),
    error = Color(0xFFFB7185),
    onError = Color(0xFF4C0519),
    errorContainer = Color(0xFF5B1028),
    onErrorContainer = Color(0xFFFFE4E6)
)

// Vibrant Arcade Prism — Light (Crisp Prism White + Vivid Cyan, Royal Violet, Sunset Amber)
private val LightPalette = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF082F49),
    secondary = Color(0xFF9333EA),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF3E8FF),
    onSecondaryContainer = Color(0xFF3B0764),
    tertiary = Color(0xFFEA580C),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFEDD5),
    onTertiaryContainer = Color(0xFF431407),
    background = Color(0xFFF6F7FF),
    onBackground = Color(0xFF13112B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF13112B),
    surfaceVariant = Color(0xFFECE9FE),
    onSurfaceVariant = Color(0xFF4C4670),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF8F7FF),
    surfaceContainer = Color(0xFFF2F0FF),
    surfaceContainerHigh = Color(0xFFEBE7FE),
    surfaceContainerHighest = Color(0xFFE2DCFD),
    outline = Color(0xFF8B83B8),
    outlineVariant = Color(0xFFD5CEF5),
    error = Color(0xFFE11D48),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFE4E6),
    onErrorContainer = Color(0xFF4C0519)
)

@Composable
fun DmeditTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkPalette else LightPalette

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val barColor = if (darkTheme) Color(0xFF0E0C22) else Color(0xFF0284C7)
            @Suppress("DEPRECATION")
            run {
                window.statusBarColor = barColor.toArgb()
                window.navigationBarColor = colors.surface.toArgb()
            }
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colors,
        content = content
    )
}
