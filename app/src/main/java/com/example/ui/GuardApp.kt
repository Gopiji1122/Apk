package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.ui.components.BiometricLockGate
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.EmeraldArmed
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

private object GuardRoutes {
    const val HOME = "guard_home"
    const val REPORTS = "guard_reports"
    const val SETTINGS = "guard_settings"
}

private data class BottomNavItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun GuardApp(
    viewModel: GuardViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var unlockedInSession by rememberSaveable { mutableStateOf(false) }

    val shouldLock = uiState.settings.biometricLockEnabled && !unlockedInSession

    AnimatedContent(
        targetState = shouldLock,
        transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(200)) },
        label = "biometricGateTransition"
    ) { locked ->
        if (locked) {
            BiometricLockGate(
                onAuthenticated = { unlockedInSession = true }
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
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: GuardRoutes.HOME

    val navItems = remember {
        listOf(
            BottomNavItem(
                route = GuardRoutes.HOME,
                labelRes = R.string.nav_home,
                selectedIcon = Icons.Filled.Shield,
                unselectedIcon = Icons.Outlined.Shield,
                testTag = "nav_home_tab"
            ),
            BottomNavItem(
                route = GuardRoutes.REPORTS,
                labelRes = R.string.nav_reports,
                selectedIcon = Icons.Filled.History,
                unselectedIcon = Icons.Outlined.History,
                testTag = "nav_reports_tab"
            ),
            BottomNavItem(
                route = GuardRoutes.SETTINGS,
                labelRes = R.string.nav_settings,
                selectedIcon = Icons.Filled.Settings,
                unselectedIcon = Icons.Outlined.Settings,
                testTag = "nav_settings_tab"
            )
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = AmoledBlack,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            GuardBottomBar(
                items = navItems,
                currentRoute = currentRoute,
                reportsCount = uiState.reports.size,
                onNavigate = { route ->
                    if (route != currentRoute) {
                        navController.navigate(route) {
                            popUpTo(GuardRoutes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = GuardRoutes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding),
            enterTransition = { fadeIn(tween(220)) },
            exitTransition = { fadeOut(tween(180)) }
        ) {
            composable(GuardRoutes.HOME) {
                HomeScreen(
                    uiState = uiState,
                    onRefreshPermissions = viewModel::refreshPermissions,
                    onToggleWtmp = viewModel::toggleWtmp,
                    onToggleWtmpCaptureOnUnlock = viewModel::setWtmpCaptureOnUnlock,
                    onTogglePickup = viewModel::togglePickup,
                    onToggleCharger = viewModel::toggleCharger,
                    onTogglePocket = viewModel::togglePocket,
                    onCountdownChange = viewModel::setArmingCountdownSeconds,
                    onSensitivityChange = viewModel::setPickupSensitivity,
                    onDisarmAlarm = viewModel::disarmActiveAlarm
                )
            }

            composable(GuardRoutes.REPORTS) {
                ReportsScreen(
                    reports = uiState.reports,
                    onDeleteReport = viewModel::deleteReport,
                    onClearAllReports = viewModel::clearAllReports
                )
            }

            composable(GuardRoutes.SETTINGS) {
                SettingsScreen(
                    settings = uiState.settings,
                    onWrongAttemptThresholdChange = viewModel::setWrongAttemptThreshold,
                    onCaptureOnUnlockChange = viewModel::setWtmpCaptureOnUnlock,
                    onArmingCountdownChange = viewModel::setArmingCountdownSeconds,
                    onPickupSensitivityChange = viewModel::setPickupSensitivity,
                    onGracePeriodChange = viewModel::setGracePeriodSeconds,
                    onSelfieOnAlarmChange = viewModel::setSelfieOnAlarm,
                    onTorchFlashChange = viewModel::setTorchFlashOnAlarm,
                    onBiometricLockChange = viewModel::setBiometricLockEnabled,
                    onAutoCleanupLimitChange = viewModel::setAutoCleanupLimit,
                    onDeactivateAdminAndUninstall = viewModel::deactivateDeviceAdminAndUninstall
                )
            }
        }
    }
}

@Composable
private fun GuardBottomBar(
    items: List<BottomNavItem>,
    currentRoute: String,
    reportsCount: Int,
    onNavigate: (String) -> Unit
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
                .height(68.dp)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val selected = currentRoute == item.route
                val tint by animateColorAsState(
                    targetValue = if (selected) EmeraldArmed else TextMuted,
                    animationSpec = tween(220),
                    label = "navTint"
                )
                val pillBg by animateColorAsState(
                    targetValue = if (selected) EmeraldDim else SurfaceCard,
                    animationSpec = tween(220),
                    label = "navPillBg"
                )

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .padding(horizontal = 4.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onNavigate(item.route) }
                        )
                        .testTag(item.testTag),
                    color = pillBg,
                    shape = RoundedCornerShape(14.dp),
                    border = if (selected) BorderStroke(1.dp, EmeraldArmed.copy(alpha = 0.35f)) else null
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            Icon(
                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                contentDescription = stringResource(item.labelRes),
                                tint = tint,
                                modifier = Modifier.size(20.dp)
                            )
                            if (item.route == GuardRoutes.REPORTS && reportsCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(8.dp)
                                        .background(CrimsonAlert, CircleShape)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(item.labelRes),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) TextPrimary else TextMuted
                        )
                    }
                }
            }
        }
    }
}
