package com.oneshot.camera.phase2.ui

import android.graphics.Bitmap
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.oneshot.camera.phase2.model.*

@Composable
fun Phase2Screen(
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    device: DeviceInfo,
    selectedCameraId: String,
    onSelectCamera: (String) -> Unit,
    statusBanner: String,
    isBusy: Boolean,
    stage1Bitmap: Bitmap?,
    stage2Bitmap: Bitmap?,
    stage3Bitmap: Bitmap?,
    multiFrameBitmap: Bitmap?,
    stockBitmap: Bitmap?,
    rawResults: List<RawDevelopmentResult>,
    multiFrameResults: List<MultiFrameRawResult>,
    focusValidations: List<FocusValidationEntry>,
    oisReports: List<OisValidationReport>,
    burstAccountings: List<BurstAccountingReport>,
    perfReport: PerformanceAndRecoveryReport?,
    stockComparisons: List<StockComparisonSummary>,
    onSurfaceReady: (Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onCaptureSingleRaw: (Float, Float, Float, Float) -> Unit,
    onCaptureMultiFrameRaw: (Int) -> Unit,
    onPickStockPhoto: () -> Unit,
    onRunP15Fixes: () -> Unit,
    onRunPerfRecovery: () -> Unit,
    onExportAll: () -> Unit
) {
    var tabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf("RAW Engine", "Compare", "Burst NR", "P1.5 Fixes", "Perf/Eval")

    Scaffold(
        containerColor = AmoledBlack,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AmoledBlack)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("ONESHOT P2 RAW ENGINE", color = CyanAccent, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("${device.model} • C++17 NDK Pipeline", color = Color.Gray, fontSize = 11.sp)
                    }
                    Button(
                        onClick = onExportAll,
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = CyanAccent, contentColor = Color.Black),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("Export", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(statusBanner, color = if (isBusy) AmberWarn else GreenGood, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(device.cameraIds) { camId ->
                        FilterChip(
                            selected = camId == selectedCameraId,
                            onClick = { if (!isBusy) onSelectCamera(camId) },
                            label = { Text(if (camId == "0") "Cam 0 (Rear IMX586)" else if (camId == "1") "Cam 1 (Front)" else "Cam $camId") }
                        )
                    }
                }
                ScrollableTabRow(selectedTabIndex = tabIndex, containerColor = AmoledBlack, edgePadding = 0.dp) {
                    tabs.forEachIndexed { idx, title ->
                        Tab(selected = tabIndex == idx, onClick = { tabIndex = idx }, text = { Text(title, fontSize = 11.sp) })
                    }
                }
            }
        }
    ) { pad ->
        if (!hasPermission) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Button(onClick = onRequestPermission) { Text("Grant Camera Permission") }
            }
            return@Scaffold
        }

        Column(Modifier.fillMaxSize().padding(pad).padding(horizontal = 12.dp)) {
            if (tabIndex != 1) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .border(1.dp, BorderDark, RoundedCornerShape(10.dp))
                ) {
                    AndroidView(
                        factory = { ctx ->
                            SurfaceView(ctx).apply {
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(h: SurfaceHolder) = onSurfaceReady(h.surface)
                                    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) {}
                                    override fun surfaceDestroyed(h: SurfaceHolder) = onSurfaceDestroyed()
                                })
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            when (tabIndex) {
                0 -> RawEngineTab(isBusy, rawResults, onCaptureSingleRaw)
                1 -> ComparisonTab(stage1Bitmap, stage2Bitmap, stage3Bitmap, multiFrameBitmap, stockBitmap, onPickStockPhoto)
                2 -> BurstNrTab(isBusy, multiFrameResults, onCaptureMultiFrameRaw)
                3 -> Phase15FixesTab(isBusy, focusValidations, oisReports, burstAccountings, onRunP15Fixes)
                4 -> PerfAndEvalTab(isBusy, perfReport, stockComparisons, onPickStockPhoto, onRunPerfRecovery)
            }
        }
    }
}

