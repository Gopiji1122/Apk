package com.example.ui.components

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.security.PermissionChecklistState
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.EmeraldArmed
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun PermissionChecklistCard(
    permissions: PermissionChecklistState,
    onRequestCamera: () -> Unit,
    onRequestDeviceAdmin: () -> Unit,
    onRequestUsageAccess: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by rememberSaveable { mutableStateOf(!permissions.allGranted) }

    val badgeColor by animateColorAsState(
        targetValue = if (permissions.allGranted) EmeraldArmed else AmberWarning,
        label = "permBadgeColor"
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("permission_checklist_card"),
        color = SurfaceCard,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, if (permissions.allGranted) EmeraldArmed.copy(alpha = 0.25f) else BorderSubtle)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("permission_checklist_header"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.permissions_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (permissions.allGranted) {
                            stringResource(R.string.permissions_all_ready)
                        } else {
                            "${permissions.grantedCount} of ${permissions.totalCount} configured"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                Surface(
                    color = if (permissions.allGranted) EmeraldDim else SurfaceElevated,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = "${permissions.grantedCount}/${permissions.totalCount}",
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse permissions" else "Expand permissions",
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
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                ) {
                    HorizontalDivider(color = BorderSubtle)
                    Spacer(modifier = Modifier.height(10.dp))

                    PermissionItemRow(
                        icon = Icons.Outlined.CameraAlt,
                        title = stringResource(R.string.perm_camera),
                        description = stringResource(R.string.perm_camera_desc),
                        granted = permissions.cameraGranted,
                        testTag = "perm_camera_btn",
                        onGrantClick = onRequestCamera
                    )
                    PermissionItemRow(
                        icon = Icons.Outlined.AdminPanelSettings,
                        title = stringResource(R.string.perm_admin),
                        description = stringResource(R.string.perm_admin_desc),
                        granted = permissions.deviceAdminGranted,
                        testTag = "perm_admin_btn",
                        onGrantClick = onRequestDeviceAdmin
                    )
                    PermissionItemRow(
                        icon = Icons.Outlined.DataUsage,
                        title = stringResource(R.string.perm_usage),
                        description = stringResource(R.string.perm_usage_desc),
                        granted = permissions.usageAccessGranted,
                        testTag = "perm_usage_btn",
                        onGrantClick = onRequestUsageAccess
                    )
                    PermissionItemRow(
                        icon = Icons.Outlined.NotificationsActive,
                        title = stringResource(R.string.perm_notifications),
                        description = stringResource(R.string.perm_notifications_desc),
                        granted = permissions.notificationsGranted,
                        testTag = "perm_notifications_btn",
                        onGrantClick = onRequestNotifications
                    )
                    PermissionItemRow(
                        icon = Icons.Outlined.BatteryChargingFull,
                        title = stringResource(R.string.perm_battery),
                        description = stringResource(R.string.perm_battery_desc),
                        granted = permissions.batteryOptimizationIgnored,
                        testTag = "perm_battery_btn",
                        onGrantClick = onRequestBatteryOptimization
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionItemRow(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    testTag: String,
    onGrantClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (granted) EmeraldArmed else TextSecondary,
            modifier = Modifier.size(20.dp)
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        if (granted) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = stringResource(R.string.action_granted),
                    tint = EmeraldArmed,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.action_granted),
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldArmed
                )
            }
        } else {
            OutlinedButton(
                onClick = onGrantClick,
                modifier = Modifier
                    .height(34.dp)
                    .testTag(testTag),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, EmeraldArmed.copy(alpha = 0.5f)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = EmeraldArmed
                )
            ) {
                Text(
                    text = stringResource(R.string.action_grant),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}
