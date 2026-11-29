package com.oneshot.camera.phase15.validation

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.media.Image
import android.view.Surface
import com.oneshot.camera.phase15.camera.CameraLifecycleManager
import com.oneshot.camera.phase15.model.RawValidationReport
import com.oneshot.camera.phase15.model.StreamProfile
import com.oneshot.camera.phase15.model.ValidationStatus
import com.oneshot.camera.phase15.storage.CaptureStorage
import java.io.ByteArrayOutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class RawValidator(
    private val context: Context,
    private val lifecycle: CameraLifecycleManager
) {
    fun validateCameraRawSync(cameraId: String, previewSurface: Surface?): RawValidationReport {
        val chars = lifecycle.getCharacteristics(cameraId)
        val facing = when (chars.get(CameraCharacteristics.LENS_FACING)) {
            CameraCharacteristics.LENS_FACING_BACK -> "BACK"
            CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
            else -> "EXTERNAL"
        }

        val caps = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toSet() ?: emptySet()
        val hasRawCap = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val rawSizes = map?.getOutputSizes(ImageFormat.RAW_SENSOR)
            ?.sortedByDescending { it.width * it.height }
            ?.map { "${it.width}x${it.height}" } ?: emptyList()

        val cfaStr = when (chars.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT)) {
            CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_RGGB -> "RGGB (0)"
            CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_GRBG -> "GRBG (1)"
            CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_GBRG -> "GBRG (2)"
            CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_BGGR -> "BGGR (3)"
            CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_RGB -> "RGB (4)"
            CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_MONO -> "MONO (5)"
            else -> "UNKNOWN"
        }

        val blackLevelObj = chars.get(CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN)
        val staticBlackStr = blackLevelObj?.let { p ->
            val arr = IntArray(4)
            p.copyTo(arr, 0)
            arr.joinToString(prefix = "[", postfix = "]")
        } ?: "Missing"

        val staticWhiteStr = chars.get(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL)?.toString() ?: "Missing"
        val refIllum1 = illuminantName(chars.get(CameraCharacteristics.SENSOR_REFERENCE_ILLUMINANT1))
        val refIllum2 = illuminantName(chars.get(CameraCharacteristics.SENSOR_REFERENCE_ILLUMINANT2)?.toInt())
        val colorMat1 = formatColorMatrix(chars.get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM1))
        val calibMat1 = formatColorMatrix(chars.get(CameraCharacteristics.SENSOR_CALIBRATION_TRANSFORM1))
        val forwardMat1 = formatColorMatrix(chars.get(CameraCharacteristics.SENSOR_FORWARD_MATRIX1))

        // Step A: Test whether simultaneous PREVIEW + RAW + JPEG stream combination is accepted by HAL
        var rawPlusJpegStatus = ValidationStatus.NOT_RUN
        if (hasRawCap && rawSizes.isNotEmpty()) {
            rawPlusJpegStatus = try {
                lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_RAW_JPEG, previewSurface, bufferCapacity = 2)
                ValidationStatus.SUPPORTED
            } catch (_: Exception) {
                ValidationStatus.UNSUPPORTED
            }
        }

        // Step B: Configure dedicated PREVIEW + RAW_SENSOR session (avoids stream combination limits)
        var rawOnlyStatus = ValidationStatus.FAILED
        var dynBlack = "N/A"
        var neutralPt = "N/A"
        var noiseProf = "N/A"
        var timestampNs = 0L
        var exposureNs = 0L
        var iso = 0
        var pixelStats = "No buffer captured"
        var dngSaved = false
        var dngFileName = "None"
        var dngSize = 0L
        var dngHeaderValid = false
        var status = ValidationStatus.FAILED
        var conclusion = ""

        try {
            lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_RAW, previewSurface, bufferCapacity = 2)
            rawOnlyStatus = ValidationStatus.SUPPORTED

            val (device, session) = lifecycle.requireReadySession()
            val reader = lifecycle.rawReader
                ?: throw IllegalStateException("RAW ImageReader not initialized")

            val imageFuture = CompletableFuture<Image>()
            val resultFuture = CompletableFuture<TotalCaptureResult>()

            reader.setOnImageAvailableListener({ r ->
                val img = r.acquireNextImage()
                if (img != null && !imageFuture.complete(img)) {
                    img.close()
                }
            }, lifecycle.imageExecutor)

            val req = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                addTarget(reader.surface)
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                if (facing == "BACK") {
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                }
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_OFF)
                set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
            }

            session.capture(req.build(), object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    s: CameraCaptureSession,
                    r: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    resultFuture.complete(result)
                }

                override fun onCaptureFailed(
                    s: CameraCaptureSession,
                    r: CaptureRequest,
                    failure: CaptureFailure
                ) {
                    resultFuture.completeExceptionally(
                        IllegalStateException("HAL onCaptureFailed reason=${failure.reason}")
                    )
                }
            }, lifecycle.callbackExecutor)

            val result = resultFuture.get(5, TimeUnit.SECONDS)
            val image = imageFuture.get(5, TimeUnit.SECONDS)

            try {
                timestampNs = result.get(CaptureResult.SENSOR_TIMESTAMP) ?: 0L
                exposureNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L
                iso = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: 0

                dynBlack = result.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL)
                    ?.joinToString(prefix = "[", postfix = "]") { "%.1f".format(it) } ?: "Not reported"
                neutralPt = result.get(CaptureResult.SENSOR_NEUTRAL_COLOR_POINT)
                    ?.joinToString(prefix = "[", postfix = "]") { "${it.numerator}/${it.denominator}" } ?: "Missing"
                noiseProf = result.get(CaptureResult.SENSOR_NOISE_PROFILE)
                    ?.take(2)
                    ?.joinToString { "(S=%.2e, O=%.2e)".format(it.first, it.second) } ?: "Not reported"

                // Inspect actual 16-bit RAW Bayer buffer pixels
                val shortBuf = image.planes[0].buffer.asShortBuffer()
                val totalShorts = shortBuf.remaining()
                var minVal = Int.MAX_VALUE
                var maxVal = 0
                var sum = 0L
                var count = 0
                val step = (totalShorts / 20_000).coerceAtLeast(1)
                var idx = 0
                while (idx < totalShorts) {
                    val v = shortBuf.get(idx).toInt() and 0xFFFF
                    if (v < minVal) minVal = v
                    if (v > maxVal) maxVal = v
                    sum += v
                    count++
                    idx += step
                }
                val meanVal = if (count > 0) sum.toDouble() / count else 0.0
                pixelStats = "${image.width}x${image.height} | min=$minVal, max=$maxVal, mean=%.1f (sampled $count px)".format(meanVal)

                // Serialize DNG into memory first so we can verify TIFF/DNG header + save to Downloads
                val baos = ByteArrayOutputStream()
                DngCreator(chars, result).use { dng ->
                    dng.writeImage(baos, image)
                }
                val dngBytes = baos.toByteArray()
                dngSize = dngBytes.size.toLong()
                dngHeaderValid = dngBytes.size >= 8 && (
                    (dngBytes[0] == 0x49.toByte() && dngBytes[1] == 0x49.toByte() && dngBytes[2] == 0x2A.toByte() && dngBytes[3] == 0x00.toByte()) ||
                    (dngBytes[0] == 0x4D.toByte() && dngBytes[1] == 0x4D.toByte() && dngBytes[2] == 0x00.toByte() && dngBytes[3] == 0x2A.toByte())
                )

                val fileName = "OneShot_P15_Cam${cameraId}_${System.currentTimeMillis()}.dng"
                dngFileName = CaptureStorage.saveBinaryCapture(context, fileName, "image/x-adobe-dng") { out ->
                    out.write(dngBytes)
                }
                dngSaved = true

                val nonZeroSensorData = maxVal > 0 && maxVal > minVal
                if (dngSaved && dngHeaderValid && nonZeroSensorData && timestampNs > 0L && exposureNs > 0L) {
                    status = ValidationStatus.VERIFIED
                    conclusion = "Verified: True ${image.width}x${image.height} RAW_SENSOR Bayer readout, valid TIFF/DNG header (${dngSize / 1024} KB), CFA=$cfaStr, Black=$staticBlackStr, White=$staticWhiteStr."
                } else {
                    status = ValidationStatus.DISCREPANCY
                    conclusion = "Discrepancy: DNG saved=$dngSaved, headerValid=$dngHeaderValid, nonZeroPixels=$nonZeroSensorData ($pixelStats)."
                }
            } finally {
                image.close()
            }
        } catch (e: Exception) {
            val rootMsg = e.cause?.message ?: e.message ?: "Unknown RAW error"
            status = if (hasRawCap) ValidationStatus.DISCREPANCY else ValidationStatus.UNSUPPORTED
            conclusion = if (hasRawCap) {
                "HAL Discrepancy on Cam $cameraId ($facing): CameraCharacteristics advertises RAW_SENSOR ($rawSizes), but runtime RAW capture failed: $rootMsg"
            } else {
                "RAW_SENSOR unsupported on Cam $cameraId ($facing): $rootMsg"
            }
        } finally {
            // Restore standard Preview+JPEG session so live viewfinder stays active
            runCatching {
                lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_JPEG, previewSurface, bufferCapacity = 3)
            }
        }

        return RawValidationReport(
            cameraId = cameraId,
            lensFacing = facing,
            characteristicsRawCapability = hasRawCap,
            reportedRawSizes = rawSizes,
            cfaPattern = cfaStr,
            staticBlackLevel = staticBlackStr,
            staticWhiteLevel = staticWhiteStr,
            referenceIlluminant1 = refIllum1,
            referenceIlluminant2 = refIllum2,
            colorTransform1 = colorMat1,
            calibrationTransform1 = calibMat1,
            forwardMatrix1 = forwardMat1,
            rawOnlySessionStatus = rawOnlyStatus,
            rawPlusJpegSessionStatus = rawPlusJpegStatus,
            dynamicBlackLevel = dynBlack,
            neutralColorPoint = neutralPt,
            noiseProfile = noiseProf,
            sensorTimestampNs = timestampNs,
            exposureTimeNs = exposureNs,
            isoSensitivity = iso,
            bayerPixelStats = pixelStats,
            dngSaved = dngSaved,
            dngFileName = dngFileName,
            dngSizeBytes = dngSize,
            dngHeaderValid = dngHeaderValid,
            status = status,
            conclusion = conclusion
        )
    }

    private fun formatColorMatrix(m: android.hardware.camera2.params.ColorSpaceTransform?): String {
        if (m == null) return "Missing"
        val vals = (0 until 9).map { idx ->
            val r = m.getElement(idx % 3, idx / 3)
            if (r.denominator != 0) "%.3f".format(r.numerator.toDouble() / r.denominator) else "0"
        }
        return "[${vals.joinToString(", ")}]"
    }

    private fun illuminantName(code: Int?): String = when (code) {
        1 -> "DAYLIGHT (1)"
        2 -> "FLUORESCENT (2)"
        3 -> "TUNGSTEN (3)"
        4 -> "FLASH (4)"
        9 -> "FINE_WEATHER (9)"
        10 -> "CLOUDY_WEATHER (10)"
        11 -> "SHADE (11)"
        17 -> "STANDARD_A (17)"
        18 -> "STANDARD_B (18)"
        19 -> "STANDARD_C (19)"
        20 -> "D55 (20)"
        21 -> "D65 (21)"
        22 -> "D75 (22)"
        23 -> "D50 (23)"
        null -> "Missing"
        else -> "CODE_$code"
    }
}
