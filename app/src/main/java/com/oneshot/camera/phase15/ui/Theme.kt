package com.oneshot.camera.phase15.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val AmoledBlack = Color(0xFF000000)
val CardDark = Color(0xFF111315)
val CardBorder = Color(0xFF23272D)
val AccentCyan = Color(0xFF00E5FF)
val GreenOk = Color(0xFF00E676)
val AmberWarn = Color(0xFFFFB300)
val RedFail = Color(0xFFFF5252)

private val DarkColors = darkColorScheme(
    primary = AccentCyan,
    background = AmoledBlack,
    surface = CardDark,
    onBackground = Color.White,
    onSurface = Color.White
)

@Composable
fun Phase15Theme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}
