package com.oneshot.camera.phase15.validation

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.*
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.view.Surface
import com.oneshot.camera.phase15.camera.CameraLifecycleManager
import com.oneshot.camera.phase15.model.ReliabilityAndPerfReport
import com.oneshot.camera.phase15.model.StreamProfile
import com.oneshot.camera.phase15.model.ValidationStatus
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class ReliabilityPerfTester(
    private val context: Context,
    private val lifecycle: CameraLifecycleManager
) {
    fun runFullReliabilityAndPerfSync(
        cameraId: String,
        previewSurface: Surface?,
        openCloseCycles: Int = 5,
        consecutiveCaptures: Int = 20
    ): ReliabilityAndPerfReport {
        val startTemp = readBatteryTempC()
        val baselineMem = totalAppMemoryMb()
        var peakMem = baselineMem

        // 1. Repeated Open/Close Reliability (verifies zero lock timeouts & zero closed-device errors)
        val openTimes = mutableListOf<Long>()
        val closeTimes = mutableListOf<Long>()
        var openClosePassed = 0

        for (i in 1..openCloseCycles) {
            try {
                val (openMs, _) = lifecycle.openSessionSync(
                    cameraId = cameraId,
                    profile = StreamProfile.PREVIEW_JPEG,
                    previewSurface = previewSurface,
                    bufferCapacity = 3
                )
                openTimes.add(openMs)
                Thread.sleep(120)
                val closeMs = lifecycle.closeCameraSync("Reliability cycle $i/$openCloseCycles")
                closeTimes.add(closeMs)
                openClosePassed++
                peakMem = maxOf(peakMem, totalAppMemoryMb())
            } catch (_: Exception) {
                lifecycle.closeCameraSync("Recovering failed cycle $i")
            }
        }

        // 2. Re-open for Preview FPS & Capture Latency & 20-Cycle Consecutive Stability
        lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_JPEG, previewSurface, bufferCapacity = 4)
        val (previewFrames, previewFps) = lifecycle.measurePreviewFpsSync(2500L)

        // Single capture latency
        val singleLatencyMs = measureSingleJpegLatency(cameraId, previewSurface)
        peakMem = maxOf(peakMem, totalAppMemoryMb())

        // 3. 20 Consecutive Capture Cycles
        val cycleLatencies = mutableListOf<Long>()
        var consecutivePassed = 0
        for (c in 1..consecutiveCaptures) {
            try {
                val lat = measureSingleJpegLatency(cameraId, previewSurface)
                cycleLatencies.add(lat)
                consecutivePassed++
                peakMem = maxOf(peakMem, totalAppMemoryMb())
            } catch (_: Exception) {
                break
            }
        }

        val endTemp = readBatteryTempC()
        val thermalStr = readThermalStatus()

        val avgOpen = if (openTimes.isNotEmpty()) openTimes.average() else 0.0
        val avgClose = if (closeTimes.isNotEmpty()) closeTimes.average() else 0.0
        val avgCycleLat = if (cycleLatencies.isNotEmpty()) cycleLatencies.average() else 0.0
        val maxCycleLat = cycleLatencies.maxOrNull() ?: 0L

        val allOk = openClosePassed == openCloseCycles && consecutivePassed == consecutiveCaptures

        return ReliabilityAndPerfReport(
            cameraId = cameraId,
            openCloseCyclesRequested = openCloseCycles,
            openCloseCyclesPassed = openClosePassed,
            openTimesMs = openTimes,
            closeTimesMs = closeTimes,
            avgOpenMs = avgOpen,
            avgCloseMs = avgClose,
            measuredPreviewFps = previewFps,
            previewFramesCounted = previewFrames,
            singleCaptureLatencyMs = singleLatencyMs,
            consecutiveCyclesRequested = consecutiveCaptures,
            consecutiveCyclesPassed = consecutivePassed,
            consecutiveAvgLatencyMs = avgCycleLat,
            consecutiveMaxLatencyMs = maxCycleLat,
            startTempC = startTemp,
            endTempC = endTemp,
            tempDeltaC = endTemp - startTemp,
            thermalStatus = thermalStr,
            baselineMemoryMb = baselineMem,
            peakMemoryMb = peakMem,
            status = if (allOk) ValidationStatus.VERIFIED else ValidationStatus.FAILED,
            notes = "Open/Close $openClosePassed/$openCloseCycles (avg ${"%.1f".format(avgOpen)}ms open, ${"%.1f".format(avgClose)}ms close); Consecutive $consecutivePassed/$consecutiveCaptures (avg ${"%.1f".format(avgCycleLat)}ms)."
        )
    }

    private fun measureSingleJpegLatency(cameraId: String, previewSurface: Surface?): Long {
        val (device, session) = lifecycle.requireReadySession()
        val reader = lifecycle.jpegReader ?: throw IllegalStateException("JPEG reader not ready")

        runCatching { reader.acquireLatestImage()?.close() }
        val imgDone = CompletableFuture<Boolean>()
        reader.setOnImageAvailableListener({ r ->
            runCatching { r.acquireLatestImage()?.close() }
            imgDone.complete(true)
        }, lifecycle.imageExecutor)

        val metaDone = CompletableFuture<TotalCaptureResult>()
        val t0 = System.nanoTime()

        val req = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            addTarget(reader.surface)
            if (previewSurface != null && previewSurface.isValid) {
                addTarget(previewSurface)
            }
            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            if (cameraId == "0") {
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            }
            set(CaptureRequest.JPEG_QUALITY, 95.toByte())
        }

        session.capture(req.build(), object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(
                s: CameraCaptureSession,
                r: CaptureRequest,
                result: TotalCaptureResult
            ) {
                metaDone.complete(result)
            }

            override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) {
                metaDone.completeExceptionally(IllegalStateException("Capture failed ${f.reason}"))
            }
        }, lifecycle.callbackExecutor)

        metaDone.get(4, TimeUnit.SECONDS)
        imgDone.get(4, TimeUnit.SECONDS)
        return (System.nanoTime() - t0) / 1_000_000L
    }

    private fun readBatteryTempC(): Float {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        return tenths / 10.0f
    }

    private fun readThermalStatus(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return "Unavailable (API < 29)"
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return when (pm.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "NONE (0)"
            PowerManager.THERMAL_STATUS_LIGHT -> "LIGHT (1)"
            PowerManager.THERMAL_STATUS_MODERATE -> "MODERATE (2)"
            PowerManager.THERMAL_STATUS_SEVERE -> "SEVERE (3)"
            PowerManager.THERMAL_STATUS_CRITICAL -> "CRITICAL (4)"
            PowerManager.THERMAL_STATUS_EMERGENCY -> "EMERGENCY (5)"
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "SHUTDOWN (6)"
            else -> "STATUS_${pm.currentThermalStatus}"
        }
    }

    private fun totalAppMemoryMb(): Double {
        val rt = Runtime.getRuntime()
        val javaUsed = rt.totalMemory() - rt.freeMemory()
        val nativeUsed = Debug.getNativeHeapAllocatedSize()
        return (javaUsed + nativeUsed) / (1024.0 * 1024.0)
    }
}
