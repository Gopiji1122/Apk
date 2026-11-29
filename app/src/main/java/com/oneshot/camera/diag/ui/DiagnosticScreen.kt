package com.oneshot.camera.diag.ui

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
import com.oneshot.camera.diag.model.*

@Composable
fun DiagnosticScreen(
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    deviceInfo: DeviceInfo,
    cameras: List<CameraCapabilityReport>,
    selectedCameraId: String?,
    onSelectCamera: (String) -> Unit,
    testResults: List<TestResult>,
    metadataLogs: List<String>,
    exportStatus: String?,
    onSurfaceReady: (android.view.Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onRunAfTest: () -> Unit,
    onRunJpegTest: () -> Unit,
    onRunRawTest: () -> Unit,
    onRunReliabilityTest: () -> Unit,
    onExportReport: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Hardware", "Sizes", "Live Tests")
    val activeCam = cameras.find { it.cameraId == selectedCameraId } ?: cameras.firstOrNull()

    Scaffold(
        containerColor = AmoledBlack,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AmoledBlack)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("ONESHOT DIAG", color = AccentCyan, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "${deviceInfo.manufacturer} ${deviceInfo.model} • Android ${deviceInfo.androidVersion}",
                            color = Color.Gray, fontSize = 12.sp
                        )
                    }
                    Button(
                        onClick = onExportReport,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
                    ) {
                        Text("Export", fontWeight = FontWeight.Bold)
                    }
                }
                if (exportStatus != null) {
                    Text(exportStatus, color = StatusGreen, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(cameras) { cam ->
                        val selected = cam.cameraId == activeCam?.cameraId
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectCamera(cam.cameraId) },
                            label = { Text("ID ${cam.cameraId} (${cam.lensFacing})") }
                        )
                    }
                }
                TabRow(selectedTabIndex = selectedTab, containerColor = AmoledBlack) {
                    tabs.forEachIndexed { idx, title ->
                        Tab(selected = selectedTab == idx, onClick = { selectedTab = idx }, text = { Text(title) })
                    }
                }
            }
        }
    ) { padding ->
        if (!hasPermission) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Button(onClick = onRequestPermission) { Text("Grant Camera Permission") }
            }
            return@Scaffold
        }

        when (selectedTab) {
            0 -> HardwareTab(Modifier.padding(padding), deviceInfo, activeCam)
            1 -> SizesTab(Modifier.padding(padding), activeCam)
            2 -> TestsTab(
                modifier = Modifier.padding(padding),
                activeCam = activeCam,
                testResults = testResults,
                metadataLogs = metadataLogs,
                onSurfaceReady = onSurfaceReady,
                onSurfaceDestroyed = onSurfaceDestroyed,
                onRunAfTest = onRunAfTest,
                onRunJpegTest = onRunJpegTest,
                onRunRawTest = onRunRawTest,
                onRunReliabilityTest = onRunReliabilityTest
            )
        }
    }
}

@Composable
private fun HardwareTab(modifier: Modifier, device: DeviceInfo, cam: CameraCapabilityReport?) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            DiagCard("Device Dashboard") {
                KeyVal("Model / Device", "${device.model} (${device.device})")
                KeyVal("SoC / Hardware", "${device.socModel} / ${device.hardware}")
                KeyVal("Android / API", "${device.androidVersion} (API ${device.sdkInt})")
                KeyVal("Exposed Camera IDs", "${device.totalCameraIds}")
            }
        }
        if (cam != null) {
            item {
                DiagCard("Core Capabilities (Cam ${cam.cameraId})") {
                    KeyVal("Hardware Level", cam.hardwareLevel)
                    StatusRow("RAW_SENSOR (DNG)", cam.rawSensorSupport)
                    StatusRow("Manual Sensor", cam.manualSensorSupport)
                    StatusRow("Manual Post-Process", cam.manualPostProcessingSupport)
                    StatusRow("OIS", cam.oisSupport)
                    StatusRow("Logical Multi-Cam", cam.isLogicalMultiCamera)
                    StatusRow("Flash", cam.flashAvailable)
                    KeyVal("Physical IDs", cam.physicalCameraIds.ifEmpty { listOf("None") }.joinToString())
                }
            }
            item {
                DiagCard("Sensor, Optics & Manual Ranges") {
                    KeyVal("ISO Range", cam.isoRange)
                    KeyVal("Exposure Time", cam.exposureTimeRange)
                    KeyVal("AE Compensation", cam.aeCompensationRange)
                    KeyVal("Physical Size", cam.sensorPhysicalSizeMm)
                    KeyVal("Pixel / Active Array", "${cam.pixelArraySize} / ${cam.activeArraySize}")
                    KeyVal("Focal Lengths", cam.focalLengthsMm.joinToString())
                    KeyVal("Apertures", cam.apertures.joinToString())
                    KeyVal("Zoom (Digital / Ratio)", "${cam.maxDigitalZoom} / ${cam.zoomRatioRange}")
                    KeyVal("Min Focus / Calib", "${cam.minFocusDistance} (${cam.focusCalibration})")
                }
            }
            item {
                DiagCard("Processing & Control Modes") {
                    KeyVal("AF Modes", cam.afModes.joinToString())
                    KeyVal("AWB Modes", cam.awbModes.joinToString())
                    KeyVal("FPS Ranges", cam.fpsRanges.joinToString())
                    KeyVal("Video Stab", cam.videoStabilizationModes.joinToString())
                    KeyVal("Noise Reduction", cam.noiseReductionModes.joinToString())
                    KeyVal("Edge Enhancement", cam.edgeModes.joinToString())
                    KeyVal("Distortion Corr.", cam.distortionCorrectionModes.joinToString())
                    KeyVal("Aberration Corr.", cam.aberrationCorrectionModes.joinToString())
                }
            }
        }
    }
}

