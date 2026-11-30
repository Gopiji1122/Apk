package com.gopiji.aurastudio.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gopiji.aurastudio.data.ModelCategory
import com.gopiji.aurastudio.data.StudioStorage
import com.gopiji.aurastudio.engine.OnnxStudioEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Composable
fun ImageStudioScreen(
    storage: StudioStorage,
    onSendCutoutToThumbnail: (Bitmap) -> Unit,
    onOpenModelHub: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceBmp by remember { mutableStateOf<Bitmap?>(null) }
    var resultBmp by remember { mutableStateOf<Bitmap?>(null) }
    var isWorking by remember { mutableStateOf(false) }
    var cancelled by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("Pick a photo to remove background or upscale to HD offline.") }

    val bgModels = remember { storage.listModels(ModelCategory.BG_REMOVER) }
    val upModels = remember { storage.listModels(ModelCategory.UPSCALER) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                }
                if (bmp != null) {
                    sourceBmp = bmp
                    resultBmp = null
                    status = "Loaded ${bmp.width}x${bmp.height} image."
                }
            }
        }
    }

    fun saveAndShare(bmp: Bitmap, prefix: String) {
        scope.launch {
            val out = File(storage.exportDir(), "${prefix}_${System.currentTimeMillis() % 100000}.png")
            withContext(Dispatchers.IO) {
                FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            storage.shareFile(out, "image/png")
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
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ONNX Image Studio", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(status, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    if (isWorking) {
                        LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        OutlinedButton(onClick = { cancelled = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("Cancel Job")
                        }
                    }

                    Button(
                        onClick = { picker.launch(arrayOf("image/*")) },
                        enabled = !isWorking,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (sourceBmp == null) "Select Photo from Gallery" else "Change Photo")
                    }

                    if (sourceBmp != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                enabled = !isWorking,
                                onClick = {
                                    val model = storage.listModels(ModelCategory.BG_REMOVER).firstOrNull()
                                    if (model == null) {
                                        status = "No BG Remover .onnx model found. Download RMBG-1.4 or U2-Net in Model Hub!"
                                        onOpenModelHub()
                                        return@Button
                                    }
                                    scope.launch {
                                        isWorking = true; progress = 0.25f
                                        try {
                                            val cut = withContext(Dispatchers.IO) {
                                                OnnxStudioEngine.removeBackground(sourceBmp!!, model, storage.threadCount) { s -> status = s }
                                            }
                                            resultBmp = cut
                                            status = "Background removed (${cut.width}x${cut.height} PNG)!"
                                        } catch (e: Exception) {
                                            status = "BG Remover error: ${e.message}"
                                        } finally {
                                            isWorking = false
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Remove BG", fontSize = 12.sp)
                            }

                            OutlinedButton(
                                enabled = !isWorking,
                                onClick = {
                                    val model = storage.listModels(ModelCategory.UPSCALER).firstOrNull()
                                    scope.launch {
                                        isWorking = true; cancelled = false; progress = 0.1f
                                        try {
                                            val up = withContext(Dispatchers.IO) {
                                                if (model != null) {
                                                    OnnxStudioEngine.upscaleImageTiled(
                                                        source = resultBmp ?: sourceBmp!!,
                                                        modelFile = model,
                                                        threads = storage.threadCount,
                                                        isCancelled = { cancelled },
                                                        onProgress = { p, msg -> progress = p; status = msg }
                                                    )
                                                } else {
                                                    status = "No ONNX upscaler downloaded — running fast 2x HD enhance..."
                                                    OnnxStudioEngine.quickEnhance2x(resultBmp ?: sourceBmp!!)
                                                }
                                            }
                                            resultBmp = up
                                            status = "Upscaled to ${up.width}x${up.height}!"
                                        } catch (e: Exception) {
                                            status = "Upscale error: ${e.message}"
                                        } finally {
                                            isWorking = false
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("HD Upscale", fontSize = 12.sp)
                            }
                        }
                    }

                    Text(
                        "Installed: ${bgModels.size} BG Remover • ${upModels.size} Upscaler ONNX model(s)",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        val displayBmp = resultBmp ?: sourceBmp
        if (displayBmp != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF1A1A1A),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth().height(300.dp)
                ) {
                    Image(
                        bitmap = displayBmp.asImageBitmap(),
                        contentDescription = "Preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(8.dp)
                    )
                }
            }
        }

        if (resultBmp != null) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onSendCutoutToThumbnail(resultBmp!!) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Use in Thumbnail", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { saveAndShare(resultBmp!!, "AuraStudio_Edit") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save / Share PNG", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
