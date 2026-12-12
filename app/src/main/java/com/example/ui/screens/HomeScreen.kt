package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraFront
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.R
import com.example.security.PermissionHelper
import com.example.ui.GuardUiState
import com.example.ui.components.PermissionChecklistCard
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldArmed
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Tab 1 — Intruder (Main Home Screen).
 * Dedicated strictly to Intruder Selfie & App Tracker (WTMP) photo capture.
 * Contains NO alarm toggles.
 */
@Composable
fun HomeScreen(
    uiState: GuardUiState,
    onRefreshPermissions: () -> Unit,
    onToggleWtmp: (Boolean) -> Unit,
    onPinThresholdChange: (Int) -> Unit,
    onFingerprintThresholdChange: (Int) -> Unit,
    onCaptureOnUnlockChange: (Boolean) -> Unit,
    onCaptureEveryNthUnlockChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        onRefreshPermissions()
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { onRefreshPermissions() }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { onRefreshPermissions() }

    val settingsIntentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { onRefreshPermissions() }

    val settings = uiState.settings
    val runtime = uiState.runtime
    val permissions = uiState.permissions

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("intruder_home_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Minimal Header
        item(key = "intruder_brand_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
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
                }

                Surface(
                    color = if (settings.wtmpEnabled) EmeraldDim else SurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (settings.wtmpEnabled) EmeraldArmed.copy(alpha = 0.4f) else BorderSubtle
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraFront,
                            contentDescription = null,
                            tint = if (settings.wtmpEnabled) EmeraldArmed else TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (settings.wtmpEnabled) "WTMP ON" else "WTMP OFF",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (settings.wtmpEnabled) EmeraldArmed else TextMuted
                        )
                    }
                }
            }
        }

        // Prominent Animated Arm / Disarm Hero Button
        item(key = "intruder_hero_card") {
            IntruderArmHeroCard(
                armed = settings.wtmpEnabled,
                failedPinCount = runtime.failedPinCount,
                pinThreshold = settings.pinAttemptThreshold,
                failedFpCount = runtime.failedFingerprintCount,
                fpThreshold = settings.fingerprintAttemptThreshold,
                onToggleArmed = { onToggleWtmp(!settings.wtmpEnabled) },
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }

        // Compact Collapsible Permission Checklist — ONLY visible if any required permission is missing
        item(key = "conditional_permission_checklist") {
            AnimatedVisibility(
                visible = !permissions.allGranted,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                PermissionChecklistCard(
                    permissions = permissions,
                    onRequestCamera = {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onRequestDeviceAdmin = {
                        runCatching {
                            settingsIntentLauncher.launch(PermissionHelper.buildDeviceAdminIntent(context))
                        }
                    },
                    onRequestUsageAccess = {
                        runCatching {
                            settingsIntentLauncher.launch(PermissionHelper.buildUsageAccessIntent(context))
                        }.onFailure {
                            runCatching {
                                settingsIntentLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                            }
                        }
                    },
                    onRequestNotifications = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            onRefreshPermissions()
                        }
                    },
                    onRequestBatteryOptimization = {
                        runCatching {
                            settingsIntentLauncher.launch(
                                PermissionHelper.buildIgnoreBatteryOptimizationIntent(context)
                            )
                        }.onFailure {
                            runCatching {
                                settingsIntentLauncher.launch(
                                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                )
                            }
                        }
                    },
                    modifier = Modifier.widthIn(max = 640.dp)
                )
            }
        }

        // Compact Inline Intruder Capture Quick-Settings Card
        item(key = "intruder_triggers_card") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .testTag("intruder_triggers_card"),
                color = SurfaceCard,
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp)
                ) {
                    Text(
                        text = stringResource(R.string.intruder_triggers_title).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldArmed
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // 1. Wrong PIN / Password Threshold (1..5, default 2)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Pin,
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.intruder_pin_threshold),
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = stringResource(R.string.intruder_pin_threshold_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    AttemptCountSelector(
                        options = listOf(1, 2, 3, 4, 5),
                        selected = settings.pinAttemptThreshold,
                        onSelect = onPinThresholdChange,
                        testTagPrefix = "pin_threshold"
                    )

                    HorizontalDivider(
                        color = BorderSubtle,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )

                    // 2. Wrong Fingerprint / Biometric Threshold (1..5, default 3)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fingerprint,
                                contentDescription = null,
                                tint = CyanInfo,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.intruder_fp_threshold),
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                        }

                        // Optional Lock-Screen Biometric Accessibility Monitor status pill
                        Surface(
                            modifier = Modifier
                                .clickable {
                                    runCatching {
                                        settingsIntentLauncher.launch(
                                            PermissionHelper.buildAccessibilitySettingsIntent()
                                        )
                                    }
                                }
                                .testTag("fingerprint_accessibility_pill"),
                            color = if (permissions.fingerprintAccessibilityEnabled) EmeraldDim else SurfaceElevated,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (permissions.fingerprintAccessibilityEnabled) {
                                    EmeraldArmed.copy(alpha = 0.4f)
                                } else {
                                    AmberWarning.copy(alpha = 0.4f)
                                }
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (permissions.fingerprintAccessibilityEnabled) {
                                        Icons.Filled.CheckCircle
                                    } else {
                                        Icons.Outlined.OpenInNew
                                    },
                                    contentDescription = "Lock-screen biometric listener status",
                                    tint = if (permissions.fingerprintAccessibilityEnabled) EmeraldArmed else AmberWarning,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (permissions.fingerprintAccessibilityEnabled) "Lock Monitor ON" else "Enable Lock Monitor",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (permissions.fingerprintAccessibilityEnabled) EmeraldArmed else AmberWarning
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = stringResource(R.string.intruder_fp_threshold_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    AttemptCountSelector(
                        options = listOf(1, 2, 3, 4, 5),
                        selected = settings.fingerprintAttemptThreshold,
                        accentColor = CyanInfo,
                        onSelect = onFingerprintThresholdChange,
                        testTagPrefix = "fp_threshold"
                    )

                    HorizontalDivider(
                        color = BorderSubtle,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )

                    // 3. Capture on Successful Unlock + Capture Every Nth Unlock
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LockOpen,
                                    contentDescription = null,
                                    tint = if (settings.wtmpCaptureOnUnlock) EmeraldArmed else TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.intruder_capture_unlock),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary
                                )
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = stringResource(R.string.intruder_capture_unlock_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = settings.wtmpCaptureOnUnlock,
                            onCheckedChange = onCaptureOnUnlockChange,
                            modifier = Modifier.testTag("capture_on_unlock_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = AmoledBlack,
                                checkedTrackColor = EmeraldArmed,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = SurfaceElevated,
                                uncheckedBorderColor = BorderSubtle
                            )
                        )
                    }

                    AnimatedVisibility(
                        visible = settings.wtmpCaptureOnUnlock,
                        enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut()
                    ) {
                        Column(modifier = Modifier.padding(top = 12.dp)) {
                            Text(
                                text = stringResource(R.string.intruder_capture_nth_label).uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    1 to "Every 1st",
                                    2 to "Every 2nd",
                                    3 to "Every 3rd",
                                    5 to "Every 5th"
                                ).forEach { (nth, label) ->
                                    val selected = settings.captureEveryNthUnlock == nth
                                    val bg by animateColorAsState(
                                        targetValue = if (selected) EmeraldArmed.copy(alpha = 0.16f) else SurfaceElevated,
                                        label = "nthBg"
                                    )
                                    val border by animateColorAsState(
                                        targetValue = if (selected) EmeraldArmed.copy(alpha = 0.6f) else BorderSubtle,
                                        label = "nthBorder"
                                    )
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                            .clickable { onCaptureEveryNthUnlockChange(nth) }
                                            .testTag("capture_nth_$nth"),
                                        color = bg,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, border)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) EmeraldArmed else TextSecondary
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(10.dp)) }
    }
}

