package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.DoNotTouch
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.PowerOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PickupSensitivity
import com.example.security.AlarmState
import com.example.ui.GuardUiState
import com.example.ui.components.InlineQuickPill
import com.example.ui.components.ModuleToggleCard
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

/**
 * Tab 2 — Dedicated Anti-Theft Alarms screen.
 * Hosts the 3 independent alarm modules (Pickup, Charger, Pocket) plus shared alarm response toggles.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlarmsScreen(
    uiState: GuardUiState,
    onTogglePickup: (Boolean) -> Unit,
    onToggleCharger: (Boolean) -> Unit,
    onTogglePocket: (Boolean) -> Unit,
    onCountdownChange: (Int) -> Unit,
    onSensitivityChange: (PickupSensitivity) -> Unit,
    onSelfieOnAlarmChange: (Boolean) -> Unit,
    onTorchFlashChange: (Boolean) -> Unit,
    onDisarmAlarm: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = uiState.settings
    val runtime = uiState.runtime
    val isAlarmActive = runtime.alarmState != AlarmState.IDLE

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("alarms_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header
        item(key = "alarms_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.alarms_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = stringResource(R.string.alarms_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Surface(
                    color = if (settings.activeAlarmCount > 0) EmeraldDim else SurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (settings.activeAlarmCount > 0) EmeraldArmed.copy(alpha = 0.4f) else BorderSubtle
                    )
                ) {
                    Text(
                        text = "${settings.activeAlarmCount}/3 ARMED",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.activeAlarmCount > 0) EmeraldArmed else TextMuted,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Active Alarm Alert + Disarm Card
        item(key = "alarms_active_alert") {
            AnimatedVisibility(
                visible = isAlarmActive,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                val isGrace = runtime.alarmState == AlarmState.GRACE_PERIOD
                val alertAccent = if (isGrace) AmberWarning else CrimsonAlert
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    color = CrimsonDim,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, alertAccent.copy(alpha = 0.65f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = alertAccent,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = if (isGrace) {
                                    "GRACE WINDOW • ${runtime.graceSecondsRemaining}s"
                                } else {
                                    stringResource(R.string.status_alarm_ringing)
                                },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = alertAccent
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onDisarmAlarm,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("alarms_disarm_button"),
                            shape = RoundedCornerShape(12.dp),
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

        // Alarm 1: Stationary Pickup Alarm
        item(key = "alarm_pickup") {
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
            )
        }

        // Alarm 2: Charger Unplug Alarm
        item(key = "alarm_charger") {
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

        // Alarm 3: Pocket Removal Alarm
        item(key = "alarm_pocket") {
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

        // Shared Alarm Quick-Toggles Card at Bottom
        item(key = "shared_alarm_actions") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .testTag("shared_alarm_toggles_card"),
                color = SurfaceCard,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, BorderSubtle)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.alarms_shared_options).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldArmed
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    SharedAlarmToggleRow(
                        title = stringResource(R.string.settings_selfie_on_alarm),
                        subtitle = stringResource(R.string.settings_selfie_on_alarm_desc),
                        checked = settings.selfieOnAlarm,
                        onCheckedChange = onSelfieOnAlarmChange,
                        testTag = "alarm_selfie_toggle"
                    )

                    HorizontalDivider(
                        color = BorderSubtle,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )

                    SharedAlarmToggleRow(
                        title = stringResource(R.string.settings_torch_flash),
                        subtitle = stringResource(R.string.settings_torch_flash_desc),
                        checked = settings.torchFlashOnAlarm,
                        onCheckedChange = onTorchFlashChange,
                        testTag = "alarm_torch_toggle"
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun SharedAlarmToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = AmoledBlack,
                checkedTrackColor = EmeraldArmed,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = SurfaceElevated,
                uncheckedBorderColor = BorderSubtle
            )
        )
    }
}
