package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.security.ModulePhase
import com.example.ui.theme.AmberDim
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonDim
import com.example.ui.theme.EmeraldArmed
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun ModuleToggleCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    enabled: Boolean,
    phase: ModulePhase,
    countdownSeconds: Int = 0,
    testTagPrefix: String,
    onToggle: (Boolean) -> Unit,
    inlinePillsContent: @Composable () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val accentColor by animateColorAsState(
        targetValue = when {
            !enabled -> TextSecondary
            phase == ModulePhase.TRIGGERED -> CrimsonAlert
            phase == ModulePhase.COUNTDOWN || phase == ModulePhase.CALIBRATING || phase == ModulePhase.WAITING_FOR_POCKET -> AmberWarning
            else -> EmeraldArmed
        },
        animationSpec = tween(250),
        label = "moduleAccent"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> BorderSubtle
            phase == ModulePhase.TRIGGERED -> CrimsonAlert.copy(alpha = 0.7f)
            phase == ModulePhase.COUNTDOWN || phase == ModulePhase.CALIBRATING || phase == ModulePhase.WAITING_FOR_POCKET -> AmberWarning.copy(alpha = 0.5f)
            else -> EmeraldArmed.copy(alpha = 0.45f)
        },
        animationSpec = tween(250),
        label = "moduleBorder"
    )

    val pillBg by animateColorAsState(
        targetValue = when {
            !enabled -> SurfaceElevated
            phase == ModulePhase.TRIGGERED -> CrimsonDim
            phase == ModulePhase.COUNTDOWN || phase == ModulePhase.CALIBRATING || phase == ModulePhase.WAITING_FOR_POCKET -> AmberDim
            else -> EmeraldDim
        },
        animationSpec = tween(250),
        label = "phasePillBg"
    )

    val phaseLabel = when {
        !enabled -> ModulePhase.OFF.label
        phase == ModulePhase.COUNTDOWN && countdownSeconds > 0 -> "ARMING ${countdownSeconds}s"
        else -> phase.label
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            .testTag("${testTagPrefix}_card"),
        color = SurfaceCard,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(
                            color = if (enabled) accentColor.copy(alpha = 0.14f) else SurfaceElevated,
                            shape = RoundedCornerShape(13.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        color = pillBg,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = phaseLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (enabled) accentColor else TextMuted,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("${testTagPrefix}_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AmoledBlack,
                        checkedTrackColor = accentColor,
                        uncheckedThumbColor = TextSecondary,
                        uncheckedTrackColor = SurfaceElevated,
                        uncheckedBorderColor = BorderSubtle
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(12.dp))

            inlinePillsContent()
        }
    }
}

@Composable
fun InlineQuickPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    accentColor: Color = EmeraldArmed
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.16f) else SurfaceElevated,
        label = "quickPillBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) accentColor.copy(alpha = 0.55f) else BorderSubtle,
        label = "quickPillBorder"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) accentColor else TextSecondary,
        label = "quickPillText"
    )

    Surface(
        modifier = Modifier
            .clickable(onClick = onClick)
            .testTag(testTag),
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
