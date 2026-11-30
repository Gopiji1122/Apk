package com.gopiji.aurastudio.ui

import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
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
import com.gopiji.aurastudio.data.StudioStorage
import com.gopiji.aurastudio.engine.AudioSubtitleEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

@Composable
fun VoiceStudioScreen(storage: StudioStorage) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var script by remember { mutableStateOf("Namaste! Welcome to Aura Studio. This clean studio voiceover was created 100% offline.") }
    var speed by remember { mutableFloatStateOf(1.0f) }
    var pitch by remember { mutableFloatStateOf(1.0f) }
    var selectedLang by remember { mutableStateOf("hi-IN") }
    var availableVoices by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var selectedVoiceName by remember { mutableStateOf<String?>(null) }

    var isSpeaking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Ready • Offline Voice Engine") }
    var lastExportedWav by remember { mutableStateOf<File?>(null) }
    var noiseGateStrength by remember { mutableFloatStateOf(0.55f) }
    var cleanStatus by remember { mutableStateOf("Pick any .wav recording or exported voiceover to strip background fan/AC hum offline.") }
    var cleanedWav by remember { mutableStateOf<File?>(null) }

    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { initStatus ->
            if (initStatus == TextToSpeech.SUCCESS) {
                engine?.language = Locale("hi", "IN")
                val voices = try {
                    engine?.voices?.filter { !it.isNetworkConnectionRequired }?.sortedBy { it.name } ?: emptyList()
                } catch (_: Exception) { emptyList() }
                availableVoices = voices
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) { isSpeaking = true }
                    override fun onDone(utteranceId: String?) {
                        isSpeaking = false
                        if (utteranceId == "export_wav" && lastExportedWav != null) {
                            val savedMsg = storage.saveFileToDownloads(lastExportedWav!!, "audio/wav")
                            status = savedMsg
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

    val wavPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                cleanStatus = "Cleaning background noise..."
                try {
                    val tmpIn = File(context.cacheDir, "in_clean.wav")
                    val out = File(storage.exportDir(), "Cleaned_${System.currentTimeMillis() % 100000}.wav")
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { inp ->
                            FileOutputStream(tmpIn).use { inp.copyTo(it) }
                        }
                        AudioSubtitleEngine.cleanWavNoise(tmpIn, out, noiseGateStrength)
                        tmpIn.delete()
                    }
                    val dlMsg = withContext(Dispatchers.IO) { storage.saveFileToDownloads(out, "audio/wav") }
                    cleanedWav = out
                    cleanStatus = "Noise cleaned & normalized! $dlMsg"
                } catch (e: Exception) {
                    cleanStatus = "Cleaner error (use 16-bit PCM .wav): ${e.message}"
                }
            }
        }
    }

    fun applyTtsConfig() {
        val loc = when (selectedLang) {
            "hi-IN" -> Locale("hi", "IN")
            "en-IN" -> Locale("en", "IN")
            "en-US" -> Locale.US
            else -> Locale.UK
        }
        tts.language = loc
        val chosen = availableVoices.find { it.name == selectedVoiceName }
        if (chosen != null) tts.voice = chosen
        tts.setSpeechRate(speed)
        tts.setPitch(pitch)
    }

    val filteredVoices = remember(availableVoices, selectedLang) {
        val prefix = selectedLang.substringBefore("-")
        availableVoices.filter { it.locale.language.equals(prefix, ignoreCase = true) }.take(8)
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
                    Text(status, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("hi-IN" to "Hindi", "en-IN" to "Indian Eng", "en-US" to "US Eng", "en-GB" to "UK Eng")) { (code, lbl) ->
                            FilterChip(
                                selected = selectedLang == code,
                                onClick = { selectedLang = code; selectedVoiceName = null },
                                label = { Text(lbl, fontSize = 12.sp) }
                            )
                        }
                    }

                    if (filteredVoices.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(filteredVoices) { v ->
                                val shortName = v.name.substringAfterLast("-").take(14)
                                FilterChip(
                                    selected = selectedVoiceName == v.name,
                                    onClick = { selectedVoiceName = v.name },
                                    label = { Text("Voice $shortName", fontSize = 11.sp) }
                                )
                            }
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

                    Text("Speed: ${String.format(Locale.US, "%.2fx", speed)} • Pitch: ${String.format(Locale.US, "%.2f", pitch)}", fontSize = 12.sp)
                    Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.6f..1.6f)
                    Slider(value = pitch, onValueChange = { pitch = it }, valueRange = 0.7f..1.4f)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            enabled = ttsReady && script.isNotBlank(),
                            onClick = {
                                if (isSpeaking) {
                                    tts.stop(); isSpeaking = false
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
                                tts.synthesizeToFile(script, Bundle(), out, "export_wav")
                                lastExportedWav = out
                                status = "Exporting ${out.name} to Downloads/AuraStudio..."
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

        // Offline Audio Noise Remover & Normalizer Card
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Offline Audio Noise Cleaner (.WAV)", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }
                    Text(cleanStatus, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Noise Gate Strength: ${(noiseGateStrength * 100).toInt()}%", fontSize = 12.sp)
                    Slider(value = noiseGateStrength, onValueChange = { noiseGateStrength = it }, valueRange = 0.1f..1.0f)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { wavPicker.launch(arrayOf("audio/wav", "audio/x-wav", "audio/*")) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Pick & Clean WAV", fontSize = 12.sp)
                        }
                        if (cleanedWav != null && cleanedWav!!.exists()) {
                            OutlinedButton(
                                onClick = { storage.shareFile(cleanedWav!!, "audio/wav") },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Share Clean WAV", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
