package com.gopiji.aurastudio.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gopiji.aurastudio.data.StudioStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class ThumbTextLayer(
    val id: Long = System.nanoTime(),
    val text: String,
    val xNorm: Float = 0.06f,
    val yNorm: Float = 0.14f,
    val sizeSp: Float = 26f,
    val colorInt: Int = android.graphics.Color.YELLOW,
    val hasBadgeBg: Boolean = false,
    val badgeBgColor: Int = android.graphics.Color.rgb(229, 37, 33)
)

private fun exportThumbnailBitmap(
    isShorts: Boolean,
    bgBmp: Bitmap?,
    cutoutBmp: Bitmap?,
    cutoutX: Float,
    cutoutY: Float,
    cutoutW: Float,
    gradTop: Int,
    gradBottom: Int,
    layers: List<ThumbTextLayer>
): Bitmap {
    val w = if (isShorts) 1080 else 1280
    val h = if (isShorts) 1920 else 720
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)

    if (bgBmp != null) {
        c.drawBitmap(bgBmp, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        val dim = Paint().apply { color = android.graphics.Color.argb(85, 0, 0, 0) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), dim)
    } else {
        val bgPaint = Paint().apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), gradTop, gradBottom, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)
    }

    if (cutoutBmp != null) {
        val drawW = cutoutW.coerceIn(0.15f, 0.98f) * w
        val drawH = drawW * (cutoutBmp.height.toFloat() / cutoutBmp.width.coerceAtLeast(1))
        val left = cutoutX.coerceIn(0f, 0.92f) * w
        val top = cutoutY.coerceIn(0f, 0.92f) * h
        c.drawBitmap(cutoutBmp, null, RectF(left, top, left + drawW, top + drawH), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    val scaleFactor = w / 360f
    for (layer in layers) {
        val pxSize = layer.sizeSp * scaleFactor
        val x = layer.xNorm * w
        var y = layer.yNorm * h + pxSize
        val lines = layer.text.split("\n")

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            textSize = pxSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            style = Paint.Style.STROKE
            strokeWidth = (pxSize * 0.14f).coerceAtLeast(6f)
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = layer.colorInt
            textSize = pxSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            style = Paint.Style.FILL
        }

        if (layer.hasBadgeBg) {
            val maxW = lines.maxOf { fillPaint.measureText(it) }
            val pad = pxSize * 0.35f
            val boxH = lines.size * pxSize * 1.18f + pad
            val bgP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = layer.badgeBgColor }
            c.drawRoundRect(RectF(x - pad, y - pxSize - pad * 0.3f, x + maxW + pad, y - pxSize + boxH), 22f, 22f, bgP)
        }

        for (line in lines) {
            if (!layer.hasBadgeBg) c.drawText(line, x, y, strokePaint)
            c.drawText(line, x, y, fillPaint)
            y += pxSize * 1.15f
        }
    }
    return bmp
}

