package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val GuardAmoledColorScheme = darkColorScheme(
    primary = EmeraldArmed,
    onPrimary = AmoledBlack,
    primaryContainer = EmeraldDim,
    onPrimaryContainer = EmeraldArmed,
    secondary = CyanInfo,
    onSecondary = AmoledBlack,
    secondaryContainer = CyanDim,
    onSecondaryContainer = CyanInfo,
    tertiary = AmberWarning,
    onTertiary = AmoledBlack,
    tertiaryContainer = AmberDim,
    onTertiaryContainer = AmberWarning,
    error = CrimsonAlert,
    onError = TextPrimary,
    errorContainer = CrimsonDim,
    onErrorContainer = CrimsonAlert,
    background = AmoledBlack,
    onBackground = TextPrimary,
    surface = SurfaceCard,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle,
    outlineVariant = BorderHighlight
)

private val GuardShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun GuardWTMPTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = GuardAmoledColorScheme,
        typography = GuardTypography,
        shapes = GuardShapes,
        content = content
    )
}
