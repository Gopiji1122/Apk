package com.auravid.downloader.feature.status

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import com.auravid.downloader.design.InfoBanner
import com.auravid.downloader.domain.model.StatusMediaItem
import kotlinx.coroutines.launch

@Composable
fun StatusSaverScreen(
    app: AuraApplication,
    onPlayUri: (String, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by app.preferencesStore.settingsFlow.collectAsState(initial = null)

    var itemsList by remember { mutableStateOf<List<StatusMediaItem>>(emptyList()) }
    var filterType by remember { mutableStateOf("ALL") }
    var message by remember { mutableStateOf<String?>(null) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            scope.launch {
                app.preferencesStore.setStatusFolderTreeUri(treeUri.toString())
                itemsList = app.statusProvider.listFromSafTree(treeUri)
                message = "Loaded ${itemsList.size} user-selected media item(s)."
            }
        }
    }

    val manualImportPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val imported = uris.mapIndexed { idx, uri ->
                val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                StatusMediaItem(
                    uriString = uri.toString(),
                    displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "imported_status_$idx",
                    mimeType = mime,
                    isVideo = mime.startsWith("video/"),
                    lastModified = System.currentTimeMillis(),
                    sizeBytes = 0L
                )
            }
            itemsList = imported + itemsList
            message = "Imported ${imported.size} file(s) manually."
        }
    }

    LaunchedEffect(settings?.statusFolderTreeUri) {
        val savedTree = settings?.statusFolderTreeUri ?: return@LaunchedEffect
        itemsList = app.statusProvider.listFromSafTree(Uri.parse(savedTree))
    }

    val filtered = when (filterType) {
        "IMAGES" -> itemsList.filter { !it.isVideo }
        "VIDEOS" -> itemsList.filter { it.isVideo }
        else -> itemsList
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Status Saver", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        InfoBanner(
            title = "Privacy-First Local Access",
            body = "View statuses in WhatsApp first, then select the folder via Android's Storage Access Framework or manually import files. Aura Vid Downloader never accesses WhatsApp databases, messages, or contacts."
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { folderPicker.launch(null) },
                modifier = Modifier.weight(1f)
            ) {
                Text("Select Folder (SAF)")
            }
            OutlinedButton(
                onClick = { manualImportPicker.launch(arrayOf("image/*", "video/*")) },
                modifier = Modifier.weight(1f)
            ) {
                Text("Manual Import")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("ALL" to "All", "IMAGES" to "Images", "VIDEOS" to "Videos").forEach { (k, label) ->
                FilterChip(selected = filterType == k, onClick = { filterType = k }, label = { Text(label) })
            }
        }

        message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.uriString }) { item ->
                Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(12.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.displayName, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${if (item.isVideo) "Video" else "Image"} • ${FormatUtils.formatBytes(item.sizeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (item.isVideo) {
                                OutlinedButton(onClick = { onPlayUri(item.uriString, item.displayName) }) {
                                    Text("Play")
                                }
                            }
                            Button(onClick = {
                                scope.launch {
                                    runCatching {
                                        app.statusProvider.saveCopyToGallery(item)
                                    }.onSuccess {
                                        message = "Saved copy of ${item.displayName} to shared gallery."
                                    }.onFailure { err ->
                                        message = "Save failed: ${err.message}"
                                    }
                                }
                            }) {
                                Text("Save Copy")
                            }
                        }
                    }
                }
            }
        }
    }
}
