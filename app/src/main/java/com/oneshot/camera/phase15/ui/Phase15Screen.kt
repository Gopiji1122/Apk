package com.oneshot.camera.phase15.ui

import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.oneshot.camera.phase15.model.*

@Composable
fun Phase15Screen(
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    device: DeviceSummary,
    selectedCameraId: String,
    onSelectCamera: (String) -> Unit,
    lifecycleState: CameraLifecycleState,
    statusBanner: String,
    isBusy: Boolean,
    lifecycleLogs: List<LifecycleLogEntry>,
    rawValidations: List<RawValidationReport>,
    manualChecks: List<ManualControlCheckItem>,
    burstReports: List<BurstTestReport>,
    reliabilityReports: List<ReliabilityAndPerfReport>,
    onSurfaceReady: (Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onValidateRaw: (String) -> Unit,
    onRunManualSuite: () -> Unit,
    onRunBurst: (String, Int) -> Unit,
    onRunReliabilityPerf: () -> Unit,
    onRunFullAutomatedSweep: () -> Unit,
    onExportAll: () -> Unit
) {
    var tabIndex by remember { mutableIntStateOf(0) }
    val tabs = listOf("Lifecycle", "RAW", "Manual", "Burst", "Perf")

    Scaffold(
        containerColor = AmoledBlack,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AmoledBlack)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("ONESHOT P1.5 VALIDATOR", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("${device.model} • State: ${lifecycleState.name}", color = Color.LightGray, fontSize = 11.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = onRunFullAutomatedSweep,
                            enabled = !isBusy && hasPermission,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(if (isBusy) "Running..." else "Run All", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = onExportAll,
                            enabled = !isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Export", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Text(statusBanner, color = if (isBusy) AmberWarn else GreenOk, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(6.dp))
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
                    tabs.forEachIndexed { i, title ->
                        Tab(selected = tabIndex == i, onClick = { tabIndex = i }, text = { Text(title, fontSize = 12.sp) })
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
            // Persistent Live Preview Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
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

            when (tabIndex) {
                0 -> LifecycleTab(isBusy, lifecycleLogs, onRunReliabilityPerf)
                1 -> RawTab(isBusy, rawValidations, onValidateRaw)
                2 -> ManualTab(isBusy, manualChecks, onRunManualSuite)
                3 -> BurstTab(isBusy, burstReports, onRunBurst)
                4 -> PerfTab(isBusy, reliabilityReports, onRunReliabilityPerf)
            }
        }
    }
}

@Composable
private fun LifecycleTab(
    isBusy: Boolean,
    logs: List<LifecycleLogEntry>,
    onRunReliability: () -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button(onClick = onRunReliability, enabled = !isBusy, modifier = Modifier.fillMaxWidth()) {
                Text("Run 5x Open/Close + 20-Cycle Stability Test")
            }
        }
        item {
            SectionCard("Serialized Camera2 Lifecycle Log (${logs.size})") {
                logs.takeLast(25).reversed().forEach { l ->
                    Text(
                        "[Cam ${l.cameraId}] ${l.fromState} -> ${l.toState}: ${l.note}",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xFFB0BEC5)
                    )
                }
            }
        }
    }
}

