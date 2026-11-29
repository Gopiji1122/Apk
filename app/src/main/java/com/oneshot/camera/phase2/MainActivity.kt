package com.oneshot.camera.phase2

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import com.oneshot.camera.phase2.camera.CameraLifecycleManager
import com.oneshot.camera.phase2.export.Phase2ReportExporter
import com.oneshot.camera.phase2.model.*
import com.oneshot.camera.phase2.raw.NativeRawEngine
import com.oneshot.camera.phase2.raw.RawPipelineController
import com.oneshot.camera.phase2.ui.Phase2Screen
import com.oneshot.camera.phase2.ui.Phase2Theme
import com.oneshot.camera.phase2.validation.Phase15FixValidator
import java.time.Instant

class MainActivity : ComponentActivity() {

    private lateinit var lifecycleManager: CameraLifecycleManager
    private lateinit var rawController: RawPipelineController
    private lateinit var fixValidator: Phase15FixValidator
    private lateinit var exporter: Phase2ReportExporter

    private val hasPermission = mutableStateOf(false)
    private val statusBanner = mutableStateOf("Ready")
    private val isBusy = mutableStateOf(false)

    private val stage1Bmp = mutableStateOf<Bitmap?>(null)
    private val stage2Bmp = mutableStateOf<Bitmap?>(null)
    private val stage3Bmp = mutableStateOf<Bitmap?>(null)
    private val multiFrameBmp = mutableStateOf<Bitmap?>(null)
    private val stockBmp = mutableStateOf<Bitmap?>(null)

    private val rawResults = mutableStateListOf<RawDevelopmentResult>()
    private val multiFrameResults = mutableStateListOf<MultiFrameRawResult>()
    private val focusValidations = mutableStateListOf<FocusValidationEntry>()
    private val oisReports = mutableStateListOf<OisValidationReport>()
    private val burstAccountings = mutableStateListOf<BurstAccountingReport>()
    private val perfReport = mutableStateOf<PerformanceAndRecoveryReport?>(null)
    private val stockComparisons = mutableStateListOf<StockComparisonSummary>()

