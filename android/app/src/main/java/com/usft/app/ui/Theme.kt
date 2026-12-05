package com.usft.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Accent = Color(0xFF5146FF)
val Accent2 = Color(0xFF8B5CF6)
val Hot = Color(0xFFFF6B57)
val Hit = Color(0xFFFFE27A)

val LightBg = Color(0xFFF5F5FB)
val LightCard = Color(0xFFFFFFFF)
val DarkBg = Color(0xFF0C0D1C)
val DarkCard = Color(0xFF171932)

private val LightColors = lightColorScheme(
    primary = Accent,
    onPrimary = Color.White,
    secondary = Accent2,
    tertiary = Hot,
    background = LightBg,
    onBackground = Color(0xFF12132A),
    surface = LightBg,
    onSurface = Color(0xFF12132A),
    surfaceVariant = LightCard,
    onSurfaceVariant = Color(0xFF6B6D8A),
    outlineVariant = Color(0xFFE4E4F0)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7B72FF),
    onPrimary = Color.White,
    secondary = Color(0xFFA78BFA),
    tertiary = Hot,
    background = DarkBg,
    onBackground = Color(0xFFECEDFF),
    surface = DarkBg,
    onSurface = Color(0xFFECEDFF),
    surfaceVariant = DarkCard,
    onSurfaceVariant = Color(0xFF9A9CC0),
    outlineVariant = Color(0xFF26294A)
)

@Composable
fun UsftTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content
    )
}
