package com.example.ui.screens

import androidx.biometric.BiometricManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.R
import com.example.data.GuardSettings
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonDim
import com.example.ui.theme.CyanDim
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldArmed
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

/**
 * Tab 4 — General App Settings:
 * Grace Period (0s/2s/3s), Discreet Notification, Biometric App Lock,
 * Auto-Cleanup Retention, Deactivate Device Admin & Uninstall helper,
 * and expandable Biometric Debug Log for inspecting lock-screen accessibility events.
 */
@Composable
fun SettingsScreen(
    settings: GuardSettings,
    biometricDebugLogs: List<String>,
    onGracePeriodChange: (Int) -> Unit,
    onDiscreetNotificationChange: (Boolean) -> Unit,
    onBiometricLockChange: (Boolean) -> Unit,
    onAutoCleanupLimitChange: (Int) -> Unit,
    onRefreshBiometricLogs: () -> Unit,
    onClearBiometricLogs: () -> Unit,
    onDeactivateAdminAndUninstall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showUninstallDialog by remember { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        onRefreshBiometricLogs()
    }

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
                    text = stringResource(R.string.settings_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // Section 1: General Protection & Discreet Mode
        item(key = "section_general") {
            SettingsGroupCard(
                title = stringResource(R.string.settings_section_general),
                modifier = Modifier.widthIn(max = 640.dp)
            ) {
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
                    title = stringResource(R.string.settings_discreet_notif),
                    subtitle = stringResource(R.string.settings_discreet_notif_desc),
                    checked = settings.discreetNotification,
                    onCheckedChange = onDiscreetNotificationChange,
                    testTag = "setting_discreet_notif_switch"
                )
            }
        }

        // Section 2: Privacy & Vault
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

        // Section 3: Deactivate Device Admin & Uninstall Helper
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

        // Section 4: Compact Expandable Biometric Debug Log (last 15 lock-screen events)
        item(key = "section_biometric_debug_log") {
            BiometricDebugLogCard(
                logs = biometricDebugLogs,
                onClear = onClearBiometricLogs,
                modifier = Modifier.widthIn(max = 640.dp)
            )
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
private fun BiometricDebugLogCard(
    logs: List<String>,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboardManager = LocalClipboardManager.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1_800L)
            copiedFeedback = false
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("biometric_debug_log_card"),
        color = SurfaceCard,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("biometric_debug_log_header"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.BugReport,
                    contentDescription = null,
                    tint = CyanInfo,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Biometric Debug Log",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Text(
                        text = "Last 15 lock-screen accessibility events",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                Surface(
                    color = if (logs.isNotEmpty()) CyanDim else SurfaceElevated,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, CyanInfo.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = "${logs.size}/15",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (logs.isNotEmpty()) CyanInfo else TextMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse debug log" else "Expand debug log",
                    tint = TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                ) {
                    HorizontalDivider(color = BorderSubtle)
                    Spacer(modifier = Modifier.height(10.dp))

                    // Copy & Clear action buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (logs.isNotEmpty()) {
                                    clipboardManager.setText(AnnotatedString(logs.joinToString("\n")))
                                    copiedFeedback = true
                                }
                            },
                            enabled = logs.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .testTag("biometric_debug_copy_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (copiedFeedback) EmeraldArmed.copy(alpha = 0.6f) else CyanInfo.copy(alpha = 0.45f)
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (copiedFeedback) EmeraldArmed else CyanInfo
                            )
                        ) {
                            Icon(
                                imageVector = if (copiedFeedback) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (copiedFeedback) "Copied" else "Copy",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }

                        OutlinedButton(
                            onClick = onClear,
                            enabled = logs.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .testTag("biometric_debug_clear_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.45f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonAlert)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Clear",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (logs.isEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = SurfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BorderSubtle)
                        ) {
                            Text(
                                text = "No lock-screen events recorded yet. Lock the screen and test a wrong fingerprint to inspect raw SystemUI/Oplus events.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            logs.forEachIndexed { index, entry ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("biometric_debug_entry_$index"),
                                    color = SurfaceElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, BorderSubtle)
                                ) {
                                    Text(
                                        text = entry,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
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