@Composable
private fun IntruderArmHeroCard(
    armed: Boolean,
    failedPinCount: Int,
    pinThreshold: Int,
    failedFpCount: Int,
    fpThreshold: Int,
    onToggleArmed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent by animateColorAsState(
        targetValue = if (armed) EmeraldArmed else TextMuted,
        animationSpec = tween(320),
        label = "heroAccent"
    )
    val borderColor by animateColorAsState(
        targetValue = if (armed) EmeraldArmed.copy(alpha = 0.42f) else BorderSubtle,
        animationSpec = tween(320),
        label = "heroBorder"
    )
    val buttonScale by animateFloatAsState(
        targetValue = if (armed) 1.03f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "heroScale"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "heroRadar")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "heroPulse"
    )
    val sweep by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(3800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "heroSweep"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("intruder_hero_card"),
        color = SurfaceCard,
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            accent.copy(alpha = if (armed) 0.14f else 0.04f),
                            Color.Transparent
                        ),
                        radius = 560f
                    )
                )
                .padding(vertical = 24.dp, horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Interactive Pulsing Radar Arm/Disarm Hero Button
            Box(
                modifier = Modifier
                    .size(152.dp)
                    .scale(buttonScale)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleArmed)
                    .testTag("intruder_arm_hero_button"),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxR = size.minDimension / 2f

                    drawCircle(
                        color = accent.copy(alpha = 0.15f),
                        radius = maxR * 0.94f,
                        center = center,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    drawCircle(
                        color = accent.copy(alpha = 0.24f),
                        radius = maxR * 0.72f,
                        center = center,
                        style = Stroke(width = 1.2.dp.toPx())
                    )

                    if (armed) {
                        val waveR = maxR * (0.56f + 0.42f * pulse)
                        drawCircle(
                            color = EmeraldArmed.copy(alpha = (1f - pulse) * 0.55f),
                            radius = waveR,
                            center = center,
                            style = Stroke(width = 2.dp.toPx())
                        )
                        val arcR = maxR * 0.84f
                        drawArc(
                            color = EmeraldArmed.copy(alpha = 0.9f),
                            startAngle = sweep,
                            sweepAngle = 74f,
                            useCenter = false,
                            topLeft = Offset(center.x - arcR, center.y - arcR),
                            size = Size(arcR * 2f, arcR * 2f),
                            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }

                Surface(
                    modifier = Modifier.size(96.dp),
                    shape = CircleShape,
                    color = if (armed) EmeraldDim else SurfaceElevated,
                    border = BorderStroke(1.5.dp, accent.copy(alpha = if (armed) 0.8f else 0.35f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = if (armed) Icons.Filled.GppGood else Icons.Filled.PowerSettingsNew,
                            contentDescription = if (armed) "Disarm Intruder Guard" else "Arm Intruder Guard",
                            tint = accent,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (armed) "ARMED" else "OFF",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = accent
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = if (armed) {
                    stringResource(R.string.intruder_status_armed)
                } else {
                    stringResource(R.string.intruder_status_standby)
                },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = if (armed) EmeraldArmed else TextPrimary
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = if (armed) {
                    stringResource(R.string.intruder_tap_to_disarm)
                } else {
                    stringResource(R.string.intruder_tap_to_arm)
                },
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Live Independent Attempt Telemetry Pills
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TelemetryChip(
                    label = "PIN $failedPinCount/$pinThreshold",
                    tint = if (armed) EmeraldArmed else TextMuted
                )
                TelemetryChip(
                    label = "BIO $failedFpCount/$fpThreshold",
                    tint = if (armed) CyanInfo else TextMuted
                )
            }
        }
    }
}

@Composable
private fun TelemetryChip(
    label: String,
    tint: Color
) {
    Surface(
        color = SurfaceElevated,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .background(tint, CircleShape)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = tint
            )
        }
    }
}

@Composable
private fun AttemptCountSelector(
    options: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
    testTagPrefix: String,
    accentColor: Color = EmeraldArmed
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { count ->
            val isSelected = count == selected
            val bg by animateColorAsState(
                targetValue = if (isSelected) accentColor.copy(alpha = 0.16f) else SurfaceElevated,
                label = "attemptBg"
            )
            val border by animateColorAsState(
                targetValue = if (isSelected) accentColor.copy(alpha = 0.65f) else BorderSubtle,
                label = "attemptBorder"
            )
            val textColor by animateColorAsState(
                targetValue = if (isSelected) accentColor else TextSecondary,
                label = "attemptText"
            )

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clickable { onSelect(count) }
                    .testTag("${testTagPrefix}_$count"),
                color = bg,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, border)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "$count",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = textColor
                    )
                }
            }
        }
    }
}
