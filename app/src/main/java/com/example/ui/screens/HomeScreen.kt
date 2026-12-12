package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CameraFront
import androidx.compose.material.icons.filled.DoNotTouch
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.PowerOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.R
import com.example.data.PickupSensitivity
import com.example.security.PermissionHelper
import com.example.ui.GuardUiState
import com.example.ui.components.InlineQuickPill
import com.example.ui.components.ModuleToggleCard
import com.example.ui.components.PermissionChecklistCard
import com.example.ui.components.RadarStatusHeader
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldArmed
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    uiState: GuardUiState,
    onRefreshPermissions: () -> Unit,
    onToggleWtmp: (Boolean) -> Unit,
    onToggleWtmpCaptureOnUnlock: (Boolean) -> Unit,
    onTogglePickup: (Boolean) -> Unit,
    onToggleCharger: (Boolean) -> Unit,
    onTogglePocket: (Boolean) -> Unit,
    onCountdownChange: (Int) -> Unit,
    onSensitivityChange: (PickupSensitivity) -> Unit,
    onDisarmAlarm: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        onRefreshPermissions()
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onRefreshPermissions()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onRefreshPermissions()
    }

    val settingsIntentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onRefreshPermissions()
    }

    val settings = uiState.settings
    val runtime = uiState.runtime

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("home_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Brand Header
        item(key = "brand_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Offline Anti-Theft & Intruder Guard",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                Surface(
                    color = SurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, EmeraldArmed.copy(alpha = 0.25f))
                ) {
                    Text(
                        text = "LOCAL VAULT",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldArmed,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
        }

        // Pulsing Radar Status Header
        item(key = "radar_header") {
            RadarStatusHeader(
                settings = settings,
                runtime = runtime,
                onDisarmAlarm = onDisarmAlarm,
                modifier = Modifier.widthIn(max = 640.dp)
            )
        }

        // Compact Collapsible Permission Checklist
        item(key = "permission_checklist") {
            PermissionChecklistCard(
                permissions = uiState.permissions,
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

        // Section Label
        item(key = "modules_section_label") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "SECURITY MODULES",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Text(
                    text = "${settings.activeModuleCount}/4 ACTIVE",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (settings.anyModuleEnabled) EmeraldArmed else TextMuted
                )
            }
        }

        // Module 1: Intruder Selfie & App Tracker (WTMP)
        item(key = "module_wtmp") {
            ModuleToggleCard(
                title = stringResource(R.string.module_wtmp_title),
                subtitle = stringResource(R.string.module_wtmp_subtitle),
                icon = Icons.Filled.CameraFront,
                enabled = settings.wtmpEnabled,
                phase = runtime.wtmpPhase,
                testTagPrefix = "module_wtmp",
                onToggle = onToggleWtmp,
                modifier = Modifier.widthIn(max = 640.dp),
                inlinePillsContent = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        InlineQuickPill(
                            label = "Threshold: ${settings.wrongAttemptThreshold}x fail",
                            selected = settings.wtmpEnabled,
                            onClick = {},
                            testTag = "wtmp_threshold_badge"
                        )
                        InlineQuickPill(
                            label = if (settings.wtmpCaptureOnUnlock) "Unlock Selfie: ON" else "Unlock Selfie: OFF",
                            selected = settings.wtmpCaptureOnUnlock,
                            accentColor = CyanInfo,
                            onClick = { onToggleWtmpCaptureOnUnlock(!settings.wtmpCaptureOnUnlock) },
                            testTag = "wtmp_unlock_capture_pill"
                        )
                    }
                }
            )
        }

        // Module 2: Stationary Pickup Alarm
        item(key = "module_pickup") {
            ModuleToggleCard(
                title = stringResource(R.string.module_pickup_title),
                subtitle = stringResource(R.string.module_pickup_subtitle),
                icon = Icons.Filled.DoNotTouch,
                enabled = settings.pickupEnabled,
                phase = runtime.pickupPhase,
                countdownSeconds = runtime.pickupCountdownSeconds,
                testTagPrefix = "module_pickup",
                onToggle = onTogglePickup,
                modifier = Modifier.widthIn(max = 640.dp),
                inlinePillsContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "DELAY",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                            listOf(5, 10).forEach { sec ->
                                InlineQuickPill(
                                    label = "${sec}s",
                                    selected = settings.armingCountdownSeconds == sec,
                                    onClick = { onCountdownChange(sec) },
                                    testTag = "pickup_countdown_${sec}s"
                                )
                            }
                            Text(
                                text = "TILT",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .align(Alignment.CenterVertically)
                            )
                            PickupSensitivity.entries.forEach { level ->
                                InlineQuickPill(
                                    label = level.label,
                                    selected = settings.pickupSensitivity == level,
                                    onClick = { onSensitivityChange(level) },
                                    testTag = "pickup_sens_${level.code.lowercase()}"
                                )
                            }
                        }
                    }
                }
            )
        }

        // Module 3: Charger Unplug Alarm
        item(key = "module_charger") {
            ModuleToggleCard(
                title = stringResource(R.string.module_charger_title),
                subtitle = stringResource(R.string.module_charger_subtitle),
                icon = Icons.Filled.BatteryChargingFull,
                enabled = settings.chargerEnabled,
                phase = runtime.chargerPhase,
                testTagPrefix = "module_charger",
                onToggle = onToggleCharger,
                modifier = Modifier.widthIn(max = 640.dp),
                inlinePillsContent = {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = SurfaceElevated,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (runtime.isPowerConnected) EmeraldArmed.copy(alpha = 0.4f) else TextMuted.copy(alpha = 0.3f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (runtime.isPowerConnected) Icons.Outlined.Bolt else Icons.Outlined.PowerOff,
                                    contentDescription = null,
                                    tint = if (runtime.isPowerConnected) EmeraldArmed else TextSecondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (runtime.isPowerConnected) "Cable Connected" else "Not Plugged In",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (runtime.isPowerConnected) EmeraldArmed else TextSecondary
                                )
                            }
                        }

                        Surface(
                            color = SurfaceElevated,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "0% WAKELOCK",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            )
        }

        // Module 4: Pocket Removal Alarm
        item(key = "module_pocket") {
            ModuleToggleCard(
                title = stringResource(R.string.module_pocket_title),
                subtitle = stringResource(R.string.module_pocket_subtitle),
                icon = Icons.Filled.PhonelinkLock,
                enabled = settings.pocketEnabled,
                phase = runtime.pocketPhase,
                countdownSeconds = runtime.pocketCountdownSeconds,
                testTagPrefix = "module_pocket",
                onToggle = onTogglePocket,
                modifier = Modifier.widthIn(max = 640.dp),
                inlinePillsContent = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "DELAY",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                        listOf(5, 10).forEach { sec ->
                            InlineQuickPill(
                                label = "${sec}s",
                                selected = settings.armingCountdownSeconds == sec,
                                onClick = { onCountdownChange(sec) },
                                testTag = "pocket_countdown_${sec}s"
                            )
                        }
                        Surface(
                            color = SurfaceElevated,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "PROXIMITY: NEAR → FAR",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}
