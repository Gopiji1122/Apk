package com.gopiji.aurastudio.ui

import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gopiji.aurastudio.data.ModelCategory
import com.gopiji.aurastudio.data.StudioStorage
import java.io.File
import java.util.Locale

@Composable
fun VoiceStudioScreen(storage: StudioStorage) {
    val context = LocalContext.current
    var script by remember { mutableStateOf("Namaste! Welcome to Aura Studio. This voiceover was generated 100% offline on your phone.") }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var pitch by remember { mutableFloatStateOf(1.0f) }
    var selectedLang by remember { mutableStateOf("hi-IN") }
    var isSpeaking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Ready • Offline Voice Engine") }
    var lastExportedWav by remember { mutableStateOf<File?>(null) }
    val onnxVoices = remember { storage.listModels(ModelCategory.VOICE_TTS) }

    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { initStatus ->
            if (initStatus == TextToSpeech.SUCCESS) {
                engine?.language = Locale("hi", "IN")
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { isSpeaking = true }
                    override fun onDone(utteranceId: String?) {
                        isSpeaking = false
                        if (utteranceId == "export_wav") {
                            status = "Saved voiceover WAV successfully!"
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        isSpeaking = false
                        status = "Voice synthesis error."
                    }
                })
                ttsReady = true
            }
        }
        engine
    }

    DisposableEffect(Unit) {
        onDispose { tts.stop(); tts.shutdown() }
    }

    fun applyTtsConfig() {
        val loc = when (selectedLang) {
            "hi-IN" -> Locale("hi", "IN")
            "en-IN" -> Locale("en", "IN")
            "en-US" -> Locale.US
            else -> Locale.UK
        }
        tts.language = loc
        tts.setSpeechRate(speed)
        tts.setPitch(pitch)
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
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Offline Voiceover Studio", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    }
                    Text(
                        text = if (onnxVoices.isEmpty()) status else "$status • ${onnxVoices.size} ONNX voice pack(s) stored",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("hi-IN" to "Hindi", "en-IN" to "Indian Eng", "en-US" to "US Eng", "en-GB" to "UK Eng")) { (code, lbl) ->
                            FilterChip(
                                selected = selectedLang == code,
                                onClick = { selectedLang = code },
                                label = { Text(lbl, fontSize = 12.sp) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = script,
                        onValueChange = { script = it },
                        label = { Text("Voiceover Script (Hindi / Hinglish / English)") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Speed: ${String.format(Locale.US, "%.2fx", speed)}", fontSize = 12.sp)
                    Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.6f..1.6f)

                    Text("Pitch: ${String.format(Locale.US, "%.2f", pitch)}", fontSize = 12.sp)
                    Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.7f..1.4f)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            enabled = ttsReady && script.isNotBlank(),
                            onClick = {
                                if (isSpeaking) {
                                    tts.stop()
                                    isSpeaking = false
                                } else {
                                    applyTtsConfig()
                                    tts.speak(script, TextToSpeech.QUEUE_FLUSH, null, "preview_tts")
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(if (isSpeaking) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isSpeaking) "Stop" else "Preview")
                        }

                        OutlinedButton(
                            enabled = ttsReady && script.isNotBlank(),
                            onClick = {
                                applyTtsConfig()
                                val out = File(storage.exportDir(), "Voiceover_${System.currentTimeMillis() % 100000}.wav")
                                val params = Bundle()
                                tts.synthesizeToFile(script, params, out, "export_wav")
                                lastExportedWav = out
                                status = "Exporting ${out.name}..."
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Export WAV")
                        }
                    }

                    if (lastExportedWav != null && lastExportedWav!!.exists()) {
                        OutlinedButton(
                            onClick = { storage.shareFile(lastExportedWav!!, "audio/wav") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share ${lastExportedWav!!.name}")
                        }
                    }
                }
            }
        }
    }
}