@Composable
private fun SizesTab(modifier: Modifier, cam: CameraCapabilityReport?) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (cam == null) return@LazyColumn
        item {
            DiagCard("Maximum Dimensions") {
                KeyVal("Max JPEG", cam.maxJpegSize)
                KeyVal("Max YUV_420_888", cam.maxYuvSize)
                KeyVal("Max RAW_SENSOR", cam.maxRawSize)
            }
        }
        item {
            DiagCard("RAW_SENSOR Sizes (${cam.rawSizes.size})") {
                Text(cam.rawSizes.ifEmpty { listOf("Unsupported") }.joinToString("\n"), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
        }
        item {
            DiagCard("JPEG Sizes (${cam.jpegSizes.size})") {
                Text(cam.jpegSizes.joinToString("\n"), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
        }
        item {
            DiagCard("YUV_420_888 Sizes (${cam.yuvSizes.size})") {
                Text(cam.yuvSizes.joinToString("\n"), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@Composable
private fun TestsTab(
    modifier: Modifier,
    activeCam: CameraCapabilityReport?,
    testResults: List<TestResult>,
    metadataLogs: List<String>,
    onSurfaceReady: (android.view.Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onRunAfTest: () -> Unit,
    onRunJpegTest: () -> Unit,
    onRunRawTest: () -> Unit,
    onRunReliabilityTest: () -> Unit
) {
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .border(1.dp, Color(0xFF2A2A2A), RoundedCornerShape(10.dp))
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
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRunAfTest, modifier = Modifier.weight(1f)) { Text("AF Test", fontSize = 12.sp) }
                Button(onClick = onRunJpegTest, modifier = Modifier.weight(1f)) { Text("JPEG Test", fontSize = 12.sp) }
            }
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRunRawTest,
                    enabled = activeCam?.rawSensorSupport == SupportStatus.SUPPORTED,
                    modifier = Modifier.weight(1f)
                ) { Text("RAW DNG Test", fontSize = 12.sp) }
                Button(onClick = onRunReliabilityTest, modifier = Modifier.weight(1f)) {
                    Text("Open/Close 3x", fontSize = 12.sp)
                }
            }
        }
        item {
            DiagCard("Diagnostic Test Results") {
                if (testResults.isEmpty()) Text("Run a test above to verify live behavior.", color = Color.Gray, fontSize = 12.sp)
                testResults.reversed().forEach { t ->
                    StatusRow("${t.testName} (Cam ${t.cameraId})", t.status)
                    Text(t.detail, color = Color.LightGray, fontSize = 11.sp, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
        }
        item {
            DiagCard("Capture Metadata Logs") {
                Text(
                    metadataLogs.takeLast(12).ifEmpty { listOf("No metadata captured yet.") }.joinToString("\n"),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Color(0xFFB0BEC5)
                )
            }
        }
    }
}

@Composable
private fun DiagCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceCard, RoundedCornerShape(12.dp))
            .border(1.dp, Color(0xFF222222), RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Text(title, color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun KeyVal(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(k, color = Color.Gray, fontSize = 12.sp, modifier = Modifier.weight(0.42f))
        Text(v, color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(0.58f))
    }
}

@Composable
private fun StatusRow(label: String, status: SupportStatus) {
    val color = when (status) {
        SupportStatus.SUPPORTED -> StatusGreen
        SupportStatus.UNSUPPORTED -> StatusRed
        SupportStatus.UNKNOWN -> StatusAmber
        SupportStatus.TEST_FAILED -> StatusRed
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Color.Gray, fontSize = 12.sp)
        Text(status.label, color = color, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}
