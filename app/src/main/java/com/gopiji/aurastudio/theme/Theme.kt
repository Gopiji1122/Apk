package com.gopiji.aurastudio.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

enum class StudioThemeMode(val id: String, val label: String) {
    AMOLED("amoled", "AMOLED Black"),
    DARK("dark", "Studio Dark"),
    LIGHT("light", "Clean Light");

    companion object {
        fun fromId(id: String?): StudioThemeMode = entries.find { it.id == id } ?: AMOLED
    }
}

private val AmoledScheme = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    secondary = Color(0xFFBDBDBD),
    onSecondary = Color.Black,
    background = Color.Black,
    onBackground = Color(0xFFF5F5F5),
    surface = Color(0xFF0C0C0E),
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = Color(0xFF17171B),
    onSurfaceVariant = Color(0xFF9EA2AC),
    outline = Color(0xFF28282E)
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFF2F2F2),
    onPrimary = Color(0xFF121212),
    secondary = Color(0xFFB0B0B0),
    onSecondary = Color(0xFF121212),
    background = Color(0xFF121317),
    onBackground = Color(0xFFECECEC),
    surface = Color(0xFF1B1D24),
    onSurface = Color(0xFFECECEC),
    surfaceVariant = Color(0xFF262933),
    onSurfaceVariant = Color(0xFFA2A6B0),
    outline = Color(0xFF343844)
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF111111),
    onPrimary = Color.White,
    secondary = Color(0xFF555555),
    onSecondary = Color.White,
    background = Color(0xFFF6F7FA),
    onBackground = Color(0xFF111111),
    surface = Color.White,
    onSurface = Color(0xFF111111),
    surfaceVariant = Color(0xFFEBEEF2),
    onSurfaceVariant = Color(0xFF5F6368),
    outline = Color(0xFFDADDE3)
)

fun schemeFor(mode: StudioThemeMode): ColorScheme = when (mode) {
    StudioThemeMode.AMOLED -> AmoledScheme
    StudioThemeMode.DARK -> DarkScheme
    StudioThemeMode.LIGHT -> LightScheme
}

@Composable
fun AuraStudioTheme(mode: StudioThemeMode, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = schemeFor(mode), content = content)
}