@Composable
private fun RawEngineTab(
    isBusy: Boolean,
    results: List<RawDevelopmentResult>,
    onCaptureSingleRaw: (Float, Float, Float, Float) -> Unit
) {
    var expGain by remember { mutableFloatStateOf(1.15f) }
    var shadowLift by remember { mutableFloatStateOf(0.25f) }
    var highlightComp by remember { mutableFloatStateOf(0.45f) }
    var sharpen by remember { mutableFloatStateOf(0.45f) }

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            CardBox("15-Stage RAW Development Controls") {
                ParamSlider("Exposure Gain", expGain, 0.7f..2.2f) { expGain = it }
                ParamSlider("Shadow Lift", shadowLift, 0.0f..0.7f) { shadowLift = it }
                ParamSlider("Highlight Compress", highlightComp, 0.0f..1.0f) { highlightComp = it }
                ParamSlider("Detail Sharpening", sharpen, 0.0f..1.0f) { sharpen = it }
                Button(
                    onClick = { onCaptureSingleRaw(expGain, shadowLift, highlightComp, sharpen) },
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Capture & Develop Genuine RAW (DNG + 3 Stages)")
                }
            }
        }
        items(results.reversed()) { r ->
            CardBox("${r.sceneId} [${r.lensFacing} ${r.dimensions}]") {
                StatusPair("Pipeline Status", r.status)
                KvRow("CFA / Black / White", "${r.cfaPattern} | ${r.blackLevel} | ${r.whiteLevel.toInt()}")
                KvRow("WB Gains / ISO / Exp", "${r.wbGains} | ISO ${r.iso} | ${"%.1f".format(r.exposureTimeMs)}ms")
                KvRow("Time / Peak RAM", "${r.processingTimeMs} ms | ${"%.1f".format(r.peakMemoryMb)} MB")
                KvRow("Luma / Clip (S/H)", "${"%.1f".format(r.finalMeanLuma)} | ${"%.2f".format(r.finalShadowClipPct)}% / ${"%.2f".format(r.finalHighlightClipPct)}%")
                KvRow("Acutance / Noise Std", "${"%.2f".format(r.finalAcutance)} | ${"%.2f".format(r.finalNoiseStd)}")
                KvRow("Saved DNG", r.originalDngPath)
                KvRow("Final JPEG", r.stage3FinalPath)
            }
        }
    }
}

