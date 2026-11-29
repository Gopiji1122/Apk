package com.oneshot.camera.phase15

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Bundle
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import com.oneshot.camera.phase15.camera.CameraLifecycleManager
import com.oneshot.camera.phase15.export.Phase15ReportExporter
import com.oneshot.camera.phase15.model.*
import com.oneshot.camera.phase15.ui.Phase15Screen
import com.oneshot.camera.phase15.ui.Phase15Theme
import com.oneshot.camera.phase15.validation.BurstCaptureTester
import com.oneshot.camera.phase15.validation.ManualControlTester
import com.oneshot.camera.phase15.validation.RawValidator
import com.oneshot.camera.phase15.validation.ReliabilityPerfTester
import java.time.Instant

class MainActivity : ComponentActivity() {

    private lateinit var lifecycleManager: CameraLifecycleManager
    private lateinit var rawValidator: RawValidator
    private lateinit var manualTester: ManualControlTester
    private lateinit var burstTester: BurstCaptureTester
    private lateinit var reliabilityTester: ReliabilityPerfTester
    private lateinit var exporter: Phase15ReportExporter

    private val hasPermission = mutableStateOf(false)
    private val lifecycleState = mutableStateOf(CameraLifecycleState.CLOSED)
    private val statusBanner = mutableStateOf("Ready")
    private val isBusy = mutableStateOf(false)

    private val lifecycleLogs = mutableStateListOf<LifecycleLogEntry>()
    private val rawValidations = mutableStateListOf<RawValidationReport>()
    private val manualChecks = mutableStateListOf<ManualControlCheckItem>()
    private val burstReports = mutableStateListOf<BurstTestReport>()
    private val reliabilityReports = mutableStateListOf<ReliabilityAndPerfReport>()

    @Volatile private var previewSurface: Surface? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission.value = granted
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        lifecycleManager = CameraLifecycleManager(
            context = this,
            onStateChanged = { st, msg ->
                runOnUiThread {
                    lifecycleState.value = st
                    if (!isBusy.value) statusBanner.value = msg
                }
            },
            onLifecycleLog = { entry ->
                runOnUiThread { lifecycleLogs.add(entry) }
            }
        )
        rawValidator = RawValidator(this, lifecycleManager)
        manualTester = ManualControlTester(lifecycleManager)
        burstTester = BurstCaptureTester(this, lifecycleManager)
        reliabilityTester = ReliabilityPerfTester(this, lifecycleManager)
        exporter = Phase15ReportExporter(this)

