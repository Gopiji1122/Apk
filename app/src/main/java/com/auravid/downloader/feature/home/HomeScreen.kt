package com.auravid.downloader.feature.home

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.auravid.downloader.AuraApplication
import com.auravid.downloader.core.common.FormatUtils
import com.auravid.downloader.design.AuraLogoMark
import com.auravid.downloader.design.QuickSiteIconTile
import com.auravid.downloader.design.SectionHeader
import com.auravid.downloader.domain.model.AvailabilityStatus
import com.auravid.downloader.domain.model.DownloadStatus
import com.auravid.downloader.domain.model.InspectResult
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    app: AuraApplication,
    initialSharedUrl: String?,
    onSharedUrlConsumed: () -> Unit,
    onOpenBrowser: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenStatusSaver: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tasks by app.database.downloadTaskDao().observeAll().collectAsState(initial = emptyList())
    val quickSites by app.database.quickSiteDao().observeQuickSites().collectAsState(initial = emptyList())
    val settings by app.preferencesStore.settingsFlow.collectAsState(initial = null)

    var urlText by remember { mutableStateOf("") }
    var inspecting by remember { mutableStateOf(false) }
    var inspectResult by remember { mutableStateOf<InspectResult?>(null) }
    var showAllSites by remember { mutableStateOf(false) }

    // Auto-inspect any link shared from YouTube, Instagram, or other apps
    LaunchedEffect(initialSharedUrl) {
        if (!initialSharedUrl.isNullOrBlank()) {
            urlText = initialSharedUrl
            inspecting = true
            inspectResult = app.repository.inspectUrl(
                rawUrl = initialSharedUrl,
                allowHttp = settings?.allowHttpWithWarning == true
            )
            inspecting = false
            onSharedUrlConsumed()
        }
    }

    val activeTasks = tasks.filter { it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED }
    val recentCompleted = tasks.filter { it.status == DownloadStatus.COMPLETE }.take(5)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Minimal Logo-only Top Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AuraLogoMark(size = 44.dp)
                Surface(
                    onClick = onOpenSettings,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        // URL Paste & Detect Card
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        placeholder = { Text("Paste link or search on Google...") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                if (urlText.isNotBlank()) {
                                    inspecting = true
                                    scope.launch {
                                        inspectResult = app.repository.inspectUrl(
                                            rawUrl = urlText,
                                            allowHttp = settings?.allowHttpWithWarning == true
                                        )
                                        inspecting = false
                                    }
                                }
                            },
                            enabled = !inspecting && urlText.isNotBlank(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f).height(46.dp)
                        ) {
                            if (inspecting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Detect Media", fontWeight = FontWeight.SemiBold)
                            }
                        }
                        OutlinedButton(
                            onClick = { onOpenBrowser(urlText.ifBlank { "https://www.google.com" }) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(46.dp)
                        ) {
                            Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open")
                        }
                    }
                }
            }
        }

        // Icon-Only Quick Access Grid: YouTube -> WhatsApp (Status Saver only) -> Google -> YT Music -> ...
        item {
            SectionHeader(
                title = "Quick Access",
                actionLabel = if (showAllSites) "Show less" else "View all",
                onActionClick = { showAllSites = !showAllSites }
            )
            Spacer(Modifier.height(6.dp))
            val displayed = if (showAllSites) quickSites else quickSites.take(4)
            val rows = (displayed.size + 3) / 4
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                userScrollEnabled = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .height((rows * 86).coerceAtLeast(86).dp)
            ) {
                items(displayed, key = { it.id }) { site ->
                    QuickSiteIconTile(
                        siteId = site.id,
                        siteName = site.name,
                        onClick = {
                            if (site.id == "whatsapp" || site.url == "aura://status_saver") {
                                onOpenStatusSaver()
                            } else {
                                onOpenBrowser(site.url)
                            }
                        }
                    )
                }
            }
        }

        // Active Download Summary
        if (activeTasks.isNotEmpty()) {
            item {
                val primary = activeTasks.first()
                Card(
                    onClick = onOpenDownloads,
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "${activeTasks.size} Active Download(s)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(FormatUtils.formatSpeed(primary.speedBytesPerSec), style = MaterialTheme.typography.labelMedium)
                        }
                        Text(primary.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val progress = primary.expectedSizeBytes?.takeIf { it > 0 }?.let {
                            (primary.bytesReceived.toFloat() / it.toFloat()).coerceIn(0f, 1f)
                        }
                        if (progress != null) {
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }

        // Recent Downloads
        item {
            SectionHeader(title = "Recent Downloads", actionLabel = "All", onActionClick = onOpenDownloads)
        }
        if (recentCompleted.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Share any media link from another app or tap an icon above to start.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(recentCompleted, key = { it.id }) { item ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${item.mimeType} • ${FormatUtils.formatBytes(item.expectedSizeBytes ?: item.bytesReceived)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(Icons.Default.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }

    // Auto-Detected Download / Playlist Pop-up
    inspectResult?.let { res ->
        val isPlaylistPopup = res.playlistItems.isNotEmpty() || res.sourceUrl.contains("list=", ignoreCase = true)
        AlertDialog(
            onDismissRequest = { inspectResult = null },
            title = {
                Text(
                    if (isPlaylistPopup) "Playlist Detected • ${res.title}" else res.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Source: ${res.sourceDomain}", style = MaterialTheme.typography.labelMedium)
                    res.explanation?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

                    if (res.availability == AvailabilityStatus.DOWNLOADABLE && res.playlistItems.isNotEmpty()) {
                        Button(
                            onClick = {
                                scope.launch {
                                    res.playlistItems.filter { it.downloadable }.forEach { item ->
                                        app.downloadQueueManager.enqueue(
                                            url = item.url,
                                            title = item.title,
                                            mimeType = item.mimeType ?: "video/mp4",
                                            category = res.category
                                        )
                                    }
                                    inspectResult = null
                                    onOpenDownloads()
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Download All (${res.playlistItems.count { it.downloadable }} items)")
                        }
                    } else if (res.availability == AvailabilityStatus.DOWNLOADABLE && res.formats.isNotEmpty()) {
                        res.formats.take(4).forEach { fmt ->
                            Button(
                                onClick = {
                                    scope.launch {
                                        app.downloadQueueManager.enqueue(
                                            url = fmt.url,
                                            title = res.title,
                                            mimeType = fmt.mimeType,
                                            category = res.category,
                                            expectedSize = fmt.sizeBytes ?: res.expectedSizeBytes,
                                            supportsByteRanges = res.supportsByteRanges,
                                            eTag = res.eTag,
                                            lastModified = res.lastModified
                                        )
                                        inspectResult = null
                                        onOpenDownloads()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Add to Downloads • ${fmt.label}")
                            }
                        }
                    }

                    if (res.availability == AvailabilityStatus.METADATA_ONLY_YOUTUBE) {
                        if (res.playlistItems.isNotEmpty()) {
                            Text(
                                "${res.playlistItems.size} playlist track(s) loaded via official YouTube Data API.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(res.sourceUrl))) }
                                inspectResult = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Open in YouTube (Official Offline)")
                        }
                    }
                }
            },
            confirmButton = {
                if (res.availability == AvailabilityStatus.REQUIRES_HTTP_CONFIRMATION) {
                    TextButton(onClick = {
                        scope.launch { inspectResult = app.repository.inspectUrl(res.sourceUrl, allowHttp = true) }
                    }) { Text("Allow HTTP Once") }
                } else {
                    TextButton(onClick = { inspectResult = null }) { Text("Close") }
                }
            },
            dismissButton = {
                if (res.availability == AvailabilityStatus.UNSUPPORTED_OR_PROTECTED) {
                    TextButton(onClick = {
                        val target = res.sourceUrl
                        inspectResult = null
                        onOpenBrowser(target)
                    }) { Text("Open in Browser") }
                }
            }
        )
    }
}