@Composable
private fun RawTab(
    isBusy: Boolean,
    reports: List<RawValidationReport>,
    onValidateRaw: (String) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onValidateRaw("0") }, enabled = !isBusy, modifier = Modifier.weight(1f)) {
                    Text("Validate Rear RAW (0)", fontSize = 11.sp)
                }
                Button(onClick = { onValidateRaw("1") }, enabled = !isBusy, modifier = Modifier.weight(1f)) {
                    Text("Validate Front RAW (1)", fontSize = 11.sp)
                }
            }
        }
        items(reports.reversed()) { r ->
            SectionCard("Cam ${r.cameraId} [${r.lensFacing}] RAW Validation") {
                StatusLine("Overall Status", r.status)
                Kv("RAW-Only Session", r.rawOnlySessionStatus.label)
                Kv("RAW+JPEG Session", r.rawPlusJpegSessionStatus.label)
                Kv("CFA Pattern", r.cfaPattern)
                Kv("Black / White Level", "${r.staticBlackLevel} / ${r.staticWhiteLevel}")
                Kv("Dynamic Black", r.dynamicBlackLevel)
                Kv("Neutral Color Pt", r.neutralColorPoint)
                Kv("Bayer Pixel Stats", r.bayerPixelStats)
                Kv("DNG Header Valid", "${r.dngHeaderValid} (${r.dngSizeBytes / 1024} KB)")
                Kv("Saved File", r.dngFileName)
                Text(r.conclusion, color = Color.LightGray, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun ManualTab(
    isBusy: Boolean,
    checks: List<ManualControlCheckItem>,
    onRunManualSuite: () -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button(onClick = onRunManualSuite, enabled = !isBusy, modifier = Modifier.fillMaxWidth()) {
                Text("Run Full Manual Control Verification Suite")
            }
        }
        items(checks) { item ->
            SectionCard("${item.controlGroup} • ${item.testName} (Cam ${item.cameraId})") {
                StatusLine("Result", item.status)
                Kv("Requested", item.requested)
                Kv("Actual Readback", item.actualReadback)
                Kv("Metadata", item.rawMetadataSnippet)
            }
        }
    }
}

@Composable
private fun BurstTab(
    isBusy: Boolean,
    reports: List<BurstTestReport>,
    onRunBurst: (String, Int) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { onRunBurst("JPEG", 3) }, enabled = !isBusy, modifier = Modifier.weight(1f)) { Text("JPEG 3x", fontSize = 11.sp) }
                    Button(onClick = { onRunBurst("JPEG", 5) }, enabled = !isBusy, modifier = Modifier.weight(1f)) { Text("JPEG 5x", fontSize = 11.sp) }
                    Button(onClick = { onRunBurst("JPEG", 8) }, enabled = !isBusy, modifier = Modifier.weight(1f)) { Text("JPEG 8x", fontSize = 11.sp) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(onClick = { onRunBurst("YUV_420_888", 3) }, enabled = !isBusy, modifier = Modifier.weight(1f)) { Text("YUV 3x", fontSize = 11.sp) }
                    Button(onClick = { onRunBurst("YUV_420_888", 5) }, enabled = !isBusy, modifier = Modifier.weight(1f)) { Text("YUV 5x", fontSize = 11.sp) }
                    Button(onClick = { onRunBurst("RAW_SENSOR", 3) }, enabled = !isBusy, modifier = Modifier.weight(1f)) { Text("RAW 3x", fontSize = 11.sp) }
                }
                Button(onClick = { onRunBurst("RAW_SENSOR", 5) }, enabled = !isBusy, modifier = Modifier.fillMaxWidth()) {
                    Text("Run RAW_SENSOR 5-Frame Burst", fontSize = 11.sp)
                }
            }
        }
        items(reports.reversed()) { b ->
            SectionCard("${b.streamType} ${b.requestedFrames}-Frame Burst (Cam ${b.cameraId})") {
                StatusLine("Burst Status", b.status)
                Kv("Frames / Drops", "${b.receivedFrames}/${b.requestedFrames} (drops=${b.frameDrops})")
                Kv("Dimensions", b.dimensions)
                Kv("Interval (Avg/Min/Max)", "${"%.1f".format(b.avgIntervalMs)} / ${"%.1f".format(b.minIntervalMs)} / ${"%.1f".format(b.maxIntervalMs)} ms")
                Kv("Effective Burst FPS", "${"%.1f".format(b.effectiveBurstFps)} fps")
                Kv("ISO / Exposure", "${b.isoRangeInBurst} | ${b.exposureRangeInBurst}")
                Kv("Heap Delta (Java/Nat)", "+${"%.1f".format(b.javaHeapDeltaMb)}MB / +${"%.1f".format(b.nativeHeapDeltaMb)}MB")
                Text(b.notes, color = Color.LightGray, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun PerfTab(
    isBusy: Boolean,
    reports: List<ReliabilityAndPerfReport>,
    onRunPerf: () -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button(onClick = onRunPerf, enabled = !isBusy, modifier = Modifier.fillMaxWidth()) {
                Text("Run Reliability & 20-Cycle Performance Benchmark")
            }
        }
        items(reports.reversed()) { p ->
            SectionCard("Cam ${p.cameraId} Performance & Thermal Report") {
                StatusLine("Overall Status", p.status)
                Kv("Open/Close 5x", "${p.openCloseCyclesPassed}/${p.openCloseCyclesRequested} (open=${"%.1f".format(p.avgOpenMs)}ms, close=${"%.1f".format(p.avgCloseMs)}ms)")
                Kv("Preview FPS", "${"%.2f".format(p.measuredPreviewFps)} fps")
                Kv("Single Latency", "${p.singleCaptureLatencyMs} ms")
                Kv("20-Cycle Stability", "${p.consecutiveCyclesPassed}/${p.consecutiveCyclesRequested} (avg=${"%.1f".format(p.consecutiveAvgLatencyMs)}ms, max=${p.consecutiveMaxLatencyMs}ms)")
                Kv("Battery Temp", "${p.startTempC}C -> ${p.endTempC}C (Delta=${"%.1f".format(p.tempDeltaC)}C)")
                Kv("Thermal Status", p.thermalStatus)
                Kv("Memory (Base/Peak)", "${"%.1f".format(p.baselineMemoryMb)}MB / ${"%.1f".format(p.peakMemoryMb)}MB")
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardDark, RoundedCornerShape(10.dp))
            .border(1.dp, CardBorder, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Text(title, color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun Kv(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(k, color = Color.Gray, fontSize = 11.sp, modifier = Modifier.weight(0.44f))
        Text(v, color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(0.56f))
    }
}

@Composable
private fun StatusLine(k: String, st: ValidationStatus) {
    val c = when (st) {
        ValidationStatus.VERIFIED, ValidationStatus.SUPPORTED -> GreenOk
        ValidationStatus.DISCREPANCY, ValidationStatus.NOT_RUN -> AmberWarn
        ValidationStatus.UNSUPPORTED, ValidationStatus.FAILED -> RedFail
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 1.5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(k, color = Color.Gray, fontSize = 11.sp)
        Text(st.label, color = c, fontWeight = FontWeight.Bold, fontSize = 11.sp)
    }
}
