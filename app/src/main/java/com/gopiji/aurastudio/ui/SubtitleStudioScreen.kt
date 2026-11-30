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
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gopiji.aurastudio.data.StudioStorage
import com.gopiji.aurastudio.engine.AudioSubtitleEngine
import com.gopiji.aurastudio.engine.SubtitleSegment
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
    var status by remember { mutableStateOf("Pick any Video (.mp4) or Audio (.mp3/.m4a/.wav) to generate timestamped .srt subtitles offline.") }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                working = true
                status = "Extracting audio track..."
                try {
                    val found = withContext(Dispatchers.IO) {
                        AudioSubtitleEngine.extractSpeechSegments(context, uri) { s -> status = s }
                    }
                    segments = found
                    status = "Detected ${found.size} speech timestamp block(s). Edit captions below & export .srt!"
                } catch (e: Exception) {
                    status = "Subtitle extraction error: ${e.message}"
                } finally {
                    working = false
                }
            }
        }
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
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Offline Subtitle (.SRT) Studio", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    }
                    Text(status, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    if (working) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            enabled = !working,
                            onClick = { mediaPicker.launch(arrayOf("video/*", "audio/*")) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pick Video / Audio", fontSize = 12.sp)
                        }

                        if (segments.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val out = File(storage.exportDir(), "Subtitles_${System.currentTimeMillis() % 100000}.srt")
                                        withContext(Dispatchers.IO) { AudioSubtitleEngine.exportSrtFile(segments, out) }
                                        storage.shareFile(out, "text/plain")
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Export .SRT", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        itemsIndexed(segments) { idx, seg ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "#${idx + 1} • ${AudioSubtitleEngine.formatSrtTime(seg.startMs)} → ${AudioSubtitleEngine.formatSrtTime(seg.endMs)}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
    }
}
