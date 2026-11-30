package com.gopiji.aurastudio.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gopiji.aurastudio.data.ModelCategory
import com.gopiji.aurastudio.data.StudioStorage
import com.gopiji.aurastudio.engine.OnnxStudioEngine
import com.gopiji.aurastudio.service.StudioJobService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ImageStudioScreen(
    storage: StudioStorage,
    onSendCutoutToThumbnail: (Bitmap) -> Unit,
    onOpenModelHub: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceBmp by remember { mutableStateOf<Bitmap?>(null) }
    var rawCutoutBmp by remember { mutableStateOf<Bitmap?>(null) }
    var resultBmp by remember { mutableStateOf<Bitmap?>(null) }
    var customBgBmp by remember { mutableStateOf<Bitmap?>(null) }

    var isWorking by remember { mutableStateOf(false) }
    var cancelled by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("Pick a photo for 1-Tap ONNX Background Removal or Seamless HD Upscaling.") }
    var splitPos by remember { mutableFloatStateOf(0.5f) }
    var compareEnabled by remember { mutableStateOf(true) }
    var previewSize by remember { mutableStateOf(IntSize(1, 1)) }

    val bgModels = remember { storage.listModels(ModelCategory.BG_REMOVER) }
    val upModels = remember { storage.listModels(ModelCategory.UPSCALER) }
    var selectedBgIdx by remember { mutableIntStateOf(0) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                }
                if (bmp != null) {
                    sourceBmp = bmp
                    rawCutoutBmp = null
                    resultBmp = null
                    customBgBmp = null
                    status = "Loaded ${bmp.width}×${bmp.height} image."
                }
            }
        }
    }

    val customBgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && rawCutoutBmp != null) {
            scope.launch {
                val bg = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                }
                if (bg != null) {
                    customBgBmp = bg
                    resultBmp = withContext(Dispatchers.IO) {
                        OnnxStudioEngine.applyBackdrop(rawCutoutBmp!!, null, bg, null)
                    }
                    status = "Applied custom gallery backdrop!"
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Control Card
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("ONNX Image Studio Pro", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        if (sourceBmp != null && resultBmp != null) {
                            FilterChip(
                                selected = compareEnabled,
                                onClick = { compareEnabled = !compareEnabled },
                                label = { Text("Compare", fontSize = 11.sp) },
                                leadingIcon = { Icon(Icons.Default.Compare, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            )
                        }
                    }
                    Text(status, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    if (bgModels.size > 1) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(bgModels.indices.toList()) { idx ->
                                FilterChip(
                                    selected = selectedBgIdx == idx,
                                    onClick = { selectedBgIdx = idx },
                                    label = { Text(bgModels[idx].nameWithoutExtension, fontSize = 11.sp) }
                                )
                            }
                        }
                    }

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
                                    val models = storage.listModels(ModelCategory.BG_REMOVER)
                                    val model = models.getOrNull(selectedBgIdx) ?: models.firstOrNull()
                                    if (model == null) {
                                        status = "Download RMBG-1.4 or U2-Net in Model Hub first!"
                                        onOpenModelHub()
                                        return@Button
                                    }
                                    scope.launch {
                                        isWorking = true; progress = 0.25f
                                        StudioJobService.update(context, "Aura Studio", "Removing background offline...", 30)
                                        try {
                                            val cut = withContext(Dispatchers.IO) {
                                                OnnxStudioEngine.removeBackground(sourceBmp!!, model, storage.threadCount) { s -> status = s }
                                            }
                                            rawCutoutBmp = cut
                                            resultBmp = cut
                                            status = "Background removed (${cut.width}×${cut.height} transparent PNG)!"
                                        } catch (e: Exception) {
                                            status = "BG Remover error: ${e.message}"
                                        } finally {
                                            StudioJobService.stop(context)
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
                                        isWorking = true; cancelled = false; progress = 0.05f
                                        StudioJobService.update(context, "Aura Studio", "Upscaling photo to HD...", 5)
                                        try {
                                            val up = withContext(Dispatchers.IO) {
                                                if (model != null) {
                                                    OnnxStudioEngine.upscaleImageTiled(
                                                        source = resultBmp ?: sourceBmp!!,
                                                        modelFile = model,
                                                        threads = storage.threadCount,
                                                        isCancelled = { cancelled },
                                                        onProgress = { p, msg ->
                                                            progress = p
                                                            status = msg
                                                            StudioJobService.update(context, "Aura Studio", msg, (p * 100).toInt())
                                                        }
                                                    )
                                                } else {
                                                    status = "Running built-in 2× Unsharp HD Enhance..."
                                                    OnnxStudioEngine.quickEnhance2x(resultBmp ?: sourceBmp!!)
                                                }
                                            }
                                            resultBmp = up
                                            status = "Upscaled seamlessly to ${up.width}×${up.height} HD!"
                                        } catch (e: Exception) {
                                            status = "Upscale error: ${e.message}"
                                        } finally {
                                            StudioJobService.stop(context)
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

        // Interactive Before / After Split Slider Preview!
        if (sourceBmp != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF1A1A1E),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth().height(320.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { previewSize = it }
                            .then(
                                if (resultBmp != null && compareEnabled) {
                                    Modifier.pointerInput(previewSize) {
                                        detectHorizontalDragGestures { change, drag ->
                                            change.consume()
                                            val dx = drag / previewSize.width.coerceAtLeast(1)
                                            splitPos = (splitPos + dx).coerceIn(0.05f, 0.95f)
                                        }
                                    }
                                } else Modifier
                            )
                    ) {
                        val rightBmp = resultBmp ?: sourceBmp!!
                        Image(
                            bitmap = rightBmp.asImageBitmap(),
                            contentDescription = "Result",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(8.dp)
                        )

                        if (resultBmp != null && compareEnabled) {
                            Image(
                                bitmap = sourceBmp!!.asImageBitmap(),
                                contentDescription = "Original",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp)
                                    .drawWithContent {
                                        clipRect(right = size.width * splitPos) {
                                            this@drawWithContent.drawContent()
                                        }
                                    }
                            )

                            // Vertical Split Divider Line
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .offset(x = with(androidx.compose.ui.platform.LocalDensity.current) { (previewSize.width * splitPos).toDp() - 1.dp })
                                    .width(2.dp)
                                    .background(Color.White)
                            )
                        }
                    }
                }
            }
        }

        // 1-Tap Backdrop Replacer (Shown automatically after Background Removal!)
        if (rawCutoutBmp != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("1-Tap Studio Backdrop", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            item {
                                FilterChip(
                                    selected = resultBmp === rawCutoutBmp,
                                    onClick = { resultBmp = rawCutoutBmp; status = "Transparent PNG cutout" },
                                    label = { Text("Transparent", fontSize = 11.sp) }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        if (sourceBmp != null) {
                                            scope.launch {
                                                resultBmp = withContext(Dispatchers.IO) {
                                                    OnnxStudioEngine.applyBackdrop(rawCutoutBmp!!, null, null, sourceBmp)
                                                }
                                                status = "Applied DSLR Blur Backdrop!"
                                            }
                                        }
                                    },
                                    label = { Text("Blur BG", fontSize = 11.sp) }
                                )
                            }
                            item {
                                FilterChip(
                                    selected = false,
                                    onClick = { customBgPicker.launch(arrayOf("image/*")) },
                                    label = { Text("Photo BG", fontSize = 11.sp) }
                                )
                            }
                            val solidPresets = listOf(
                                0xFFFFFFFF.toInt(),
                                0xFF000000.toInt(),
                                0xFFE8EAED.toInt(),
                                0xFF1565C0.toInt(),
                                0xFFC62828.toInt(),
                                0xFF2E7D32.toInt(),
                                0xFFFFF8E1.toInt()
                            )
                            items(solidPresets) { col ->
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(col))
                                        .border(1.5.dp, Color.Gray, CircleShape)
                                        .clickable {
                                            scope.launch {
                                                resultBmp = withContext(Dispatchers.IO) {
                                                    OnnxStudioEngine.applyBackdrop(rawCutoutBmp!!, col, null, null)
                                                }
                                                status = "Applied solid studio backdrop!"
                                            }
                                        }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Save to Gallery + Thumbnail Handoff + Share
        if (resultBmp != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val (_, msg) = withContext(Dispatchers.IO) {
                                        storage.saveImageToGallery(resultBmp!!, "AuraStudio")
                                    }
                                    status = msg
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save Gallery", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val (f, _) = withContext(Dispatchers.IO) {
                                        storage.saveImageToGallery(resultBmp!!, "AuraStudio")
                                    }
                                    storage.shareFile(f, "image/png")
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share PNG", fontSize = 12.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = { onSendCutoutToThumbnail(rawCutoutBmp ?: resultBmp!!) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Send Cutout to Thumbnail Studio", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
