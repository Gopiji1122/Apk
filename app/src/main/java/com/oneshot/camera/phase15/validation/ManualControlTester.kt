package com.oneshot.camera.phase15.validation

import android.hardware.camera2.*
import android.hardware.camera2.params.RggbChannelVector
import android.view.Surface
import com.oneshot.camera.phase15.camera.CameraLifecycleManager
import com.oneshot.camera.phase15.model.ManualControlCheckItem
import com.oneshot.camera.phase15.model.StreamProfile
import com.oneshot.camera.phase15.model.ValidationStatus
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class ManualControlTester(private val lifecycle: CameraLifecycleManager) {

    fun runFullManualSuiteSync(cameraId: String, previewSurface: Surface?): List<ManualControlCheckItem> {
        lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_JPEG, previewSurface, bufferCapacity = 3)
        val chars = lifecycle.getCharacteristics(cameraId)
        val results = mutableListOf<ManualControlCheckItem>()

        // 1. ISO Sensitivity Verification (100, 200, 400, 800, 1600)
        val isoRange = chars.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val testIsos = listOf(100, 200, 400, 800, 1600)
        for (targetIso in testIsos) {
            if (isoRange == null || !isoRange.contains(targetIso)) {
                results.add(
                    ManualControlCheckItem(
                        cameraId, "ISO", "ISO $targetIso", "$targetIso",
                        "Out of range ($isoRange)", "N/A", ValidationStatus.UNSUPPORTED
                    )
                )
                continue
            }
            val res = captureWithCustomRequest(cameraId, previewSurface) {
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                set(CaptureRequest.SENSOR_SENSITIVITY, targetIso)
                set(CaptureRequest.SENSOR_EXPOSURE_TIME, 10_000_000L) // 1/100s fixed
            }
            val actualIso = res.get(CaptureResult.SENSOR_SENSITIVITY) ?: -1
            val actualExp = res.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: -1L
            val ok = abs(actualIso - targetIso) <= (targetIso * 0.08).toInt().coerceAtLeast(5)
            results.add(
                ManualControlCheckItem(
                    cameraId,
                    "ISO",
                    "ISO $targetIso @ 1/100s",
                    "ISO=$targetIso, Exp=10ms",
                    "ISO=$actualIso, Exp=${"%.2f".format(actualExp / 1e6)}ms",
                    "AE_MODE=${res.get(CaptureResult.CONTROL_AE_MODE)}",
                    if (ok) ValidationStatus.VERIFIED else ValidationStatus.DISCREPANCY
                )
            )
        }

        // 2. Shutter Speed Verification
        val expRange = chars.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val shutters = listOf(
            "1/1000s" to 1_000_000L,
            "1/250s" to 4_000_000L,
            "1/60s" to 16_666_667L,
            "1/15s" to 66_666_667L,
            "1/4s" to 250_000_000L
        )
        for ((label, targetNs) in shutters) {
            if (expRange == null || !expRange.contains(targetNs)) {
                results.add(
                    ManualControlCheckItem(
                        cameraId, "Shutter", "Shutter $label", "${targetNs}ns",
                        "Out of range ($expRange)", "N/A", ValidationStatus.UNSUPPORTED
                    )
                )
                continue
            }
            val res = captureWithCustomRequest(cameraId, previewSurface) {
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                set(CaptureRequest.SENSOR_SENSITIVITY, 200)
                set(CaptureRequest.SENSOR_EXPOSURE_TIME, targetNs)
            }
            val actualNs = res.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: -1L
            val relErr = abs(actualNs - targetNs).toDouble() / targetNs.toDouble()
            val ok = relErr <= 0.08
            results.add(
                ManualControlCheckItem(
                    cameraId,
                    "Shutter",
                    "Shutter $label",
                    "${"%.2f".format(targetNs / 1e6)}ms",
                    "${"%.2f".format(actualNs / 1e6)}ms",
                    "ISO=${res.get(CaptureResult.SENSOR_SENSITIVITY)}",
                    if (ok) ValidationStatus.VERIFIED else ValidationStatus.DISCREPANCY
                )
            )
        }

        // 3. White Balance Modes + Custom Manual Gains
        val awbModes = chars.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)?.toSet() ?: emptySet()
        val wbTests = listOf(
            "DAYLIGHT" to CaptureRequest.CONTROL_AWB_MODE_DAYLIGHT,
            "CLOUDY" to CaptureRequest.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT,
            "INCANDESCENT" to CaptureRequest.CONTROL_AWB_MODE_INCANDESCENT,
            "SHADE" to CaptureRequest.CONTROL_AWB_MODE_SHADE
        )
        for ((name, mode) in wbTests) {
            if (!awbModes.contains(mode)) {
                results.add(
                    ManualControlCheckItem(cameraId, "White Balance", "AWB $name", "mode=$mode", "Unsupported", "N/A", ValidationStatus.UNSUPPORTED)
                )
                continue
            }
            val res = captureWithCustomRequest(cameraId, previewSurface) {
                set(CaptureRequest.CONTROL_AWB_MODE, mode)
            }
            val actualMode = res.get(CaptureResult.CONTROL_AWB_MODE)
            val gains = res.get(CaptureResult.COLOR_CORRECTION_GAINS)
            results.add(
                ManualControlCheckItem(
                    cameraId,
                    "White Balance",
                    "AWB $name",
                    "mode=$mode",
                    "mode=$actualMode",
                    "gains=${gains?.let { "R=%.2f G=%.2f B=%.2f".format(it.red, it.greenEven, it.blue) } ?: "N/A"}",
                    if (actualMode == mode) ValidationStatus.VERIFIED else ValidationStatus.DISCREPANCY
                )
            )
        }
        if (awbModes.contains(CaptureRequest.CONTROL_AWB_MODE_OFF)) {
            val res = captureWithCustomRequest(cameraId, previewSurface) {
                set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF)
                set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
                set(CaptureRequest.COLOR_CORRECTION_GAINS, RggbChannelVector(2.10f, 1.00f, 1.00f, 1.65f))
            }
            val actualMode = res.get(CaptureResult.CONTROL_AWB_MODE)
            val gains = res.get(CaptureResult.COLOR_CORRECTION_GAINS)
            val ok = actualMode == CaptureRequest.CONTROL_AWB_MODE_OFF && gains != null && abs(gains.red - 2.10f) < 0.15f
            results.add(
                ManualControlCheckItem(
                    cameraId,
                    "White Balance",
                    "Manual RGB Gains (AWB OFF)",
                    "R=2.10, G=1.00, B=1.65",
                    gains?.let { "R=%.2f, G=%.2f, B=%.2f".format(it.red, it.greenEven, it.blue) } ?: "Null",
                    "AWB_MODE=$actualMode",
                    if (ok) ValidationStatus.VERIFIED else ValidationStatus.DISCREPANCY
                )
            )
        }

        // 4. Manual Focus
        val afModes = chars.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.toSet() ?: emptySet()
        val hasVariableFocus = afModes.contains(CaptureRequest.CONTROL_AF_MODE_OFF) &&
            (afModes.contains(CaptureRequest.CONTROL_AF_MODE_AUTO) || afModes.contains(CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE))
        if (!hasVariableFocus) {
            results.add(
                ManualControlCheckItem(
                    cameraId, "Manual Focus", "Focus Distance Control", "AF_OFF + Diopters",
                    "Fixed-focus lens (afModes=$afModes)", "N/A", ValidationStatus.UNSUPPORTED
                )
            )
        } else {
            for (diopter in listOf(0.0f, 3.0f, 8.0f)) {
                val res = captureWithCustomRequest(cameraId, previewSurface) {
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                    set(CaptureRequest.LENS_FOCUS_DISTANCE, diopter)
                }
                val actualDist = res.get(CaptureResult.LENS_FOCUS_DISTANCE) ?: -1f
                val actualAf = res.get(CaptureResult.CONTROL_AF_MODE)
                val ok = actualAf == CaptureRequest.CONTROL_AF_MODE_OFF && actualDist >= 0f
                results.add(
                    ManualControlCheckItem(
                        cameraId,
                        "Manual Focus",
                        "Manual Focus ${diopter}D",
                        "AF_OFF, dist=${diopter}D",
                        "AF=$actualAf, dist=${"%.3f".format(actualDist)}D",
                        "LENS_STATE=${res.get(CaptureResult.LENS_STATE)}",
                        if (ok) ValidationStatus.VERIFIED else ValidationStatus.DISCREPANCY
                    )
                )
            }
        }

        // 5. Exposure Compensation (-6 = -1.0 EV, 0 = 0 EV, +6 = +1.0 EV)
        val aeRange = chars.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        if (aeRange != null && aeRange.contains(-6) && aeRange.contains(6)) {
            for (evSteps in listOf(-6, 0, 6)) {
                val res = captureWithCustomRequest(cameraId, previewSurface) {
                    set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                    set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, evSteps)
                }
                val actualEv = res.get(CaptureResult.CONTROL_AE_EXPOSURE_COMPENSATION)
                val iso = res.get(CaptureResult.SENSOR_SENSITIVITY)
                val exp = res.get(CaptureResult.SENSOR_EXPOSURE_TIME)
                results.add(
                    ManualControlCheckItem(
                        cameraId,
                        "EV Compensation",
                        "AE Comp $evSteps steps (${"%.1f".format(evSteps / 6.0)} EV)",
                        "evSteps=$evSteps",
                        "evSteps=$actualEv",
                        "ISO=$iso, Exp=${exp?.div(1_000_000)}ms",
                        if (actualEv == evSteps) ValidationStatus.VERIFIED else ValidationStatus.DISCREPANCY
                    )
                )
            }
        }

        // 6. OIS Modes
        val oisModes = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)?.toSet() ?: emptySet()
        if (oisModes.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON)) {
            for (mode in listOf(
                CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_OFF,
                CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON
            )) {
                val res = captureWithCustomRequest(cameraId, previewSurface) {
                    set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, mode)
                }
                val actualOis = res.get(CaptureResult.LENS_OPTICAL_STABILIZATION_MODE)
                val label = if (mode == 1) "OIS ON" else "OIS OFF"
                results.add(
                    ManualControlCheckItem(
                        cameraId,
                        "OIS",
                        label,
                        "OIS=$mode",
                        "OIS=$actualOis",
                        "VIDEO_STAB=${res.get(CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE)}",
                        if (actualOis == mode) ValidationStatus.VERIFIED else ValidationStatus.DISCREPANCY
                    )
                )
            }
        } else {
            results.add(
                ManualControlCheckItem(cameraId, "OIS", "Optical Stabilization", "OIS ON", "Unsupported on Cam $cameraId", "N/A", ValidationStatus.UNSUPPORTED)
            )
        }

        // Restore default preview
        lifecycle.startRepeatingPreview()
        return results
    }

    private fun captureWithCustomRequest(
        cameraId: String,
        previewSurface: Surface?,
        configure: CaptureRequest.Builder.() -> Unit
    ): TotalCaptureResult {
        val (device, session) = lifecycle.requireReadySession()
        val jpegReader = lifecycle.jpegReader ?: throw IllegalStateException("JPEG reader missing")

        // Drain any stale image
        runCatching { jpegReader.acquireLatestImage()?.close() }

        val imageFuture = CompletableFuture<Boolean>()
        jpegReader.setOnImageAvailableListener({ r ->
            runCatching { r.acquireLatestImage()?.close() }
            imageFuture.complete(true)
        }, lifecycle.imageExecutor)

        val resultFuture = CompletableFuture<TotalCaptureResult>()
        val req = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            addTarget(jpegReader.surface)
            if (previewSurface != null && previewSurface.isValid) {
                addTarget(previewSurface)
            }
            configure()
        }
        session.capture(req.build(), object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(
                s: CameraCaptureSession,
                r: CaptureRequest,
                result: TotalCaptureResult
            ) {
                resultFuture.complete(result)
            }

            override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) {
                resultFuture.completeExceptionally(IllegalStateException("Capture failed reason=${f.reason}"))
            }
        }, lifecycle.callbackExecutor)

        val res = resultFuture.get(4, TimeUnit.SECONDS)
        runCatching { imageFuture.get(3, TimeUnit.SECONDS) }
        return res
    }
}
