package com.watchnav.com.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = Navy,
    onPrimary = Color.White,
    background = Mist,
    onBackground = Navy,
    surface = Color(0xFFF9FBFD),
    onSurface = Navy,
    onSurfaceVariant = Slate,
    surfaceContainerHighest = Color(0xFFD3DCE6),
    outline = Color(0xFF6B7B8F),
    outlineVariant = Color(0xFFD0D9E3),
    error = Color(0xFF8F3F00)
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFD9E5F5),
    onPrimary = Navy,
    background = Navy,
    onBackground = Color(0xFFEAF0F7),
    surface = NightPanel,
    onSurface = Color(0xFFEAF0F7),
    onSurfaceVariant = Color(0xFFA9B8CB),
    surfaceContainerHighest = NightCase,
    outline = Color(0xFF7C8DA3),
    outlineVariant = Color(0xFF2B3D57),
    error = Color(0xFFFFB876)
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = Typography,
        content = content
    )
}
