package com.oneshot.camera.diag

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import com.oneshot.camera.diag.camera.Camera2Inspector
import com.oneshot.camera.diag.camera.Camera2TestController
import com.oneshot.camera.diag.export.ReportExporter
import com.oneshot.camera.diag.model.*
import com.oneshot.camera.diag.ui.DiagnosticScreen
import com.oneshot.camera.diag.ui.OneShotTheme
import java.time.Instant

class MainActivity : ComponentActivity() {

    private lateinit var inspector: Camera2Inspector
    private lateinit var exporter: ReportExporter
    private lateinit var testController: Camera2TestController

    private val hasCameraPermission = mutableStateOf(false)
    private val testResults = mutableStateListOf<TestResult>()
    private val metadataLogs = mutableStateListOf<String>()
    private var activeSurface: Surface? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPermission.value = granted }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        inspector = Camera2Inspector(this)
        exporter = ReportExporter(this)
        testController = Camera2TestController(
            context = this,
            onTestResult = { res -> runOnUiThread { testResults.add(res) } },
            onMetadataLog = { log -> runOnUiThread { metadataLogs.add(log) } }
        )

        hasCameraPermission.value = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasCameraPermission.value) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }

        val deviceInfo = inspector.getDeviceInfo()
        val cameras = inspector.inspectAllCameras()

        setContent {
            OneShotTheme {
                var selectedCamId by remember { mutableStateOf(cameras.firstOrNull()?.cameraId) }
                var exportStatus by remember { mutableStateOf<String?>(null) }

                DiagnosticScreen(
                    hasPermission = hasCameraPermission.value,
                    onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    deviceInfo = deviceInfo,
                    cameras = cameras,
                    selectedCameraId = selectedCamId,
                    onSelectCamera = { newId ->
                        selectedCamId = newId
                        activeSurface?.let { surf ->
                            if (hasCameraPermission.value) testController.openCameraForPreview(newId, surf)
                        }
                    },
                    testResults = testResults,
                    metadataLogs = metadataLogs,
                    exportStatus = exportStatus,
                    onSurfaceReady = { surface ->
                        activeSurface = surface
                        selectedCamId?.let { id ->
                            if (hasCameraPermission.value) testController.openCameraForPreview(id, surface)
                        }
                    },
                    onSurfaceDestroyed = {
                        activeSurface = null
                        testController.closeCamera()
                    },
                    onRunAfTest = { testController.runAutofocusTest() },
                    onRunJpegTest = { testController.runJpegCaptureTest() },
                    onRunRawTest = { testController.runRawDngCaptureTest() },
                    onRunReliabilityTest = {
                        selectedCamId?.let { testController.runOpenCloseReliabilityTest(it) }
                    },
                    onExportReport = {
                        runCatching {
                            val report = FullDiagnosticReport(
                                generatedAtIso = Instant.now().toString(),
                                deviceInfo = deviceInfo,
                                cameras = cameras,
                                testResults = testResults.toList(),
                                metadataLogs = metadataLogs.toList()
                            )
                            val (txt, json) = exporter.export(report)
                            exportStatus = "Saved: $txt & $json"
                        }.onFailure { e ->
                            exportStatus = "Export failed: ${e.message}"
                        }
                    }
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        testController.stopBackgroundThread()
    }
}
