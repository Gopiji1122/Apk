package com.gopiji.aurastudio.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gopiji.aurastudio.data.StudioStorage
import com.gopiji.aurastudio.engine.AudioSubtitleEngine
import com.gopiji.aurastudio.engine.SubtitleSegment
import com.gopiji.aurastudio.service.StudioJobService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SubtitleStudioScreen(storage: StudioStorage) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var segments by remember { mutableStateOf(listOf<SubtitleSegment>()) }
    var working by remember { mutableStateOf(false) }
    var sensitivity by remember { mutableFloatStateOf(550f) }
    var showAlignDialog by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Pick any Video (.mp4) or Audio (.mp3/.m4a/.wav) to extract speech timestamps offline.") }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                working = true
                status = "Extracting offline audio track..."
                StudioJobService.update(context, "Aura Studio", "Detecting speech timestamps...")
                try {
                    val found = withContext(Dispatchers.IO) {
                        AudioSubtitleEngine.extractSpeechSegments(context, uri, sensitivity.toInt()) { s -> status = s }
                    }
                    segments = found
                    status = "Detected ${found.size} speech block(s). Paste script to Auto-Align or edit below!"
                } catch (e: Exception) {
                    status = "Subtitle error: ${e.message}"
                } finally {
                    StudioJobService.stop(context)
                    working = false
                }
            }
        }
    }

    if (showAlignDialog) {
        var rawScript by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAlignDialog = false },
            title = { Text("Auto-Align Video Script") },
            text = {
                OutlinedTextField(
                    value = rawScript,
                    onValueChange = { rawScript = it },
                    label = { Text("Paste script (1 sentence per line)") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(enabled = rawScript.isNotBlank(), onClick = {
                    segments = AudioSubtitleEngine.autoAlignScript(segments, rawScript)
                    showAlignDialog = false
                    status = "Auto-aligned script onto ${segments.size} timestamp blocks!"
                }) { Text("Align Now") }
            },
            dismissButton = { TextButton(onClick = { showAlignDialog = false }) { Text("Cancel") } }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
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
                        Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Offline Subtitle (.SRT / .VTT) Studio", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }
                    Text(status, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    Text("Speech Detection Threshold: ${sensitivity.toInt()} (Lower = quiet room)", fontSize = 11.sp)
                    Slider(value = sensitivity, onValueChange = { sensitivity = it }, valueRange = 200f..1400f)

                    if (working) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            enabled = !working,
                            onClick = { mediaPicker.launch(arrayOf("video/*", "audio/*")) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Pick Media", fontSize = 12.sp)
                        }

                        if (segments.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { showAlignDialog = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Auto-Align", fontSize = 12.sp)
                            }
                        }
                    }

                    if (segments.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val out = File(storage.exportDir(), "Subtitles_${System.currentTimeMillis() % 100000}.srt")
                                        val msg = withContext(Dispatchers.IO) {
                                            out.writeText(AudioSubtitleEngine.toSrtText(segments))
                                            storage.saveFileToDownloads(out, "text/plain")
                                        }
                                        status = msg
                                        storage.shareFile(out, "text/plain")
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Export .SRT", fontSize = 12.sp)
                            }

                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val out = File(storage.exportDir(), "Subtitles_${System.currentTimeMillis() % 100000}.vtt")
                                        val msg = withContext(Dispatchers.IO) {
                                            out.writeText(AudioSubtitleEngine.toVttText(segments))
                                            storage.saveFileToDownloads(out, "text/vtt")
                                        }
                                        status = msg
                                        storage.shareFile(out, "text/vtt")
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Export .VTT", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        itemsIndexed(segments, key = { _, s -> s.id }) { idx, seg ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "#${idx + 1} • ${AudioSubtitleEngine.formatSrtTime(seg.startMs)} → ${AudioSubtitleEngine.formatSrtTime(seg.endMs)}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                segments = segments.mapIndexed { i, it ->
                                    if (i == idx) it.copy(endMs = it.endMs + 300L) else it
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) { Text("+0.3s", fontSize = 11.sp) }
                        IconButton(
                            onClick = { segments = segments.filterIndexed { i, _ -> i != idx } },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFEF5350), modifier = Modifier.size(16.dp))
                        }
                    }
                    OutlinedTextField(
                        value = seg.text,
                        onValueChange = { updated ->
                            segments = segments.mapIndexed { i, item -> if (i == idx) item.copy(text = updated) else item }
                        },
                        singleLine = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (segments.isNotEmpty()) {
            item {
                OutlinedButton(
                    onClick = {
                        val lastEnd = segments.last().endMs
                        segments = segments + SubtitleSegment(startMs = lastEnd + 200L, endMs = lastEnd + 2200L, text = "New caption")
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Add Subtitle Line")
                }
            }
        }
    }
}