@Composable
private fun ComparisonTab(
    stage1: Bitmap?,
    stage2: Bitmap?,
    stage3: Bitmap?,
    multiFrame: Bitmap?,
    stock: Bitmap?,
    onPickStockPhoto: () -> Unit
) {
    var leftChoice by remember { mutableIntStateOf(0) }
    var rightChoice by remember { mutableIntStateOf(2) }
    var splitRatio by remember { mutableFloatStateOf(0.5f) }

    val options = listOf("Stage 1: Demosaic", "Stage 2: Color", "Stage 3: Final", "Multi-Frame NR", "Stock Camera")
    fun resolveBmp(idx: Int): Bitmap? = when (idx) {
        0 -> stage1
        1 -> stage2
        2 -> stage3
        3 -> multiFrame ?: stage3
        4 -> stock ?: stage1
        else -> stage3
    }

    val leftBmp = resolveBmp(leftChoice)
    val rightBmp = resolveBmp(rightChoice)

    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            CardBox("Before / After Split Comparison Viewer") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Left: ${options[leftChoice]}", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Right: ${options[rightChoice]}", color = GreenGood, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(options.indices.toList()) { i ->
                        FilterChip(selected = leftChoice == i, onClick = { leftChoice = i }, label = { Text("L:${options[i]}", fontSize = 10.sp) })
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(options.indices.toList()) { i ->
                        FilterChip(selected = rightChoice == i, onClick = { rightChoice = i }, label = { Text("R:${options[i]}", fontSize = 10.sp) })
                    }
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .background(Color(0xFF080808), RoundedCornerShape(8.dp))
                        .border(1.dp, BorderDark, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (leftBmp == null && rightBmp == null) {
                        Text("Capture a RAW scene first to inspect stages side-by-side.", color = Color.Gray, fontSize = 12.sp)
                    } else {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width.toInt()
                            val h = size.height.toInt()
                            val splitX = size.width * splitRatio

                            leftBmp?.let { lb ->
                                val img = lb.asImageBitmap()
                                clipRect(0f, 0f, splitX, size.height) {
                                    drawImage(img, dstSize = IntSize(w, h))
                                }
                            }
                            rightBmp?.let { rb ->
                                val img = rb.asImageBitmap()
                                clipRect(splitX, 0f, size.width, size.height) {
                                    drawImage(img, dstSize = IntSize(w, h))
                                }
                            }
                            drawLine(
                                color = CyanAccent,
                                start = Offset(splitX, 0f),
                                end = Offset(splitX, size.height),
                                strokeWidth = 3f
                            )
                        }
                    }
                }
                Slider(value = splitRatio, onValueChange = { splitRatio = it }, valueRange = 0.05f..0.95f)
                OutlinedButton(onClick = onPickStockPhoto, modifier = Modifier.fillMaxWidth()) {
                    Text("Import Stock OnePlus Camera Photo for Comparison", fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun BurstNrTab(
    isBusy: Boolean,
    results: List<MultiFrameRawResult>,
    onCaptureMultiFrameRaw: (Int) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            CardBox("Multi-Frame RAW Burst Alignment & Temporal NR") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onCaptureMultiFrameRaw(3) }, enabled = !isBusy, modifier = Modifier.weight(1f)) {
                        Text("3-Frame RAW NR", fontSize = 11.sp)
                    }
                    Button(onClick = { onCaptureMultiFrameRaw(5) }, enabled = !isBusy, modifier = Modifier.weight(1f)) {
                        Text("5-Frame RAW NR", fontSize = 11.sp)
                    }
                }
            }
        }
        items(results.reversed()) { m ->
            CardBox("${m.sceneId} (${m.acceptedAlignedFrames}/${m.requestedFrames} Merged)") {
                StatusPair("Multi-Frame Status", m.status)
                KvRow("Recv / Proc / Closed", "${m.receivedFrames} / ${m.processedFrames} / ${m.closedBuffers}")
                KvRow("Accepted Tiles / Shift", "${"%.1f".format(m.acceptedTilesPct)}% | ${"%.2f".format(m.avgGlobalShiftPx)} px")
                KvRow("Noise Std (1x -> Nx)", "${"%.2f".format(m.singleNoiseStd)} -> ${"%.2f".format(m.mergedNoiseStd)} (${"%.1f".format(m.noiseReductionPct)}%)")
                KvRow("Acutance (1x vs Nx)", "${"%.2f".format(m.singleAcutance)} vs ${"%.2f".format(m.mergedAcutance)}")
                KvRow("Burst / Align+Proc", "${m.burstCaptureTimeMs} ms / ${m.alignAndProcessTimeMs} ms")
                KvRow("Missing Timestamps", "${m.missingTimestamps}")
                Text(m.notes, color = Color.LightGray, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun Phase15FixesTab(
    isBusy: Boolean,
    focusList: List<FocusValidationEntry>,
    oisList: List<OisValidationReport>,
    burstList: List<BurstAccountingReport>,
    onRunP15Fixes: () -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button(onClick = onRunP15Fixes, enabled = !isBusy, modifier = Modifier.fillMaxWidth()) {
                Text("Run Phase 1.5 Fixes (Focus Settling + OIS + Burst Accounting)")
            }
        }
        items(focusList) { f ->
            CardBox("Manual Focus ${f.requestedDiopter}D (Cam ${f.cameraId})") {
                StatusPair("Focus Verification", f.status)
                KvRow("Actual / LensState", "${"%.3f".format(f.actualDiopter)}D | State=${f.lensState} (${f.settlingTimeMs}ms)")
                KvRow("Center Sharpness", "${"%.2f".format(f.centerSharpnessScore)}")
            }
        }
        items(oisList) { o ->
            CardBox("OIS Verification (Cam ${o.cameraId})") {
                StatusPair("Metadata Verification", o.metadataStatus)
                StatusPair("Physical Verification", o.physicalStatus)
                Text(o.notes, color = Color.LightGray, fontSize = 11.sp)
            }
        }
        items(burstList) { b ->
            CardBox("Burst Accounting: ${b.streamType} ${b.requestedFrames}x") {
                StatusPair("Accounting & Timestamps", b.status)
                Text(b.notes, color = Color.LightGray, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun PerfAndEvalTab(
    isBusy: Boolean,
    perf: PerformanceAndRecoveryReport?,
    stockComps: List<StockComparisonSummary>,
    onPickStockPhoto: () -> Unit,
    onRunPerfRecovery: () -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRunPerfRecovery, enabled = !isBusy, modifier = Modifier.weight(1f)) {
                    Text("Run Perf & DNG Recovery", fontSize = 11.sp)
                }
                OutlinedButton(onClick = onPickStockPhoto, modifier = Modifier.weight(1f)) {
                    Text("Compare Stock Photo", fontSize = 11.sp)
                }
            }
        }
        if (perf != null) {
            item {
                CardBox("Performance, Thermal & DNG Recovery") {
                    StatusPair("Overall Status", perf.status)
                    KvRow("Rear 12MP / Front 4MP", "${perf.rear12MpProcessTimeMs} ms / ${perf.front4MpProcessTimeMs} ms")
                    KvRow("Repeated Stability", perf.repeatedStabilityPassed)
                    KvRow("Battery Temp", "${perf.startTempC}C -> ${perf.endTempC}C (Delta=${"%.1f".format(perf.tempDeltaC)}C)")
                    KvRow("Memory (Base/Peak/Clean)", "${"%.1f".format(perf.baselineMemoryMb)} / ${"%.1f".format(perf.peakMemoryMb)} / ${"%.1f".format(perf.postCleanupMemoryMb)} MB")
                    StatusPair("DNG Failure Recovery", perf.corruptedDngRecoveryStatus)
                    Text(perf.corruptedDngDetails, color = Color.LightGray, fontSize = 10.sp)
                }
            }
        }
        items(stockComps.reversed()) { s ->
            CardBox("OneShot RAW vs Stock OnePlus Camera") {
                KvRow("Mean Luma (OS vs Stock)", "${"%.1f".format(s.oneShotMeanLuma)} vs ${"%.1f".format(s.stockMeanLuma)}")
                KvRow("Shadow Clip (OS vs Stock)", "${"%.2f".format(s.oneShotShadowClipPct)}% vs ${"%.2f".format(s.stockShadowClipPct)}%")
                KvRow("Highlight Clip (OS vs Stock)", "${"%.2f".format(s.oneShotHighlightClipPct)}% vs ${"%.2f".format(s.stockHighlightClipPct)}%")
                KvRow("Acutance (OS vs Stock)", "${"%.2f".format(s.oneShotAcutance)} vs ${"%.2f".format(s.stockAcutance)}")
                KvRow("Noise Std (OS vs Stock)", "${"%.2f".format(s.oneShotNoiseStd)} vs ${"%.2f".format(s.stockNoiseStd)}")
            }
        }
    }
}

@Composable
private fun ParamSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.Gray, fontSize = 11.sp)
            Text("%.2f".format(value), color = Color.White, fontSize = 11.sp)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.height(28.dp))
    }
}

@Composable
private fun CardBox(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(10.dp))
            .border(1.dp, BorderDark, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Text(title, color = CyanAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun KvRow(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(k, color = Color.Gray, fontSize = 11.sp, modifier = Modifier.weight(0.45f))
        Text(v, color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(0.55f))
    }
}

@Composable
private fun StatusPair(k: String, st: StatusTag) {
    val c = when (st) {
        StatusTag.VERIFIED, StatusTag.SUPPORTED -> GreenGood
        StatusTag.DISCREPANCY, StatusTag.INCONCLUSIVE, StatusTag.NOT_RUN -> AmberWarn
        StatusTag.UNSUPPORTED, StatusTag.FAILED -> RedBad
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 1.5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(k, color = Color.Gray, fontSize = 11.sp)
        Text(st.label, color = c, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    }
}
