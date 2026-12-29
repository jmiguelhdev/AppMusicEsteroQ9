package com.jmhsg.appmusicestero.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val StereoDarkColorScheme = darkColorScheme(
    primary = StereoAccentCyan,
    onPrimary = StereoBgDeep,
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = StereoAccentIndigo,
    onSecondary = StereoBgDeep,
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = StereoTextPrimary,
    tertiary = StereoAccentEmerald,
    onTertiary = StereoBgDeep,
    background = StereoBgDeep,
    onBackground = StereoTextPrimary,
    surface = StereoBgSurface,
    onSurface = StereoTextPrimary,
    surfaceVariant = StereoBgCard,
    onSurfaceVariant = StereoTextSecondary,
    outline = StereoOutline,
    error = StereoAccentRose,
    onError = StereoBgDeep
)

@Composable
fun AppMusicEsteroTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = StereoDarkColorScheme,
        typography = Typography,
        content = content
    )
}
