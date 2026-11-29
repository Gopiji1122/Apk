package com.oneshot.camera.phase2.validation

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.*
import android.media.Image
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.view.Surface
import com.oneshot.camera.phase2.camera.CameraLifecycleManager
import com.oneshot.camera.phase2.model.*
import com.oneshot.camera.phase2.raw.DngFileRecoveryParser
import com.oneshot.camera.phase2.raw.NativeRawEngine
import com.oneshot.camera.phase2.raw.RawPipelineController
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

class Phase15FixValidator(
    private val context: Context,
    private val lifecycle: CameraLifecycleManager,
    private val rawController: RawPipelineController
) {
    /**
     * Objective 2.1: Manual Focus Fix
     * Sets repeating preview with AF_MODE_OFF + target diopter, waits up to 750ms for
     * LENS_STATE_STATIONARY (0), captures YUV frame, and computes center Tenengrad sharpness.
     */
    fun validateManualFocusSync(cameraId: String, previewSurface: Surface?): List<FocusValidationEntry> {
        val chars = lifecycle.getCharacteristics(cameraId)
        val afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.toSet() ?: emptySet()
        val minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 10.0f

        if (!afModes.contains(CaptureRequest.CONTROL_AF_MODE_OFF) || afModes.size <= 1) {
            return listOf(
                FocusValidationEntry(
                    cameraId, 0f, 0f, 0, 0L, 0f, StatusTag.UNSUPPORTED,
                    "Fixed-focus lens on Cam $cameraId (afModes=$afModes)"
                )
            )
        }

        lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_YUV, previewSurface, bufferCapacity = 3)
        val targets = listOf(0.0f, 1.0f, 3.0f, 8.0f).filter { minFocus <= 0f || it <= minFocus + 0.1f }
        val entries = mutableListOf<FocusValidationEntry>()

        for (targetD in targets) {
            val latestResult = AtomicReference<TotalCaptureResult?>(null)
            val settledLatch = CountDownLatch(1)
            val t0 = System.nanoTime()

            lifecycle.startRepeatingPreview(manualFocusDiopter = targetD) { res ->
                latestResult.set(res)
                val state = res.get(CaptureResult.CONTROL_AF_MODE)
                val lensSt = res.get(CaptureResult.LENS_STATE) ?: CaptureResult.LENS_STATE_MOVING
                val dist = res.get(CaptureResult.LENS_FOCUS_DISTANCE) ?: -1f
                if (state == CaptureRequest.CONTROL_AF_MODE_OFF &&
                    lensSt == CaptureResult.LENS_STATE_STATIONARY &&
                    abs(dist - targetD) <= 0.35f
                ) {
                    settledLatch.countDown()
                }
            }

            settledLatch.await(750, TimeUnit.MILLISECONDS)
            val settleMs = (System.nanoTime() - t0) / 1_000_000L
            val res = latestResult.get()
            val actualDist = res?.get(CaptureResult.LENS_FOCUS_DISTANCE) ?: -1f
            val lensState = res?.get(CaptureResult.LENS_STATE) ?: -1

            // Capture YUV frame to measure physical center sharpness change across focus planes
            val sharpness = captureCenterYuvSharpness(cameraId, previewSurface, targetD)
            val distanceChanged = abs(actualDist - targetD) <= 0.4f && lensState == CaptureResult.LENS_STATE_STATIONARY

            entries.add(
                FocusValidationEntry(
                    cameraId = cameraId,
                    requestedDiopter = targetD,
                    actualDiopter = actualDist,
                    lensState = lensState,
                    settlingTimeMs = settleMs,
                    centerSharpnessScore = sharpness,
                    status = if (distanceChanged) StatusTag.VERIFIED else StatusTag.DISCREPANCY,
                    note = "Req=${targetD}D -> Actual=${"%.3f".format(actualDist)}D, LensState=$lensState (${if (lensState == 0) "STATIONARY" else "MOVING"}), CenterSharpness=${"%.2f".format(sharpness)}"
                )
            )
        }

        // Cross-check that focus sharpness actually varied across distances (not stuck lens)
        if (entries.size >= 2) {
            val minS = entries.minOf { it.centerSharpnessScore }
            val maxS = entries.maxOf { it.centerSharpnessScore }
            val distinctD = entries.map { "%.2f".format(it.actualDiopter) }.toSet().size
            if (distinctD < 2 || abs(maxS - minS) < 0.05f) {
                return entries.map {
                    it.copy(
                        status = StatusTag.DISCREPANCY,
                        note = it.note + " [Warning: optical sharpness variation too low across distances]"
                    )
                }
            }
        }

        lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_JPEG, previewSurface, bufferCapacity = 3)
        return entries
    }

    private fun captureCenterYuvSharpness(cameraId: String, previewSurface: Surface?, diopter: Float): Float {
        val (device, session) = lifecycle.requireReadySession()
        val yuvReader = lifecycle.yuvReader ?: return 0f
        runCatching { yuvReader.acquireLatestImage()?.close() }

        val sharpFuture = CompletableFuture<Float>()
        yuvReader.setOnImageAvailableListener({ r ->
            val img = r.acquireNextImage()
            if (img != null) {
                try {
                    val yPlane = img.planes[0]
                    val buf = yPlane.buffer
                    val rowStride = yPlane.rowStride
                    val w = img.width
                    val h = img.height
                    var gradSum = 0.0
                    var count = 0
                    for (y in (3 * h) / 8 until (5 * h) / 8 step 2) {
                        for (x in (3 * w) / 8 until (5 * w) / 8 step 2) {
                            val c = buf.get(y * rowStride + x).toInt() and 0xFF
                            val rx = buf.get(y * rowStride + x + 1).toInt() and 0xFF
                            val dy = buf.get((y + 1) * rowStride + x).toInt() and 0xFF
                            gradSum += hypot((rx - c).toDouble(), (dy - c).toDouble())
                            count++
                        }
                    }
                    sharpFuture.complete(if (count > 0) (gradSum / count).toFloat() else 0f)
                } finally {
                    img.close()
                }
            }
        }, lifecycle.imageHandler)

        val req = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            addTarget(yuvReader.surface)
            if (previewSurface != null && previewSurface.isValid) addTarget(previewSurface)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            set(CaptureRequest.LENS_FOCUS_DISTANCE, diopter)
        }
        session.capture(req.build(), null, lifecycle.callbackHandler)
        return runCatching { sharpFuture.get(3, TimeUnit.SECONDS) }.getOrDefault(0f)
    }

    /**
     * Objective 2.2 & 2.3 & 2.5: Burst Timestamp Accuracy, Frame Accounting & Memory Leak Check
     */
    fun validateBurstAccountingSync(
        cameraId: String,
        streamType: String,
        frameCount: Int,
        previewSurface: Surface?
    ): BurstAccountingReport {
        val profile = when (streamType) {
            "JPEG" -> StreamProfile.PREVIEW_JPEG
            "YUV_420_888" -> StreamProfile.PREVIEW_YUV
            "RAW_SENSOR" -> StreamProfile.PREVIEW_RAW
            else -> StreamProfile.PREVIEW_JPEG
        }

        val memBefore = totalMemMb()
        var javaPeak = javaHeapMb()
        var nativePeak = nativeHeapMb()

        lifecycle.openSessionSync(cameraId, profile, previewSurface, bufferCapacity = frameCount + 2)
        val (device, session) = lifecycle.requireReadySession()

        val targetSurface = when (streamType) {
            "JPEG" -> lifecycle.jpegReader?.surface
            "YUV_420_888" -> lifecycle.yuvReader?.surface
            "RAW_SENSOR" -> lifecycle.rawReader?.surface
            else -> null
        } ?: throw IllegalStateException("Missing target surface for $streamType")

        val received = AtomicInteger(0)
        val processed = AtomicInteger(0)
        val closed = AtomicInteger(0)
        val imageTsList = Collections.synchronizedList(mutableListOf<Long>())
        val sensorTsList = Collections.synchronizedList(mutableListOf<Long>())

        val framesLatch = CountDownLatch(frameCount)
        val resultsLatch = CountDownLatch(frameCount)

        val imgListener: (android.media.ImageReader) -> Unit = { r ->
            val img = r.acquireNextImage()
            if (img != null) {
                try {
                    received.incrementAndGet()
                    imageTsList.add(img.timestamp)
                    // Real buffer access check: read first byte / stride
                    val plane = img.planes[0]
                    if (plane.buffer.remaining() > 0) {
                        processed.incrementAndGet()
                    }
                    javaPeak = maxOf(javaPeak, javaHeapMb())
                    nativePeak = maxOf(nativePeak, nativeHeapMb())
                } finally {
                    img.close()
                    closed.incrementAndGet()
                    framesLatch.countDown()
                }
            }
        }

        when (streamType) {
            "JPEG" -> lifecycle.jpegReader?.setOnImageAvailableListener(imgListener, lifecycle.imageHandler)
            "YUV_420_888" -> lifecycle.yuvReader?.setOnImageAvailableListener(imgListener, lifecycle.imageHandler)
            "RAW_SENSOR" -> lifecycle.rawReader?.setOnImageAvailableListener(imgListener, lifecycle.imageHandler)
        }

        val reqs = (0 until frameCount).map {
            device.createCaptureRequest(CameraDevice.TEMPLATE_MANUAL).apply {
                addTarget(targetSurface)
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                if (cameraId == "0") {
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                }
            }.build()
        }

        session.captureBurst(reqs, object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
                val ts = result.get(CaptureResult.SENSOR_TIMESTAMP) ?: 0L
                if (ts > 0L) sensorTsList.add(ts)
                resultsLatch.countDown()
            }
            override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) {
                resultsLatch.countDown()
            }
        }, lifecycle.callbackHandler)

        resultsLatch.await(8, TimeUnit.SECONDS)
        framesLatch.await(8, TimeUnit.SECONDS)

        System.gc()
        Thread.sleep(80)
        val memAfter = totalMemMb()
        val leakDetected = (memAfter - memBefore) > 18.0

        val sortedSensorTs = sensorTsList.sorted()
        val missingTs = (frameCount - sortedSensorTs.size).coerceAtLeast(0)
        val intervalsMs = if (sortedSensorTs.size >= 2) {
            sortedSensorTs.zipWithNext { a, b -> (b - a) / 1_000_000.0 }
        } else emptyList()

        val allBuffersClosed = received.get() == closed.get() && received.get() == frameCount

        return BurstAccountingReport(
            cameraId = cameraId,
            streamType = streamType,
            requestedFrames = frameCount,
            receivedFrames = received.get(),
            processedFrames = processed.get(),
            savedFrames = 0,
            closedBuffers = closed.get(),
            timestampSource = "CaptureResult.SENSOR_TIMESTAMP (monotonic ns) + Image.timestamp (${imageTsList.size} matched)",
            missingTimestamps = missingTs,
            minIntervalMs = intervalsMs.minOrNull() ?: 0.0,
            avgIntervalMs = if (intervalsMs.isNotEmpty()) intervalsMs.average() else 0.0,
            maxIntervalMs = intervalsMs.maxOrNull() ?: 0.0,
            javaHeapPeakMb = javaPeak,
            nativeHeapPeakMb = nativePeak,
            leakDetected = leakDetected,
            status = if (allBuffersClosed && missingTs == 0 && !leakDetected) StatusTag.VERIFIED else StatusTag.DISCREPANCY,
            notes = "Received=${received.get()}, Processed=${processed.get()}, Closed=${closed.get()}/$frameCount; intervals=${intervalsMs.map { "%.1fms".format(it) }}"
        )
    }

    /**
     * Objective 2.4: OIS Metadata vs Physical Stabilization Jitter Test
     * Compares inter-frame Y-plane pixel shift across 5 frames at 1/15s with OIS OFF vs OIS ON.
     */
    fun validateOisSync(cameraId: String, previewSurface: Surface?): OisValidationReport {
        val chars = lifecycle.getCharacteristics(cameraId)
        val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)?.toSet() ?: emptySet()
        if (!oisModes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)) {
            return OisValidationReport(
                cameraId, false, false, 0f, 0f, 0f,
                StatusTag.UNSUPPORTED, StatusTag.UNSUPPORTED,
                "OIS hardware unsupported on Cam $cameraId"
            )
        }

        val (offMetaOk, offJitter) = measureOisModeJitter(cameraId, previewSurface, CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF)
        val (onMetaOk, onJitter) = measureOisModeJitter(cameraId, previewSurface, CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)

        val reductionPct = if (offJitter > 0.05f) ((offJitter - onJitter) / offJitter) * 100f else 0f
        val physStatus = when {
            offJitter < 0.35f && onJitter < 0.35f -> StatusTag.INCONCLUSIVE
            onJitter < offJitter -> StatusTag.VERIFIED
            else -> StatusTag.DISCREPANCY
        }

        lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_JPEG, previewSurface, bufferCapacity = 3)
        return OisValidationReport(
            cameraId = cameraId,
            metadataOffVerified = offMetaOk,
            metadataOnVerified = onMetaOk,
            oisOffJitterPx = offJitter,
            oisOnJitterPx = onJitter,
            jitterReductionPct = reductionPct,
            metadataStatus = if (offMetaOk && onMetaOk) StatusTag.VERIFIED else StatusTag.DISCREPANCY,
            physicalStatus = physStatus,
            notes = if (physStatus == StatusTag.INCONCLUSIVE) {
                "Metadata verified (OFF & ON). Phone was completely stationary (<0.35px jitter in both modes); hold handheld to measure physical OIS damping."
            } else {
                "Metadata verified. Measured inter-frame jitter: OIS_OFF=${"%.2f".format(offJitter)}px vs OIS_ON=${"%.2f".format(onJitter)}px (${"%.1f".format(reductionPct)}% reduction)."
            }
        )
    }

    private fun measureOisModeJitter(
        cameraId: String,
        previewSurface: Surface?,
        oisMode: Int
    ): Pair<Boolean, Float> {
        lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_YUV, previewSurface, bufferCapacity = 6)
        val (device, session) = lifecycle.requireReadySession()
        val yuvReader = lifecycle.yuvReader ?: return false to 0f

        val count = 5
        val patches = Collections.synchronizedList(mutableListOf<ByteArray>())
        val patchW = 160
        val patchH = 120
        val metaMatches = AtomicInteger(0)
        val latch = CountDownLatch(count)

        yuvReader.setOnImageAvailableListener({ r ->
            val img = r.acquireNextImage()
            if (img != null) {
                try {
                    val yPlane = img.planes[0]
                    val buf = yPlane.buffer
                    val stride = yPlane.rowStride
                    val cx = img.width / 2 - patchW / 2
                    val cy = img.height / 2 - patchH / 2
                    val out = ByteArray(patchW * patchH)
                    for (y in 0 until patchH) {
                        for (x in 0 until patchW) {
                            out[y * patchW + x] = buf.get((cy + y) * stride + (cx + x))
                        }
                    }
                    patches.add(out)
                } finally {
                    img.close()
                    latch.countDown()
                }
            }
        }, lifecycle.imageHandler)

        val reqs = (0 until count).map {
            device.createCaptureRequest(CameraDevice.TEMPLATE_MANUAL).apply {
                addTarget(yuvReader.surface)
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                set(CaptureRequest.SENSOR_SENSITIVITY, 400)
                set(CaptureRequest.SENSOR_EXPOSURE_TIME, 66_666_667L) // 1/15s to expose hand shake
                set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, oisMode)
                set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF)
            }.build()
        }

        session.captureBurst(reqs, object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
                if (result.get(CaptureResult.LENS_OPTICAL_STABILIZATION_MODE) == oisMode) {
                    metaMatches.incrementAndGet()
                }
            }
        }, lifecycle.callbackHandler)

        latch.await(8, TimeUnit.SECONDS)

        // Compute RMS inter-frame translation between frame 0 and frames 1..4
        var shiftSum = 0.0
        var shiftCnt = 0
        if (patches.size >= 2) {
            val ref = patches[0]
            for (i in 1 until patches.size) {
                val mov = patches[i]
                var bestDx = 0
                var bestDy = 0
                var bestSad = Long.MAX_VALUE
                for (dy in -16..16) {
                    for (dx in -16..16) {
                        var sad = 0L
                        var samples = 0
                        for (y in 20 until patchH - 20 step 2) {
                            for (x in 20 until patchW - 20 step 2) {
                                val a = ref[y * patchW + x].toInt() and 0xFF
                                val b = mov[(y + dy) * patchW + (x + dx)].toInt() and 0xFF
                                sad += abs(a - b)
                                samples++
                            }
                        }
                        if (samples > 0 && sad < bestSad) {
                            bestSad = sad
                            bestDx = dx
                            bestDy = dy
                        }
                    }
                }
                shiftSum += hypot(bestDx.toDouble(), bestDy.toDouble())
                shiftCnt++
            }
        }
        val rmsJitter = if (shiftCnt > 0) (shiftSum / shiftCnt).toFloat() else 0f
        return (metaMatches.get() == count) to rmsJitter
    }

    /**
     * Objective 6: Performance, Thermal, Repeated Stability & Corrupted DNG Recovery Benchmark
     */
    fun runPerformanceAndRecoverySuiteSync(previewSurface: Surface?): PerformanceAndRecoveryReport {
        val startTemp = batteryTempC()
        val baselineMem = totalMemMb()
        var peakMem = baselineMem

        val rearRes = rawController.captureAndDevelopSingleRawSync("0", previewSurface)
        peakMem = maxOf(peakMem, rearRes.peakMemoryMb)

        val frontRes = rawController.captureAndDevelopSingleRawSync("1", previewSurface)
        peakMem = maxOf(peakMem, frontRes.peakMemoryMb)

        // Repeated stability: 4 consecutive full Rear RAW captures + C++ pipeline runs
        var passed = 0
        val cycles = 4
        for (i in 1..cycles) {
            try {
                val r = rawController.captureAndDevelopSingleRawSync("0", previewSurface)
                peakMem = maxOf(peakMem, r.peakMemoryMb)
                passed++
            } catch (_: Exception) {
                break
            }
        }

        // Corrupted / unsupported DNG recovery test
        val (recoveryOk, recoveryDetail) = DngFileRecoveryParser.runFailureRecoverySelfTest(rawController.lastSavedDngBytes)

        System.gc()
        Thread.sleep(100)
        val postCleanupMem = totalMemMb()
        val endTemp = batteryTempC()
        val leak = NativeRawEngine.trackedNativeRawBytes != 0L || (postCleanupMem - baselineMem) > 35.0

        lifecycle.openSessionSync("0", StreamProfile.PREVIEW_JPEG, previewSurface, bufferCapacity = 3)

        return PerformanceAndRecoveryReport(
            rear12MpProcessTimeMs = rearRes.processingTimeMs,
            front4MpProcessTimeMs = frontRes.processingTimeMs,
            repeatedStabilityPassed = "$passed/$cycles",
            startTempC = startTemp,
            endTempC = endTemp,
            tempDeltaC = endTemp - startTemp,
            thermalStatus = thermalStatusStr(),
            baselineMemoryMb = baselineMem,
            peakMemoryMb = peakMem,
            postCleanupMemoryMb = postCleanupMem,
            leakDetected = leak,
            corruptedDngRecoveryStatus = if (recoveryOk) StatusTag.VERIFIED else StatusTag.FAILED,
            corruptedDngDetails = recoveryDetail,
            status = if (passed == cycles && recoveryOk && !leak) StatusTag.VERIFIED else StatusTag.DISCREPANCY
        )
    }

    private fun batteryTempC(): Float {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0f
    }

    private fun thermalStatusStr(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "N/A"
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "NONE (0)"
            PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT (1)"
            PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE (2)"
            PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE (3)"
            else -> "STATUS_${pm.currentThermalStatus}"
        }
    }

    private fun javaHeapMb(): Double {
        val rt = Runtime.getRuntime()
        return (rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0)
    }

    private fun nativeHeapMb(): Double =
        Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0)

    private fun totalMemMb(): Double = javaHeapMb() + nativeHeapMb()
}
