package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.SecurityEventType
import com.example.data.SecurityReportEntity
import com.example.security.AppUsageTracker
import com.example.ui.theme.AmberDim
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonDim
import com.example.ui.theme.CyanDim
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldArmed
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.SurfaceCard
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ReportFilter(val label: String) {
    ALL("All"),
    WRONG_PIN("Wrong PIN"),
    FINGERPRINT("Fingerprint"),
    ALARMS("Alarms"),
    UNLOCKED("Unlocked");

    fun matches(eventType: SecurityEventType): Boolean = when (this) {
        ALL -> true
        WRONG_PIN -> eventType == SecurityEventType.FAILED_PIN
        FINGERPRINT -> eventType == SecurityEventType.FAILED_FINGERPRINT
        ALARMS -> eventType.isAlarmEvent
        UNLOCKED -> eventType == SecurityEventType.UNLOCKED
    }
}

@Composable
fun ReportsScreen(
    reports: List<SecurityReportEntity>,
    onDeleteReport: (Long) -> Unit,
    onClearAllReports: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedFilter by rememberSaveable { mutableStateOf(ReportFilter.ALL) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var inspectedPhotoPath by remember { mutableStateOf<String?>(null) }

    val filteredReports = remember(reports, selectedFilter) {
        reports.filter { selectedFilter.matches(it.parsedEventType()) }
    }

    val dateFormatter = remember {
        SimpleDateFormat("MMM dd, yyyy • HH:mm:ss", Locale.getDefault())
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("reports_screen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = stringResource(R.string.reports_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Text(
                    text = "${reports.size} private local record${if (reports.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }

            if (reports.isNotEmpty()) {
                OutlinedButton(
                    onClick = { showClearConfirm = true },
                    modifier = Modifier.testTag("reports_clear_all_button"),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CrimsonAlert),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.reports_clear_all),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // Filter Chips Bar (All, Wrong PIN, Fingerprint, Alarms, Unlocked)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag("reports_filter_row"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReportFilter.entries.forEach { filter ->
                val isSelected = selectedFilter == filter
                val count = remember(reports, filter) {
                    reports.count { filter.matches(it.parsedEventType()) }
                }
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) EmeraldDim else SurfaceCard,
                    label = "filterBg"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (isSelected) EmeraldArmed.copy(alpha = 0.6f) else BorderSubtle,
                    label = "filterBorder"
                )
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) EmeraldArmed else TextSecondary,
                    label = "filterText"
                )

                Surface(
                    modifier = Modifier
                        .clickable { selectedFilter = filter }
                        .testTag("report_filter_${filter.name.lowercase()}"),
                    color = bgColor,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = textColor
                        )
                        if (count > 0) {
                            Text(
                                text = "$count",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) EmeraldArmed else TextMuted
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (reports.isEmpty()) {
            EmptyVaultState(
                isFiltered = false,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp)
                    .padding(32.dp)
            )
        } else if (filteredReports.isEmpty()) {
            EmptyVaultState(
                isFiltered = true,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp)
                    .padding(32.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("reports_timeline_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(
                    items = filteredReports,
                    key = { it.id }
                ) { report ->
                    ReportTimelineCard(
                        report = report,
                        formattedTimestamp = dateFormatter.format(Date(report.timestamp)),
                        onInspectPhoto = { path -> inspectedPhotoPath = path },
                        onDelete = { onDeleteReport(report.id) },
                        modifier = Modifier.widthIn(max = 640.dp)
                    )
                }
                item { Spacer(modifier = Modifier.height(14.dp)) }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = SurfaceCard,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text(stringResource(R.string.reports_clear_confirm_title)) },
            text = { Text(stringResource(R.string.reports_clear_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAllReports()
                    },
                    modifier = Modifier.testTag("confirm_clear_all_reports")
                ) {
                    Text("Delete All", color = CrimsonAlert)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    inspectedPhotoPath?.let { path ->
        FullScreenPhotoDialog(
            photoPath = path,
            onDismiss = { inspectedPhotoPath = null }
        )
    }
}

@Composable
private fun ReportTimelineCard(
    report: SecurityReportEntity,
    formattedTimestamp: String,
    onInspectPhoto: (String) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val eventType = report.parsedEventType()
    val openedPackages = remember(report.openedAppsDelimited) { report.openedAppPackages() }
    val resolvedApps = remember(openedPackages) {
        openedPackages.map { pkg -> AppUsageTracker.resolveAppLabel(context, pkg) }
    }
    var appsExpanded by rememberSaveable(report.id) { mutableStateOf(false) }

    val (badgeFg, badgeBg) = when (eventType) {
        SecurityEventType.FAILED_PIN -> CrimsonAlert to CrimsonDim
        SecurityEventType.FAILED_FINGERPRINT -> CyanInfo to CyanDim
        SecurityEventType.UNLOCKED -> EmeraldArmed to EmeraldDim
        SecurityEventType.PICKUP -> AmberWarning to AmberDim
        SecurityEventType.CHARGER -> CrimsonAlert to CrimsonDim
        SecurityEventType.POCKET -> AmberWarning to AmberDim
    }

    val photoFile = remember(report.photoPath) {
        report.photoPath?.let { File(it) }?.takeIf { it.exists() }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("report_card_${report.id}"),
        color = SurfaceCard,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, BorderSubtle)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated)
                        .then(
                            if (photoFile != null) {
                                Modifier.clickable { onInspectPhoto(photoFile.absolutePath) }
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (photoFile != null) {
                        AsyncImage(
                            model = photoFile,
                            contentDescription = "Captured intruder photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.HideImage,
                            contentDescription = stringResource(R.string.reports_no_photo),
                            tint = TextMuted,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Surface(
                        color = badgeBg,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = eventType.badgeLabel.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeFg,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(5.dp))

                    Text(
                        text = formattedTimestamp,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (report.detailSummary.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = report.detailSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_report_${report.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Delete security report",
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (resolvedApps.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = BorderSubtle)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { appsExpanded = !appsExpanded }
                        .padding(top = 10.dp, bottom = 4.dp)
                        .testTag("expand_apps_${report.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Apps,
                            contentDescription = null,
                            tint = EmeraldArmed,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.reports_apps_opened, resolvedApps.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary
                        )
                    }
                    Icon(
                        imageVector = if (appsExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (appsExpanded) "Collapse opened apps" else "Expand opened apps",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(
                    visible = appsExpanded,
                    enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                    exit = shrinkVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        resolvedApps.forEachIndexed { index, appInfo ->
                            Surface(
                                color = SurfaceElevated,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${index + 1}. ${appInfo.label}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = appInfo.packageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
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
}

@Composable
private fun EmptyVaultState(
    isFiltered: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(if (isFiltered) SurfaceElevated else EmeraldDim, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isFiltered) Icons.Outlined.FilterList else Icons.Outlined.VerifiedUser,
                contentDescription = null,
                tint = if (isFiltered) TextSecondary else EmeraldArmed,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = stringResource(
                if (isFiltered) R.string.reports_filter_empty_title else R.string.reports_empty_title
            ),
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(
                if (isFiltered) R.string.reports_filter_empty_subtitle else R.string.reports_empty_subtitle
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun FullScreenPhotoDialog(
    photoPath: String,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            color = AmoledBlack,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "PRIVATE INTRUDER CAPTURE",
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldArmed
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close photo preview",
                            tint = TextPrimary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                AsyncImage(
                    model = File(photoPath),
                    contentDescription = "Full size intruder photo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceCard)
                )
            }
        }
    }
}
