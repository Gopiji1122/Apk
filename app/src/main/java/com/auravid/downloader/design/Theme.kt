package com.auravid.downloader.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AuraAccent = Color(0xFF38BDF8)
val AuraAccentDark = Color(0xFF0284C7)
val AuraSlate950 = Color(0xFF090D16)
val AuraSlate900 = Color(0xFF111827)
val AuraSlate800 = Color(0xFF1E293B)

private val DarkPalette = darkColorScheme(
    primary = AuraAccent,
    onPrimary = Color(0xFF042F4B),
    secondary = Color(0xFF94A3B8),
    background = AuraSlate950,
    surface = AuraSlate900,
    surfaceVariant = AuraSlate800,
    onBackground = Color(0xFFF8FAFC),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFFCBD5E1)
)

private val LightPalette = lightColorScheme(
    primary = AuraAccentDark,
    onPrimary = Color.White,
    secondary = Color(0xFF475569),
    background = Color(0xFFF8FAFC),
    surface = Color.White,
    surfaceVariant = Color(0xFFE2E8F0),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569)
)

@Composable
fun AuraVidTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkPalette else LightPalette,
        content = content
    )
}
