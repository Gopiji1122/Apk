package com.oneshot.camera.phase2.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AmoledBlack = Color(0xFF000000)
val SurfaceDark = Color(0xFF101215)
val BorderDark = Color(0xFF22262C)
val CyanAccent = Color(0xFF00E5FF)
val GreenGood = Color(0xFF00E676)
val AmberWarn = Color(0xFFFFB300)
val RedBad = Color(0xFFFF5252)

private val DarkPalette = darkColorScheme(
    primary = CyanAccent,
    background = AmoledBlack,
    surface = SurfaceDark,
    onBackground = Color.White,
    onSurface = Color.White
)

@Composable
fun Phase2Theme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkPalette, content = content)
}