        hasPermission.value = ContextCompat.checkSelfPermission(
            this, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission.value) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }

        val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val camIds = runCatching { cm.cameraIdList.toList() }.getOrDefault(listOf("0"))
        val deviceSummary = DeviceSummary(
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
            Phase15Theme {
                var selectedCamId by remember { mutableStateOf(camIds.firstOrNull() ?: "0") }

                Phase15Screen(
                    hasPermission = hasPermission.value,
                    onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    device = deviceSummary,
                    selectedCameraId = selectedCamId,
                    onSelectCamera = { newId ->
                        selectedCamId = newId
                        val surf = previewSurface
                        if (hasPermission.value && surf != null) {
                            runAsyncTask("Switching to Cam $newId") {
                                lifecycleManager.openSessionSync(newId, StreamProfile.PREVIEW_JPEG, surf)
                            }
                        }
                    },
                    lifecycleState = lifecycleState.value,
                    statusBanner = statusBanner.value,
                    isBusy = isBusy.value,
                    lifecycleLogs = lifecycleLogs,
                    rawValidations = rawValidations,
                    manualChecks = manualChecks,
                    burstReports = burstReports,
                    reliabilityReports = reliabilityReports,
                    onSurfaceReady = { surf ->
                        previewSurface = surf
                        if (hasPermission.value) {
                            runAsyncTask("Opening Cam $selectedCamId preview") {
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
                    onValidateRaw = { targetCam ->
                        runAsyncTask("Validating RAW & DNG on Cam $targetCam...") {
                            val rep = rawValidator.validateCameraRawSync(targetCam, previewSurface)
                            runOnUiThread {
                                rawValidations.removeAll { it.cameraId == targetCam }
                                rawValidations.add(rep)
                            }
                            // Re-open originally selected camera if different
                            if (targetCam != selectedCamId) {
                                lifecycleManager.openSessionSync(selectedCamId, StreamProfile.PREVIEW_JPEG, previewSurface)
                            }
                        }
                    },
                    onRunManualSuite = {
                        runAsyncTask("Running manual control verification on Cam $selectedCamId...") {
                            val items = manualTester.runFullManualSuiteSync(selectedCamId, previewSurface)
                            runOnUiThread {
                                manualChecks.removeAll { it.cameraId == selectedCamId }
                                manualChecks.addAll(items)
                            }
                        }
                    },
                    onRunBurst = { streamType, frames ->
                        runAsyncTask("Running $streamType ${frames}x burst on Cam $selectedCamId...") {
                            val rep = burstTester.runBurstSync(selectedCamId, streamType, frames, previewSurface)
                            runOnUiThread { burstReports.add(rep) }
                        }
                    },
                    onRunReliabilityPerf = {
                        runAsyncTask("Running 5x Open/Close + 20-cycle stability on Cam $selectedCamId...") {
                            val rep = reliabilityTester.runFullReliabilityAndPerfSync(selectedCamId, previewSurface)
                            runOnUiThread {
                                reliabilityReports.removeAll { it.cameraId == selectedCamId }
                                reliabilityReports.add(rep)
                            }
                        }
                    },
                    onRunFullAutomatedSweep = {
                        runAsyncTask("Running Full Phase 1.5 Automated Validation Suite...") {
                            // 1. Validate Rear Cam 0 & Front Cam 1 RAW
                            for (cid in camIds) {
                                runOnUiThread { statusBanner.value = "Step 1/4: RAW validation Cam $cid..." }
                                val r = rawValidator.validateCameraRawSync(cid, previewSurface)
                                runOnUiThread {
                                    rawValidations.removeAll { it.cameraId == cid }
                                    rawValidations.add(r)
                                }
                            }
                            // 2. Manual controls on Cam 0
                            runOnUiThread { statusBanner.value = "Step 2/4: Manual controls Cam 0..." }
                            val manualItems = manualTester.runFullManualSuiteSync("0", previewSurface)
                            runOnUiThread {
                                manualChecks.clear()
                                manualChecks.addAll(manualItems)
                            }
                            // 3. Burst suite on Cam 0
                            val burstSpecs = listOf(
                                "JPEG" to 3,
                                "JPEG" to 5,
                                "JPEG" to 8,
                                "YUV_420_888" to 3,
                                "YUV_420_888" to 5,
                                "RAW_SENSOR" to 3,
                                "RAW_SENSOR" to 5
                            )
                            for ((fmt, cnt) in burstSpecs) {
                                runOnUiThread { statusBanner.value = "Step 3/4: Burst $fmt ${cnt}x on Cam 0..." }
                                val b = burstTester.runBurstSync("0", fmt, cnt, previewSurface)
                                runOnUiThread { burstReports.add(b) }
                            }
                            // 4. Reliability & 20-cycle perf on Cam 0
                            runOnUiThread { statusBanner.value = "Step 4/4: Reliability & 20-cycle perf on Cam 0..." }
                            val perf = reliabilityTester.runFullReliabilityAndPerfSync("0", previewSurface)
                            runOnUiThread {
                                reliabilityReports.removeAll { it.cameraId == "0" }
                                reliabilityReports.add(perf)
                                selectedCamId = "0"
                            }
                        }
                    },
                    onExportAll = {
                        runAsyncTask("Exporting all Phase 1.5 reports...") {
                            val artifacts = buildList {
                                rawValidations.filter { it.dngSaved }.forEach { add(it.dngFileName) }
                                burstReports.forEach { addAll(it.savedFiles) }
                            }
                            val report = Phase15FullReport(
                                generatedAtIso = Instant.now().toString(),
                                device = deviceSummary,
                                lifecycleLogs = lifecycleLogs.toList(),
                                rawValidations = rawValidations.toList(),
                                manualControlChecks = manualChecks.toList(),
                                burstReports = burstReports.toList(),
                                reliabilityReports = reliabilityReports.toList(),
                                capturedArtifacts = artifacts
                            )
                            val paths = exporter.exportAllReports(report)
                            runOnUiThread {
                                statusBanner.value = "Exported ${paths.size} reports to Downloads/OneShotCamera/Phase1_5/"
                            }
                        }
                    }
                )
            }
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
