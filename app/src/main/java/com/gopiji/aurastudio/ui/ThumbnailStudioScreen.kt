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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gopiji.aurastudio.data.StudioStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private fun renderThumbnailBitmap(
    bgBmp: Bitmap?,
    cutoutBmp: Bitmap?,
    gradTop: Int,
    gradBottom: Int,
    headline: String,
    subline: String,
    textColor: Int,
    cutoutXNorm: Float,
    cutoutScale: Float
): Bitmap {
    val w = 1280
    val h = 720
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)

    if (bgBmp != null) {
        c.drawBitmap(bgBmp, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        val dim = Paint().apply { color = android.graphics.Color.argb(95, 0, 0, 0) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), dim)
    } else {
        val bgPaint = Paint().apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), gradTop, gradBottom, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)
    }

    if (cutoutBmp != null) {
        val drawH = h * cutoutScale.coerceIn(0.45f, 1.05f)
        val drawW = drawH * (cutoutBmp.width.toFloat() / cutoutBmp.height.coerceAtLeast(1))
        val left = cutoutXNorm.coerceIn(0f, 0.85f) * w
        val top = h - drawH
        c.drawBitmap(cutoutBmp, null, RectF(left, top, left + drawW, top + drawH), Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // Bold Outlined YouTube Headline
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.BLACK
        textSize = 96f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        style = Paint.Style.STROKE
        strokeWidth = 14f
    }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = textColor
        textSize = 96f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        style = Paint.Style.FILL
    }
    val lines = headline.split("\n")
    var y = 210f
    for (line in lines) {
        c.drawText(line, 64f, y, strokePaint)
        c.drawText(line, 64f, y, fillPaint)
        y += 110f
    }

    if (subline.isNotBlank()) {
        val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(229, 37, 33) }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val tw = subPaint.measureText(subline)
        c.drawRoundRect(RectF(60f, y - 34f, 60f + tw + 48f, y + 34f), 18f, 18f, badgeBg)
        c.drawText(subline, 84f, y + 16f, subPaint)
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

    var bgBmp by remember { mutableStateOf<Bitmap?>(null) }
    var cutoutBmp by remember(initialCutout) { mutableStateOf(initialCutout) }
    var headline by remember { mutableStateOf("100% OFFLINE\nAI STUDIO") }
    var subline by remember { mutableStateOf("NO INTERNET NEEDED") }
    var gradIdx by remember { mutableIntStateOf(0) }
    var textColor by remember { mutableIntStateOf(android.graphics.Color.YELLOW) }
    var cutoutX by remember { mutableFloatStateOf(0.56f) }
    var cutoutScale by remember { mutableFloatStateOf(0.88f) }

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
        }
    }

    val preview = remember(bgBmp, cutoutBmp, headline, subline, gradIdx, textColor, cutoutX, cutoutScale) {
        val pair = gradients[gradIdx].second
        renderThumbnailBitmap(bgBmp, cutoutBmp, pair.first, pair.second, headline, subline, textColor, cutoutX, cutoutScale)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            ) {
                Image(bitmap = preview.asImageBitmap(), contentDescription = "Thumbnail Preview", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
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
                    Text("Hybrid Thumbnail Studio (1280×720 HD)", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    OutlinedTextField(value = headline, onValueChange = { headline = it }, label = { Text("Bold Headline (2 lines)") }, minLines = 2, maxLines = 3, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = subline, onValueChange = { subline = it }, label = { Text("Badge Tagline") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(gradients.indices.toList()) { idx ->
                            FilterChip(selected = gradIdx == idx && bgBmp == null, onClick = { gradIdx = idx; bgBmp = null }, label = { Text(gradients[idx].first, fontSize = 11.sp) })
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Yellow" to android.graphics.Color.YELLOW, "White" to android.graphics.Color.WHITE, "Cyan" to android.graphics.Color.CYAN).forEach { (n, c) ->
                            FilterChip(selected = textColor == c, onClick = { textColor = c }, label = { Text(n, fontSize = 11.sp) })
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { bgPicker.launch(arrayOf("image/*")) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("BG Photo", fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { cutoutPicker.launch(arrayOf("image/*")) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Cutout", fontSize = 12.sp)
                        }
                    }

                    if (cutoutBmp != null) {
                        Text("Cutout Position X: ${(cutoutX * 100).toInt()}% • Size: ${(cutoutScale * 100).toInt()}%", fontSize = 11.sp)
                        Slider(value = cutoutX, onValueChange = { cutoutX = it }, valueRange = 0f..0.75f)
                        Slider(value = cutoutScale, onValueChange = { cutoutScale = it }, valueRange = 0.45f..1.05f)
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                val out = File(storage.exportDir(), "Thumbnail_${System.currentTimeMillis() % 100000}.png")
                                withContext(Dispatchers.IO) {
                                    FileOutputStream(out).use { preview.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                }
                                storage.shareFile(out, "image/png")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export & Share HD 1280×720 PNG")
                    }
                }
            }
        }
    }
}
