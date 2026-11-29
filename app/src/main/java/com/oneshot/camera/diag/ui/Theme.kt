package com.oneshot.camera.diag.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AmoledBlack = Color(0xFF000000)
val SurfaceCard = Color(0xFF121212)
val AccentCyan = Color(0xFF00E5FF)
val StatusGreen = Color(0xFF00E676)
val StatusRed = Color(0xFFFF5252)
val StatusAmber = Color(0xFFFFB300)

private val OneShotDarkScheme = darkColorScheme(
    primary = AccentCyan,
    background = AmoledBlack,
    surface = SurfaceCard,
    onBackground = Color.White,
    onSurface = Color.White
)

@Composable
fun OneShotTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = OneShotDarkScheme, content = content)
}
