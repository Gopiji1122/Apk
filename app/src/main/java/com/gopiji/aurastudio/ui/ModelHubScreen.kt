package com.gopiji.aurastudio.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gopiji.aurastudio.data.CatalogModel
import com.gopiji.aurastudio.data.ModelCategory
import com.gopiji.aurastudio.data.StudioStorage
import com.gopiji.aurastudio.engine.OnnxStudioEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ModelHubScreen(storage: StudioStorage) {
    val scope = rememberCoroutineScope()
    var refreshTick by remember { mutableIntStateOf(0) }
    var downloadingId by remember { mutableStateOf<String?>(null) }
    var cancelDownload by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var statusMsg by remember { mutableStateOf("Download ONNX packs or import your own .onnx models from storage.") }
    var importTargetCat by remember { mutableStateOf(ModelCategory.BG_REMOVER) }
    var threads by remember { mutableIntStateOf(storage.threadCount) }

    val ram = remember(refreshTick) { storage.getRamSnapshot() }
    val storageMb = remember(refreshTick) { storage.totalModelStorageMb() }
    val activeLoaded = remember(refreshTick) { OnnxStudioEngine.activeModelName() }
    val recentExports = remember(refreshTick) { storage.listRecentExports() }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                try {
                    val saved = withContext(Dispatchers.IO) { storage.importOnnxModel(uri, importTargetCat) }
                    statusMsg = "Imported ${saved.name} into ${importTargetCat.label}"
                    refreshTick++
                } catch (e: Exception) {
                    statusMsg = "Import failed: ${e.message}"
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Engine RAM & Threads", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { OnnxStudioEngine.unloadActive(); refreshTick++ }) {
                            Text("Free RAM", fontSize = 12.sp)
                        }
                    }
                    Text("RAM: ${ram.usedMb} MB / ${ram.totalMb} MB (${ram.availableMb} MB free)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Active ONNX: $activeLoaded • Disk: $storageMb MB", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("CPU Threads: $threads (4 recommended for cool operation)", fontSize = 12.sp)
                    Slider(
                        value = threads.toFloat(),
                        onValueChange = { threads = it.toInt(); storage.threadCount = threads },
                        valueRange = 2f..6f,
                        steps = 3
                    )
                    Text(statusMsg, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Import Local .ONNX Model", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(ModelCategory.entries) { cat ->
                            FilterChip(selected = importTargetCat == cat, onClick = { importTargetCat = cat }, label = { Text(cat.label, fontSize = 11.sp) })
                        }
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import into ${importTargetCat.label}", fontSize = 12.sp)
                    }
                }
            }
        }

        item { Text("Curated Offline ONNX Packs", fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }

        items(StudioStorage.curatedCatalog, key = { it.id }) { model: CatalogModel ->
            val file = File(storage.modelDir(model.category), model.fileName)
            val isInstalled = remember(refreshTick) { file.exists() && file.length() > 1024 }
            val isThisDownloading = downloadingId == model.id

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(model.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("${model.category.label} • ${model.sizeLabel}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (isInstalled) {
                            IconButton(onClick = {
                                if (OnnxStudioEngine.activeModelName() == model.fileName) OnnxStudioEngine.unloadActive()
                                file.delete()
                                refreshTick++
                            }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFEF5350))
                            }
                        } else if (!isThisDownloading) {
                            Button(
                                enabled = downloadingId == null,
                                onClick = {
                                    downloadingId = model.id; cancelDownload = false; progress = 0f
                                    scope.launch {
                                        try {
                                            withContext(Dispatchers.IO) {
                                                storage.downloadModel(model, { cancelDownload }) { p, msg ->
                                                    progress = p; statusMsg = "${model.name}: $msg"
                                                }
                                            }
                                            statusMsg = "Downloaded ${model.name}!"
                                        } catch (e: Exception) {
                                            statusMsg = "Download stopped: ${e.message}"
                                        } finally {
                                            downloadingId = null; refreshTick++
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Get", fontSize = 12.sp)
                            }
                        }
                    }
                    Text(model.description, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (isThisDownloading) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = { cancelDownload = true }) { Text("Cancel Download", color = Color(0xFFEF5350), fontSize = 12.sp) }
                    }
                }
            }
        }

        if (recentExports.isNotEmpty()) {
            item { Text("Recent Studio Exports (${recentExports.size})", fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
            items(recentExports, key = { it.absolutePath }) { f ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(f.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${(f.length() / 1024L).coerceAtLeast(1L)} KB", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = {
                            val mime = when {
                                f.name.endsWith(".png", true) -> "image/png"
                                f.name.endsWith(".wav", true) -> "audio/wav"
                                else -> "text/plain"
                            }
                            storage.shareFile(f, mime)
                        }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Share, contentDescription = "Share", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { f.delete(); refreshTick++ }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFEF5350), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