@Composable
fun ThumbnailStudioScreen(
    storage: StudioStorage,
    initialCutout: Bitmap?
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var isShorts by remember { mutableStateOf(false) }
    var bgBmp by remember { mutableStateOf<Bitmap?>(null) }
    var cutoutBmp by remember(initialCutout) { mutableStateOf(initialCutout) }
    var cutoutX by remember { mutableFloatStateOf(0.55f) }
    var cutoutY by remember { mutableFloatStateOf(0.12f) }
    var cutoutW by remember { mutableFloatStateOf(0.42f) }
    var cutoutSelected by remember { mutableStateOf(false) }

    var gradIdx by remember { mutableIntStateOf(0) }
    var layers by remember {
        mutableStateOf(
            listOf(
                ThumbTextLayer(text = "100% OFFLINE\nAI STUDIO", xNorm = 0.05f, yNorm = 0.16f, sizeSp = 28f, colorInt = android.graphics.Color.YELLOW),
                ThumbTextLayer(text = "NO INTERNET", xNorm = 0.05f, yNorm = 0.66f, sizeSp = 15f, colorInt = android.graphics.Color.WHITE, hasBadgeBg = true)
            )
        )
    }
    var selectedLayerId by remember { mutableStateOf<Long?>(null) }
    var editingLayer by remember { mutableStateOf<ThumbTextLayer?>(null) }
    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    var status by remember { mutableStateOf("Drag text or cutout directly on the canvas • Drag blue corner to resize.") }

    val gradients = listOf(
        "Midnight" to (0xFF0F2027.toInt() to 0xFF2C5364.toInt()),
        "Crimson" to (0xFF4A0000.toInt() to 0xFFB71C1C.toInt()),
        "Electric" to (0xFF1A237E.toInt() to 0xFF006064.toInt()),
        "Pure Black" to (0xFF000000.toInt() to 0xFF1F1F1F.toInt())
    )

    val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u != null) scope.launch {
            bgBmp = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it) } }
        }
    }
    val cutoutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u: Uri? ->
        if (u != null) scope.launch {
            cutoutBmp = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it) } }
            cutoutSelected = true
        }
    }

    if (editingLayer != null) {
        val target = editingLayer!!
        var txt by remember { mutableStateOf(target.text) }
        var col by remember { mutableIntStateOf(target.colorInt) }
        var badge by remember { mutableStateOf(target.hasBadgeBg) }

        AlertDialog(
            onDismissRequest = { editingLayer = null },
            title = { Text("Edit Text Layer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = txt, onValueChange = { txt = it }, label = { Text("Headline / Label") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Yellow" to android.graphics.Color.YELLOW, "White" to android.graphics.Color.WHITE, "Cyan" to android.graphics.Color.CYAN, "Red" to android.graphics.Color.RED).forEach { (n, c) ->
                            FilterChip(selected = col == c, onClick = { col = c }, label = { Text(n, fontSize = 11.sp) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Red Pill Badge", fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(checked = badge, onCheckedChange = { badge = it })
                    }
                }
            },
            confirmButton = {
                Button(enabled = txt.isNotBlank(), onClick = {
                    val updated = target.copy(text = txt, colorInt = col, hasBadgeBg = badge)
                    val exists = layers.any { it.id == updated.id }
                    layers = if (exists) layers.map { if (it.id == updated.id) updated else it } else layers + updated
                    selectedLayerId = updated.id
                    editingLayer = null
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { editingLayer = null }) { Text("Cancel") } }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Live Touch-Draggable Thumbnail Canvas!
        item {
            val pair = gradients[gradIdx].second
            val aspect = if (isShorts) 9f / 16f else 16f / 9f
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspect)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                    .background(Color(pair.first), RoundedCornerShape(14.dp))
                    .onSizeChanged { canvasSize = it }
                    .clickable { selectedLayerId = null; cutoutSelected = false }
            ) {
                if (bgBmp != null) {
                    Image(bitmap = bgBmp!!.asImageBitmap(), contentDescription = "BG", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }

                // Draggable & Resizable Cutout Overlay
                if (cutoutBmp != null) {
                    val pxX = (cutoutX * canvasSize.width).roundToInt()
                    val pxY = (cutoutY * canvasSize.height).roundToInt()
                    val cutWdp = with(density) { (cutoutW * canvasSize.width).toDp() }
                    val cutAspect = cutoutBmp!!.height.toFloat() / cutoutBmp!!.width.coerceAtLeast(1)
                    val cutHdp = cutWdp * cutAspect

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(pxX, pxY) }
                            .size(cutWdp.coerceAtLeast(48.dp), cutHdp.coerceAtLeast(48.dp))
                            .border(if (cutoutSelected) 1.5.dp else 0.dp, if (cutoutSelected) Color(0xFF2196F3) else Color.Transparent)
                            .pointerInput(canvasSize) {
                                detectDragGestures(
                                    onDragStart = { cutoutSelected = true; selectedLayerId = null },
                                    onDrag = { ch, drag ->
                                        ch.consume()
                                        cutoutX = (cutoutX + drag.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 0.88f)
                                        cutoutY = (cutoutY + drag.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 0.88f)
                                    }
                                )
                            }
                            .clickable { cutoutSelected = true; selectedLayerId = null }
                    ) {
                        Image(bitmap = cutoutBmp!!.asImageBitmap(), contentDescription = "Cutout", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                        if (cutoutSelected) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF2196F3),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(24.dp)
                                    .pointerInput(canvasSize) {
                                        detectDragGestures { ch, drag ->
                                            ch.consume()
                                            cutoutW = (cutoutW + drag.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0.18f, 0.95f)
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.OpenInFull, contentDescription = "Resize", tint = Color.White, modifier = Modifier.size(13.dp)) }
                            }
                        }
                    }
                }

                // Draggable & Resizable Text Layers
                layers.forEach { layer ->
                    val isSel = selectedLayerId == layer.id
                    val pxX = (layer.xNorm * canvasSize.width).roundToInt()
                    val pxY = (layer.yNorm * canvasSize.height).roundToInt()

                    Box(
                        modifier = Modifier
                            .offset { IntOffset(pxX, pxY) }
                            .border(if (isSel) 1.5.dp else 0.dp, if (isSel) Color(0xFF2196F3) else Color.Transparent, RoundedCornerShape(4.dp))
                            .pointerInput(layer.id, canvasSize) {
                                detectDragGestures(
                                    onDragStart = { selectedLayerId = layer.id; cutoutSelected = false },
                                    onDrag = { ch, drag ->
                                        ch.consume()
                                        val dx = drag.x / canvasSize.width.coerceAtLeast(1)
                                        val dy = drag.y / canvasSize.height.coerceAtLeast(1)
                                        layers = layers.map { item ->
                                            if (item.id == layer.id) item.copy(xNorm = (item.xNorm + dx).coerceIn(0.01f, 0.88f), yNorm = (item.yNorm + dy).coerceIn(0.01f, 0.88f))
                                            else item
                                        }
                                    }
                                )
                            }
                            .clickable { selectedLayerId = layer.id; cutoutSelected = false }
                    ) {
                        Text(
                            text = layer.text,
                            fontSize = layer.sizeSp.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(layer.colorInt),
                            modifier = Modifier
                                .background(if (layer.hasBadgeBg) Color(layer.badgeBgColor) else Color.Transparent, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )

                        if (isSel) {
                            Row(modifier = Modifier.align(Alignment.TopEnd).offset(y = (-24).dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Surface(shape = CircleShape, color = Color(0xFF1976D2), modifier = Modifier.size(22.dp).clickable { editingLayer = layer }) {
                                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Edit, contentDescription = "Edit", tint = Color.White, modifier = Modifier.size(12.dp)) }
                                }
                                Surface(shape = CircleShape, color = Color(0xFFD32F2F), modifier = Modifier.size(22.dp).clickable { layers = layers.filterNot { it.id == layer.id }; selectedLayerId = null }) {
                                    Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(12.dp)) }
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF2196F3),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .offset(x = 8.dp, y = 8.dp)
                                    .size(22.dp)
                                    .pointerInput(layer.id) {
                                        detectDragGestures { ch, drag ->
                                            ch.consume()
                                            layers = layers.map { item ->
                                                if (item.id == layer.id) item.copy(sizeSp = (item.sizeSp + (drag.x + drag.y) * 0.08f).coerceIn(10f, 52f))
                                                else item
                                            }
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.OpenInFull, contentDescription = "Size", tint = Color.White, modifier = Modifier.size(12.dp)) }
                            }
                        }
                    }
                }
            }
        }

        // Controls Card
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(status, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = !isShorts, onClick = { isShorts = false }, label = { Text("16:9 YouTube", fontSize = 11.sp) })
                        FilterChip(selected = isShorts, onClick = { isShorts = true }, label = { Text("9:16 Shorts", fontSize = 11.sp) })
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(gradients.indices.toList()) { idx ->
                            FilterChip(selected = gradIdx == idx && bgBmp == null, onClick = { gradIdx = idx; bgBmp = null }, label = { Text(gradients[idx].first, fontSize = 11.sp) })
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { editingLayer = ThumbTextLayer(text = "", xNorm = 0.08f, yNorm = 0.42f, sizeSp = 22f) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.TextFields, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("+ Text", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { bgPicker.launch(arrayOf("image/*")) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("BG Photo", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { cutoutPicker.launch(arrayOf("image/*")) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(2.dp))
                            Text("Cutout", fontSize = 12.sp)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = {
                                scope.launch {
                                    val pair = gradients[gradIdx].second
                                    val msg = withContext(Dispatchers.IO) {
                                        val bmp = exportThumbnailBitmap(isShorts, bgBmp, cutoutBmp, cutoutX, cutoutY, cutoutW, pair.first, pair.second, layers)
                                        val (_, savedMsg) = storage.saveImageToGallery(bmp, "AuraThumb")
                                        bmp.recycle()
                                        savedMsg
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
                                    val pair = gradients[gradIdx].second
                                    val f = withContext(Dispatchers.IO) {
                                        val bmp = exportThumbnailBitmap(isShorts, bgBmp, cutoutBmp, cutoutX, cutoutY, cutoutW, pair.first, pair.second, layers)
                                        val (file, _) = storage.saveImageToGallery(bmp, "AuraThumb")
                                        bmp.recycle()
                                        file
                                    }
                                    storage.shareFile(f, "image/png")
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share HD", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}
