package com.example.ui.screens

import androidx.biometric.BiometricManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.NoPhotography
import androidx.compose.material.icons.outlined.PhotoCameraFront
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GuardSettings
import com.example.data.PickupSensitivity
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonDim
import com.example.ui.theme.EmeraldArmed
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    settings: GuardSettings,
    onWrongAttemptThresholdChange: (Int) -> Unit,
    onCaptureOnUnlockChange: (Boolean) -> Unit,
    onArmingCountdownChange: (Int) -> Unit,
    onPickupSensitivityChange: (PickupSensitivity) -> Unit,
    onGracePeriodChange: (Int) -> Unit,
    onSelfieOnAlarmChange: (Boolean) -> Unit,
    onTorchFlashChange: (Boolean) -> Unit,
    onBiometricLockChange: (Boolean) -> Unit,
    onAutoCleanupLimitChange: (Int) -> Unit,
    onDeactivateAdminAndUninstall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showUninstallDialog by remember { mutableStateOf(false) }

    val biometricAvailable = remember(context) {
        val bm = BiometricManager.from(context)
        val result = bm.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
        result == BiometricManager.BIOMETRIC_SUCCESS
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("settings_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item(key = "settings_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = "All policies enforced strictly on-device",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // Section 1: Intruder Capture (WTMP)
        item(key = "section_wtmp") {
            SettingsGroupCard(
                title = stringResource(R.string.settings_section_wtmp),
                modifier = Modifier.widthIn(max = 640.dp)
            ) {
                SegmentedOptionRow(
                    title = stringResource(R.string.settings_wrong_attempts),
                    subtitle = stringResource(R.string.settings_wrong_attempts_desc),
                    options = listOf(1 to "1", 2 to "2", 3 to "3", 5 to "5"),
                    selectedValue = settings.wrongAttemptThreshold,
                    onSelect = onWrongAttemptThresholdChange,
                    testTagPrefix = "setting_wrong_attempts"
                )
                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 12.dp))
                SettingsToggleRow(
                    title = stringResource(R.string.settings_capture_unlock),
                    subtitle = stringResource(R.string.settings_capture_unlock_desc),
                    checked = settings.wtmpCaptureOnUnlock,
                    onCheckedChange = onCaptureOnUnlockChange,
                    testTag = "setting_capture_unlock_switch"
                )
            }
        }

        // Section 2: Alarm & Motion Engine
        item(key = "section_alarm") {
            SettingsGroupCard(
                title = stringResource(R.string.settings_section_alarm),
                modifier = Modifier.widthIn(max = 640.dp)
            ) {
                SegmentedOptionRow(
                    title = stringResource(R.string.settings_arming_countdown),
                    subtitle = stringResource(R.string.settings_arming_countdown_desc),
                    options = listOf(5 to "5s", 10 to "10s"),
                    selectedValue = settings.armingCountdownSeconds,
                    onSelect = onArmingCountdownChange,
                    testTagPrefix = "setting_countdown"
                )
                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 12.dp))
                SegmentedOptionRow(
                    title = stringResource(R.string.settings_pickup_sensitivity),
                    subtitle = stringResource(R.string.settings_pickup_sensitivity_desc),
                    options = PickupSensitivity.entries.map { it to it.label },
                    selectedValue = settings.pickupSensitivity,
                    onSelect = onPickupSensitivityChange,
                    testTagPrefix = "setting_sensitivity"
                )
                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 12.dp))
                SegmentedOptionRow(
                    title = stringResource(R.string.settings_grace_period),
                    subtitle = stringResource(R.string.settings_grace_period_desc),
                    options = listOf(0 to "0s", 2 to "2s", 3 to "3s"),
                    selectedValue = settings.gracePeriodSeconds,
                    onSelect = onGracePeriodChange,
                    testTagPrefix = "setting_grace"
                )
                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 12.dp))
                SettingsToggleRow(
                    title = stringResource(R.string.settings_selfie_on_alarm),
                    subtitle = stringResource(R.string.settings_selfie_on_alarm_desc),
                    checked = settings.selfieOnAlarm,
                    onCheckedChange = onSelfieOnAlarmChange,
                    testTag = "setting_selfie_alarm_switch"
                )
                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 12.dp))
                SettingsToggleRow(
                    title = stringResource(R.string.settings_torch_flash),
                    subtitle = stringResource(R.string.settings_torch_flash_desc),
                    checked = settings.torchFlashOnAlarm,
                    onCheckedChange = onTorchFlashChange,
                    testTag = "setting_torch_flash_switch"
                )
            }
        }

        // Section 3: Privacy & Vault
        item(key = "section_privacy") {
            SettingsGroupCard(
                title = stringResource(R.string.settings_section_privacy),
                modifier = Modifier.widthIn(max = 640.dp)
            ) {
                SettingsToggleRow(
                    title = stringResource(R.string.settings_biometric_lock),
                    subtitle = if (biometricAvailable) {
                        stringResource(R.string.settings_biometric_lock_desc)
                    } else {
                        "Set up a screen lock or biometric on this device first"
                    },
                    checked = settings.biometricLockEnabled,
                    enabled = biometricAvailable || settings.biometricLockEnabled,
                    onCheckedChange = onBiometricLockChange,
                    testTag = "setting_biometric_switch"
                )
                HorizontalDivider(color = BorderSubtle, modifier = Modifier.padding(vertical = 12.dp))
                SegmentedOptionRow(
                    title = stringResource(R.string.settings_auto_cleanup),
                    subtitle = stringResource(R.string.settings_auto_cleanup_desc),
                    options = listOf(20 to "Last 20", 50 to "Last 50", 100 to "Last 100"),
                    selectedValue = settings.autoCleanupLimit,
                    onSelect = onAutoCleanupLimitChange,
                    testTagPrefix = "setting_cleanup"
                )
            }
        }

        // Section 4: Deactivate Device Admin & Uninstall Helper
        item(key = "section_danger") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
                color = SurfaceCard,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.settings_section_danger).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = CrimsonAlert
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.settings_deactivate_uninstall_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = { showUninstallDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("deactivate_admin_uninstall_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonDim,
                            contentColor = CrimsonAlert
                        ),
                        border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.55f))
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteForever,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.settings_deactivate_uninstall),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showUninstallDialog) {
        AlertDialog(
            onDismissRequest = { showUninstallDialog = false },
            containerColor = SurfaceCard,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Deactivate & Uninstall GuardWTMP?") },
            text = {
                Text("This will disarm all active modules, remove Device Admin privileges, and launch the Android uninstall prompt.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUninstallDialog = false
                        onDeactivateAdminAndUninstall()
                    },
                    modifier = Modifier.testTag("confirm_deactivate_uninstall")
                ) {
                    Text("Proceed", color = CrimsonAlert)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUninstallDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SettingsGroupCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = SurfaceCard,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = EmeraldArmed
            )
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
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
                color = if (enabled) TextPrimary else TextMuted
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
            enabled = enabled,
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

@Composable
private fun <T> SegmentedOptionRow(
    title: String,
    subtitle: String,
    options: List<Pair<T, String>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    testTagPrefix: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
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
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (value, label) ->
                val selected = value == selectedValue
                val bgColor by animateColorAsState(
                    targetValue = if (selected) EmeraldArmed.copy(alpha = 0.16f) else SurfaceElevated,
                    label = "segBg"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (selected) EmeraldArmed.copy(alpha = 0.6f) else BorderSubtle,
                    label = "segBorder"
                )
                val txtColor by animateColorAsState(
                    targetValue = if (selected) EmeraldArmed else TextSecondary,
                    label = "segText"
                )

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clickable { onSelect(value) }
                        .testTag("${testTagPrefix}_${label.lowercase().replace(" ", "_")}"),
                    color = bgColor,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = txtColor
                        )
                    }
                }
            }
        }
    }
}