    @Volatile private var previewSurface: Surface? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission.value = granted }

    private val pickStockLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            runAsyncTask("Analyzing imported Stock Camera image...") {
                val imported = contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)?.copy(Bitmap.Config.ARGB_8888, false)
                }
                if (imported != null) {
                    val stockMetrics = NativeRawEngine.nativeMeasureBitmapMetrics(imported)
                    val osBmp = stage3Bmp.value
                    val osMetrics = if (osBmp != null) {
                        NativeRawEngine.nativeMeasureBitmapMetrics(osBmp)
                    } else FloatArray(5)

                    runOnUiThread {
                        stockBmp.value = imported
                        stockComparisons.add(
                            StockComparisonSummary(
                                oneShotPath = rawResults.lastOrNull()?.stage3FinalPath ?: "Not captured yet",
                                stockCameraPath = uri.toString(),
                                oneShotMeanLuma = osMetrics[0],
                                stockMeanLuma = stockMetrics[0],
                                oneShotShadowClipPct = osMetrics[1],
                                stockShadowClipPct = stockMetrics[1],
                                oneShotHighlightClipPct = osMetrics[2],
                                stockHighlightClipPct = stockMetrics[2],
                                oneShotAcutance = osMetrics[3],
                                stockAcutance = stockMetrics[3],
                                oneShotNoiseStd = osMetrics[4],
                                stockNoiseStd = stockMetrics[4]
                            )
                        )
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        lifecycleManager = CameraLifecycleManager(this) { _, msg ->
            runOnUiThread { if (!isBusy.value) statusBanner.value = msg }
        }
        rawController = RawPipelineController(this, lifecycleManager)
        fixValidator = Phase15FixValidator(this, lifecycleManager, rawController)
        exporter = Phase2ReportExporter(this)

        hasPermission.value = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission.value) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }

        val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val camIds = runCatching { cm.cameraIdList.toList() }.getOrDefault(listOf("0"))
        val deviceInfo = DeviceInfo(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            device = Build.DEVICE,
            socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL else Build.HARDWARE,
            androidVersion = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            buildDisplay = Build.DISPLAY,
            cameraIds = camIds
        )

        setContent {
            Phase2Theme {
                var selectedCamId by remember { mutableStateOf(camIds.firstOrNull() ?: "0") }

                Phase2Screen(
                    hasPermission = hasPermission.value,
                    onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    device = deviceInfo,
                    selectedCameraId = selectedCamId,
                    onSelectCamera = { newId ->
                        selectedCamId = newId
                        val s = previewSurface
                        if (hasPermission.value && s != null) {
                            runAsyncTask("Opening Cam $newId") {
                                lifecycleManager.openSessionSync(newId, StreamProfile.PREVIEW_JPEG, s)
                            }
                        }
                    },
                    statusBanner = statusBanner.value,
                    isBusy = isBusy.value,
                    stage1Bitmap = stage1Bmp.value,
                    stage2Bitmap = stage2Bmp.value,
                    stage3Bitmap = stage3Bmp.value,
                    multiFrameBitmap = multiFrameBmp.value,
                    stockBitmap = stockBmp.value,
                    rawResults = rawResults,
                    multiFrameResults = multiFrameResults,
                    focusValidations = focusValidations,
                    oisReports = oisReports,
                    burstAccountings = burstAccountings,
                    perfReport = perfReport.value,
                    stockComparisons = stockComparisons,
                    onSurfaceReady = { surf ->
                        previewSurface = surf
                        if (hasPermission.value) {
                            runAsyncTask("Starting Cam $selectedCamId preview") {
                                lifecycleManager.openSessionSync(selectedCamId, StreamProfile.PREVIEW_JPEG, surf)
                            }
                        }
                    },
                    onSurfaceDestroyed = {
                        previewSurface = null
                        lifecycleManager.commandExecutor.submit {
                            lifecycleManager.closeCameraSync("Surface destroyed")
                        }
                    },
                    onCaptureSingleRaw = { expGain, shadowLift, highComp, sharpen ->
                        runAsyncTask("Capturing & developing RAW on Cam $selectedCamId...") {
                            val res = rawController.captureAndDevelopSingleRawSync(
                                cameraId = selectedCamId,
                                previewSurface = previewSurface,
                                exposureGain = expGain,
                                shadowLift = shadowLift,
                                highlightCompress = highComp,
                                sharpenStrength = sharpen
                            )
                            val bmps = rawController.lastSceneBitmaps
                            runOnUiThread {
                                rawResults.add(res)
                                if (bmps != null) {
                                    stage1Bmp.value = bmps.stage1BasicDemosaic
                                    stage2Bmp.value = bmps.stage2ColorCorrected
                                    stage3Bmp.value = bmps.stage3FinalProcessed
                                }
                            }
                        }
                    },
                    onCaptureMultiFrameRaw = { frames ->
                        runAsyncTask("Capturing & aligning ${frames}x RAW burst on Cam $selectedCamId...") {
                            val res = rawController.captureAndProcessMultiFrameRawSync(
                                cameraId = selectedCamId,
                                frameCount = frames,
                                previewSurface = previewSurface
                            )
                            val bmps = rawController.lastSceneBitmaps
                            runOnUiThread {
                                multiFrameResults.add(res)
                                if (bmps != null) {
                                    stage3Bmp.value = bmps.stage3FinalProcessed
                                    multiFrameBmp.value = bmps.multiFrameMerged
                                }
                            }
                        }
                    },
                    onPickStockPhoto = {
                        pickStockLauncher.launch("image/*")
                    },
                    onRunP15Fixes = {
                        runAsyncTask("Running Phase 1.5 Focus, OIS & Burst Accounting Fixes...") {
                            val fList = fixValidator.validateManualFocusSync("0", previewSurface)
                            val oRep = fixValidator.validateOisSync("0", previewSurface)
                            val bRaw = fixValidator.validateBurstAccountingSync("0", "RAW_SENSOR", 5, previewSurface)
                            val bJpg = fixValidator.validateBurstAccountingSync("0", "JPEG", 5, previewSurface)
                            runOnUiThread {
                                focusValidations.clear()
                                focusValidations.addAll(fList)
                                oisReports.clear()
                                oisReports.add(oRep)
                                burstAccountings.clear()
                                burstAccountings.add(bRaw)
                                burstAccountings.add(bJpg)
                            }
                        }
                    },
                    onRunPerfRecovery = {
                        runAsyncTask("Running Rear 12MP + Front 4MP Perf, Thermal & DNG Recovery...") {
                            val p = fixValidator.runPerformanceAndRecoverySuiteSync(previewSurface)
                            runOnUiThread { perfReport.value = p }
                        }
                    },
                    onExportAll = {
                        runAsyncTask("Exporting Phase 2 JSON & TXT reports...") {
                            val report = Phase2FullDiagnosticReport(
                                generatedAtIso = Instant.now().toString(),
                                device = deviceInfo,
                                rawDevelopments = rawResults.toList(),
                                multiFrameResults = multiFrameResults.toList(),
                                focusValidations = focusValidations.toList(),
                                oisReports = oisReports.toList(),
                                burstAccountings = burstAccountings.toList(),
                                performanceReport = perfReport.value,
                                stockComparisons = stockComparisons.toList()
                            )
                            val saved = exporter.exportAll(report)
                            runOnUiThread {
                                statusBanner.value = "Exported ${saved.size} reports to Downloads/OneShotCamera/Phase2/Reports/"
                            }
                        }
                    }
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        lifecycleManager.commandExecutor.submit {
            lifecycleManager.closeCameraSync("onPause background transition")
        }
    }

    private fun runAsyncTask(label: String, block: () -> Unit) {
        if (isBusy.value) return
        isBusy.value = true
        statusBanner.value = label
        lifecycleManager.commandExecutor.submit {
            try {
                block()
                runOnUiThread {
                    if (statusBanner.value == label) statusBanner.value = "Done: $label"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusBanner.value = "Error: ${e.cause?.message ?: e.message}"
                }
            } finally {
                runOnUiThread { isBusy.value = false }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        lifecycleManager.shutdownExecutors()
    }
}
