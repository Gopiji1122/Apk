package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraFront
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CameraFront
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.security.AlarmState
import com.example.ui.components.BiometricLockGate
import com.example.ui.screens.AlarmsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonDim
import com.example.ui.theme.EmeraldArmed
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

private enum class GuardTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    INTRUDER(
        labelRes = R.string.nav_intruder,
        selectedIcon = Icons.Filled.CameraFront,
        unselectedIcon = Icons.Outlined.CameraFront,
        testTag = "nav_intruder_tab"
    ),
    ALARMS(
        labelRes = R.string.nav_alarms,
        selectedIcon = Icons.Filled.NotificationsActive,
        unselectedIcon = Icons.Outlined.NotificationsActive,
        testTag = "nav_alarms_tab"
    ),
    REPORTS(
        labelRes = R.string.nav_reports,
        selectedIcon = Icons.Filled.History,
        unselectedIcon = Icons.Outlined.History,
        testTag = "nav_reports_tab"
    ),
    SETTINGS(
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings_tab"
    )
}

@Composable
fun GuardApp(
    viewModel: GuardViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var unlockedInSession by rememberSaveable { mutableStateOf(false) }

    val shouldLock = uiState.settings.biometricLockEnabled && !unlockedInSession

    AnimatedContent(
        targetState = shouldLock,
        transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(180)) },
        label = "biometricGateTransition"
    ) { locked ->
        if (locked) {
            BiometricLockGate(
                onAuthenticated = {
                    unlockedInSession = true
                    viewModel.onBiometricGateSuccess()
                },
                onAuthenticationFailedAttempt = viewModel::onBiometricGateFailure
            )
        } else {
            GuardMainShell(
                uiState = uiState,
                viewModel = viewModel
            )
        }
    }
}

@Composable
private fun GuardMainShell(
    uiState: GuardUiState,
    viewModel: GuardViewModel
) {
    var activeTab by rememberSaveable { mutableStateOf(GuardTab.INTRUDER) }

    // Return to Intruder Home tab when pressing Back on secondary tabs
    BackHandler(enabled = activeTab != GuardTab.INTRUDER) {
        activeTab = GuardTab.INTRUDER
    }

    val isAlarmActive = uiState.runtime.alarmState != AlarmState.IDLE

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = AmoledBlack,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Global emergency Disarm strip when siren/grace period is active on any non-Alarms tab
                AnimatedVisibility(
                    visible = isAlarmActive && activeTab != GuardTab.ALARMS,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    val isGrace = uiState.runtime.alarmState == AlarmState.GRACE_PERIOD
                    val accent = if (isGrace) AmberWarning else CrimsonAlert
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = viewModel::disarmActiveAlarm)
                            .testTag("global_disarm_banner"),
                        color = CrimsonDim,
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsOff,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isGrace) {
                                    "GRACE ${uiState.runtime.graceSecondsRemaining}s • TAP TO DISARM"
                                } else {
                                    "SIREN ACTIVE • TAP TO DISARM"
                                },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = accent
                            )
                        }
                    }
                }

                GuardFourTabBottomBar(
                    activeTab = activeTab,
                    alarmsArmedCount = uiState.settings.activeAlarmCount,
                    alarmRinging = isAlarmActive,
                    reportsCount = uiState.reports.size,
                    onSelectTab = { activeTab = it }
                )
            }
        }
    ) { innerPadding ->
        AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(160))
            },
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding),
            label = "guardTabTransition"
        ) { tab ->
            when (tab) {
                GuardTab.INTRUDER -> HomeScreen(
                    uiState = uiState,
                    onRefreshPermissions = viewModel::refreshPermissions,
                    onToggleWtmp = viewModel::toggleWtmp,
                    onPinThresholdChange = viewModel::setPinAttemptThreshold,
                    onFingerprintThresholdChange = viewModel::setFingerprintAttemptThreshold,
                    onCaptureOnUnlockChange = viewModel::setWtmpCaptureOnUnlock,
                    onCaptureEveryNthUnlockChange = viewModel::setCaptureEveryNthUnlock
                )

                GuardTab.ALARMS -> AlarmsScreen(
                    uiState = uiState,
                    onTogglePickup = viewModel::togglePickup,
                    onToggleCharger = viewModel::toggleCharger,
                    onTogglePocket = viewModel::togglePocket,
                    onCountdownChange = viewModel::setArmingCountdownSeconds,
                    onSensitivityChange = viewModel::setPickupSensitivity,
                    onSelfieOnAlarmChange = viewModel::setSelfieOnAlarm,
                    onTorchFlashChange = viewModel::setTorchFlashOnAlarm,
                    onDisarmAlarm = viewModel::disarmActiveAlarm
                )

                GuardTab.REPORTS -> ReportsScreen(
                    reports = uiState.reports,
                    onDeleteReport = viewModel::deleteReport,
                    onClearAllReports = viewModel::clearAllReports
                )

                GuardTab.SETTINGS -> {
                    val debugLogs by viewModel.biometricDebugLogs.collectAsStateWithLifecycle()
                    SettingsScreen(
                        settings = uiState.settings,
                        biometricDebugLogs = debugLogs,
                        onGracePeriodChange = viewModel::setGracePeriodSeconds,
                        onDiscreetNotificationChange = viewModel::setDiscreetNotification,
                        onBiometricLockChange = viewModel::setBiometricLockEnabled,
                        onAutoCleanupLimitChange = viewModel::setAutoCleanupLimit,
                        onRefreshBiometricLogs = viewModel::refreshBiometricDebugLogs,
                        onClearBiometricLogs = viewModel::clearBiometricDebugLogs,
                        onDeactivateAdminAndUninstall = viewModel::deactivateDeviceAdminAndUninstall
                    )
                }
            }
        }
    }
}

@Composable
private fun GuardFourTabBottomBar(
    activeTab: GuardTab,
    alarmsArmedCount: Int,
    alarmRinging: Boolean,
    reportsCount: Int,
    onSelectTab: (GuardTab) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceCard)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(color = BorderSubtle, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(70.dp)
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GuardTab.entries.forEach { tab ->
                val selected = activeTab == tab
                val tint by animateColorAsState(
                    targetValue = if (selected) EmeraldArmed else TextMuted,
                    animationSpec = tween(220),
                    label = "tabTint"
                )
                val pillBg by animateColorAsState(
                    targetValue = if (selected) EmeraldDim else Color.Transparent,
                    animationSpec = tween(220),
                    label = "tabPillBg"
                )

                val badgeDotColor: Color? = when (tab) {
                    GuardTab.ALARMS -> when {
                        alarmRinging -> CrimsonAlert
                        alarmsArmedCount > 0 -> EmeraldArmed
                        else -> null
                    }
                    GuardTab.REPORTS -> if (reportsCount > 0) CrimsonAlert else null
                    else -> null
                }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTab(tab) }
                        )
                        .testTag(tab.testTag),
                    color = pillBg,
                    shape = RoundedCornerShape(14.dp),
                    border = if (selected) BorderStroke(1.dp, EmeraldArmed.copy(alpha = 0.35f)) else null
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = stringResource(tab.labelRes),
                                tint = tint,
                                modifier = Modifier.size(21.dp)
                            )
                            if (badgeDotColor != null) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(7.dp)
                                        .background(badgeDotColor, CircleShape)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(tab.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) TextPrimary else TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
