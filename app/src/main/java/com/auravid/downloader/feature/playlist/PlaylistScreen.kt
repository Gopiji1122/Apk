package com.auravid.downloader.feature.playlist

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import com.auravid.downloader.core.database.SavedPlaylistEntity
import com.auravid.downloader.design.InfoBanner
import com.auravid.downloader.domain.model.AvailabilityStatus
import com.auravid.downloader.domain.model.MediaCategory
import com.auravid.downloader.domain.model.PlaylistEntry
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun PlaylistScreen(
    app: AuraApplication,
    initialUrl: String,
    onNavigateDownloads: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var playlistUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var playlistTitle by remember { mutableStateOf("Playlist & Collection Inspector") }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var isMetadataOnly by remember { mutableStateOf(false) }
    val entries = remember { mutableStateListOf<PlaylistEntry>() }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(playlistTitle, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = playlistUrl,
                onValueChange = { playlistUrl = it },
                label = { Text("Playlist or collection URL") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(onClick = {
                scope.launch {
                    val res = app.repository.inspectUrl(playlistUrl)
                    playlistTitle = res.title
                    isMetadataOnly = res.availability == AvailabilityStatus.METADATA_ONLY_YOUTUBE
                    statusBanner = res.explanation
                    entries.clear()
                    entries.addAll(res.playlistItems)
                    if (res.playlistItems.isNotEmpty()) {
                        app.database.playlistDao().upsert(
                            SavedPlaylistEntity(
                                id = UUID.randomUUID().toString(),
                                title = res.title,
                                sourceUrl = res.sourceUrl,
                                itemCount = res.playlistItems.size,
                                isMetadataOnly = isMetadataOnly
                            )
                        )
                    }
                }
            }) {
                Text("Load")
            }
        }

        statusBanner?.let { msg ->
            InfoBanner(
                title = if (isMetadataOnly) "YouTube Metadata Mode (Official API)" else "Collection Inspection",
                body = msg
            )
        }

        if (entries.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (!isMetadataOnly) {
                    Button(
                        onClick = {
                            scope.launch {
                                entries.filter { it.selected && it.downloadable }.forEach { entry ->
                                    app.downloadQueueManager.enqueue(
                                        url = entry.url,
                                        title = entry.title,
                                        mimeType = entry.mimeType ?: "video/mp4",
                                        category = MediaCategory.VIDEO
                                    )
                                }
                                onNavigateDownloads()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Queue Selected (${entries.count { it.selected && it.downloadable }})")
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(playlistUrl)))
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Open Playlist in YouTube")
                    }
                }
            }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(entries) { idx, item ->
                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(12.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            if (item.downloadable) {
                                Checkbox(
                                    checked = item.selected,
                                    onCheckedChange = { checked ->
                                        entries[idx] = item.copy(selected = checked)
                                    }
                                )
                            }
                            Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                                Text(item.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    if (item.downloadable) (item.mimeType ?: "Direct Media") else "Metadata only • Open in YouTube",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!item.downloadable) {
                                OutlinedButton(onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url))) }
                                }) {
                                    Text("Open")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
