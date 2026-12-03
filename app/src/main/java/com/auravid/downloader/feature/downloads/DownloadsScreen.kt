package com.auravid.downloader.feature.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.auravid.downloader.AuraApplication
import com.auravid.downloader.core.common.FormatUtils
import com.auravid.downloader.domain.model.DownloadStatus

@Composable
fun DownloadsScreen(
    app: AuraApplication,
    onPlayUri: (String, String) -> Unit
) {
    val tasks by app.database.downloadTaskDao().observeAll().collectAsState(initial = emptyList())
    var selectedFilter by remember { mutableStateOf("ALL") }

    val filtered = when (selectedFilter) {
        "ACTIVE" -> tasks.filter { it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.PAUSED }
        "COMPLETE" -> tasks.filter { it.status == DownloadStatus.COMPLETE }
        "FAILED" -> tasks.filter { it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELLED }
        else -> tasks
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Downloads", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        // Bulk Controls: Pause All, Resume All, Cancel All
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = { app.downloadQueueManager.pauseAll() }, modifier = Modifier.weight(1f)) {
                Text("Pause All", maxLines = 1)
            }
            OutlinedButton(onClick = { app.downloadQueueManager.resumeAll() }, modifier = Modifier.weight(1f)) {
                Text("Resume All", maxLines = 1)
            }
            OutlinedButton(onClick = { app.downloadQueueManager.cancelAll() }, modifier = Modifier.weight(1f)) {
                Text("Cancel All", maxLines = 1)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("ALL" to "All", "ACTIVE" to "Active", "COMPLETE" to "Done", "FAILED" to "Failed").forEach { (key, label) ->
                FilterChip(selected = selectedFilter == key, onClick = { selectedFilter = key }, label = { Text(label) })
            }
        }

        if (filtered.isEmpty()) {
            Text(
                "No downloads in this category.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 24.dp)
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { task ->
                    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(task.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val metaLine = listOfNotNull(task.artist, task.writer?.let { "Writer: $it" }).joinToString(" • ")
                                    if (metaLine.isNotBlank()) {
                                        Text(metaLine, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                    val sizeLabel = if (task.expectedSizeBytes != null) {
                                        "${FormatUtils.formatBytes(task.bytesReceived)} / ${FormatUtils.formatBytes(task.expectedSizeBytes)}"
                                    } else FormatUtils.formatBytes(task.bytesReceived)
                                    val eta = if (task.status == DownloadStatus.RUNNING && task.expectedSizeBytes != null) {
                                        " • ETA ${FormatUtils.formatEta(task.expectedSizeBytes - task.bytesReceived, task.speedBytesPerSec)}"
                                    } else ""
                                    Text(
                                        "${task.status.name} • $sizeLabel$eta",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Row {
                                    when (task.status) {
                                        DownloadStatus.RUNNING, DownloadStatus.QUEUED -> {
                                            IconButton(onClick = { app.downloadQueueManager.pause(task.id) }) {
                                                Icon(Icons.Default.Pause, contentDescription = "Pause")
                                            }
                                            IconButton(onClick = { app.downloadQueueManager.cancel(task.id) }) {
                                                Icon(Icons.Default.Close, contentDescription = "Cancel")
                                            }
                                        }
                                        DownloadStatus.PAUSED, DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                                            IconButton(onClick = { app.downloadQueueManager.resume(task.id) }) {
                                                Icon(Icons.Default.Refresh, contentDescription = "Resume")
                                            }
                                            IconButton(onClick = { app.downloadQueueManager.deleteRecord(task.id) }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete")
                                            }
                                        }
                                        DownloadStatus.COMPLETE -> {
                                            task.destinationUri?.let { uri ->
                                                IconButton(onClick = { onPlayUri(uri, task.title) }) {
                                                    Icon(Icons.Default.PlayArrow, contentDescription = "Play")
                                                }
                                            }
                                            IconButton(onClick = { app.downloadQueueManager.deleteRecord(task.id) }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete")
                                            }
                                        }
                                    }
                                }
                            }

                            if (task.status == DownloadStatus.RUNNING) {
                                val pct = task.expectedSizeBytes?.takeIf { it > 0 }?.let {
                                    (task.bytesReceived.toFloat() / it.toFloat()).coerceIn(0f, 1f)
                                }
                                if (pct != null) {
                                    LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }

                            task.errorMessage?.let { err ->
                                Text(err, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}
