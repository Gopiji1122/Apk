package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GuardSettings
import com.example.security.AlarmState
import com.example.security.GuardRuntimeSnapshot
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldArmed
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun RadarStatusHeader(
    settings: GuardSettings,
    runtime: GuardRuntimeSnapshot,
    onDisarmAlarm: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAlarmRinging = runtime.alarmState == AlarmState.RINGING
    val isGracePeriod = runtime.alarmState == AlarmState.GRACE_PERIOD
    val isArmed = settings.anyModuleEnabled

    val accentColor by animateColorAsState(
        targetValue = when {
            isAlarmRinging -> CrimsonAlert
            isGracePeriod -> AmberWarning
            isArmed -> EmeraldArmed
            else -> TextMuted
        },
        animationSpec = tween(350),
        label = "radarAccent"
    )

    val cardBorderColor by animateColorAsState(
        targetValue = when {
            isAlarmRinging -> CrimsonAlert.copy(alpha = 0.7f)
            isGracePeriod -> AmberWarning.copy(alpha = 0.6f)
            isArmed -> EmeraldArmed.copy(alpha = 0.35f)
            else -> BorderSubtle
        },
        animationSpec = tween(350),
        label = "radarBorder"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "radarPulse")
    val pulseProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isAlarmRinging) 900 else 2200,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulseWave"
    )
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radarSweep"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("radar_status_header"),
        color = SurfaceCard,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, cardBorderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accentColor.copy(alpha = if (isArmed || isAlarmRinging) 0.12f else 0.04f),
                            Color.Transparent
                        ),
                        center = Offset(220f, 120f),
                        radius = 480f
                    )
                )
                .padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Pulsing Radar Ring Visual
                Box(
                    modifier = Modifier.size(84.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxRadius = size.minDimension / 2f

                        // Static inner grid rings
                        drawCircle(
                            color = accentColor.copy(alpha = 0.16f),
                            radius = maxRadius * 0.92f,
                            center = center,
                            style = Stroke(width = 1.dp.toPx())
                        )
                        drawCircle(
                            color = accentColor.copy(alpha = 0.22f),
                            radius = maxRadius * 0.64f,
                            center = center,
                            style = Stroke(width = 1.dp.toPx())
                        )

                        if (isArmed || isAlarmRinging || isGracePeriod) {
                            // Expanding pulse ripple
                            val waveRadius = maxRadius * (0.48f + 0.50f * pulseProgress)
                            val waveAlpha = (1f - pulseProgress) * 0.55f
                            drawCircle(
                                color = accentColor.copy(alpha = waveAlpha),
                                radius = waveRadius,
                                center = center,
                                style = Stroke(width = 2.dp.toPx())
                            )

                            // Sweeping tactical radar arc
                            val arcRadius = maxRadius * 0.80f
                            drawArc(
                                color = accentColor.copy(alpha = 0.85f),
                                startAngle = sweepAngle,
                                sweepAngle = 68f,
                                useCenter = false,
                                topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
                                size = Size(arcRadius * 2f, arcRadius * 2f),
                                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(
                                color = accentColor.copy(alpha = 0.15f),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = when {
                                isAlarmRinging || isGracePeriod -> Icons.Filled.WarningAmber
                                isArmed -> Icons.Filled.GppGood
                                else -> Icons.Filled.Shield
                            },
                            contentDescription = "Guard security status",
                            tint = accentColor,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    // Offline privacy indicator badge
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WifiOff,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = stringResource(R.string.status_offline_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    val headlineText = when {
                        isAlarmRinging -> stringResource(R.string.status_alarm_ringing)
                        isGracePeriod -> "GRACE WINDOW • ${runtime.graceSecondsRemaining}s"
                        isArmed -> {
                            val count = settings.activeModuleCount
                            stringResource(
                                R.string.status_armed_format,
                                count,
                                if (count == 1) "" else "S"
                            )
                        }
                        else -> stringResource(R.string.status_disarmed)
                    }

                    Text(
                        text = headlineText,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (isArmed || isAlarmRinging || isGracePeriod) accentColor else TextPrimary
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusMicroPill(
                            text = if (runtime.isServiceRunning) "SERVICE ACTIVE" else "SERVICE IDLE",
                            tint = if (runtime.isServiceRunning) EmeraldArmed else TextMuted
                        )
                        if (runtime.wakeLockHeld) {
                            StatusMicroPill(
                                text = "WAKELOCK",
                                tint = AmberWarning
                            )
                        }
                    }
                }
            }

            // High-visibility Disarm button whenever alarm is ringing or in grace window
            AnimatedVisibility(
                visible = isAlarmRinging || isGracePeriod,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column {
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onDisarmAlarm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("disarm_alarm_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonAlert,
                            contentColor = TextPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.NotificationsOff,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_disarm_now),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusMicroPill(
    text: String,
    tint: Color
) {
    Surface(
        color = SurfaceElevated,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .background(tint, CircleShape)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = tint
            )
        }
    }
}
