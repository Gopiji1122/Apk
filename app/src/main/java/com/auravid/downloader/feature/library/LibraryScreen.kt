package com.auravid.downloader.feature.library

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.auravid.downloader.AuraApplication
import com.auravid.downloader.core.common.FormatUtils
import com.auravid.downloader.domain.model.DownloadStatus
import com.auravid.downloader.domain.model.MediaCategory
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    app: AuraApplication,
    onPlayUri: (String, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val allTasks by app.database.downloadTaskDao().observeAll().collectAsState(initial = emptyList())
    val completed = allTasks.filter { it.status == DownloadStatus.COMPLETE }

    var tab by remember { mutableStateOf("VIDEOS") }
    var searchQuery by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }

    val filtered = completed.filter { item ->
        val matchesTab = when (tab) {
            "VIDEOS" -> item.category == MediaCategory.VIDEO || item.category == MediaCategory.STREAM_HLS || item.category == MediaCategory.STREAM_DASH
            "AUDIO" -> item.category == MediaCategory.AUDIO
            "FAVORITES" -> item.isFavorite
            else -> true
        }
        val matchesSearch = searchQuery.isBlank() || item.title.contains(searchQuery, ignoreCase = true)
        matchesTab && matchesSearch
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Library", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search local media") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("VIDEOS" to "Videos", "AUDIO" to "Audio", "FAVORITES" to "Favorites").forEach { (k, label) ->
                FilterChip(selected = tab == k, onClick = { tab = k }, label = { Text(label) })
            }
        }

        feedback?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        if (filtered.isEmpty()) {
            Text(
                "No local media items match this filter yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 20.dp)
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.id }) { item ->
                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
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
                            Row {
                                IconButton(onClick = {
                                    scope.launch {
                                        app.database.downloadTaskDao().setFavorite(item.id, !item.isFavorite)
                                    }
                                }) {
                                    Icon(
                                        if (item.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        contentDescription = "Favorite"
                                    )
                                }
                                if (item.category == MediaCategory.VIDEO && item.destinationUri != null) {
                                    IconButton(onClick = {
                                        scope.launch {
                                            feedback = "Extracting audio track via Media3 Transformer..."
                                            runCatching {
                                                app.localMediaProvider.extractAudioFromLocalVideo(
                                                    sourceUri = Uri.parse(item.destinationUri),
                                                    outputBaseName = item.title.substringBeforeLast('.')
                                                )
                                            }.onSuccess {
                                                feedback = "Saved extracted audio (M4A) to Music/AuraVidDownloader."
                                            }.onFailure { err ->
                                                feedback = "Audio extraction failed: ${err.message}"
                                            }
                                        }
                                    }) {
                                        Icon(Icons.Default.Audiotrack, contentDescription = "Extract Audio")
                                    }
                                }
                                item.destinationUri?.let { uri ->
                                    IconButton(onClick = { onPlayUri(uri, item.title) }) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = "Play")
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
