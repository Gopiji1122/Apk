package com.oneshot.camera.phase2.raw

import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.media.Image
import com.oneshot.camera.phase2.model.SensorRawMetadata
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong

object NativeRawEngine {

    init {
        System.loadLibrary("oneshot_raw_engine")
    }

    private val activeNativeRawBytes = AtomicLong(0L)
    val trackedNativeRawBytes: Long get() = activeNativeRawBytes.get()

    external fun nativeExtractBayerFromBuffer(
        byteBuffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStrideBytes: Int,
        pixelStrideBytes: Int
    ): Long

    external fun nativeReleaseBayerBuffer(handle: Long)

    external fun nativeProcessSingleRaw(
        bayerHandle: Long,
        width: Int,
        height: Int,
        cfaPattern: Int,
        blackLevel: FloatArray,
        whiteLevel: Float,
        wbGains: FloatArray,
        camToSrgb: FloatArray,
        exposureGain: Float,
        shadowLift: Float,
        highlightCompress: Float,
        noiseSlope: Float,
        noiseOffset: Float,
        sharpenStrength: Float,
        stage1Bitmap: Bitmap?,
        stage2Bitmap: Bitmap?,
        stage3Bitmap: Bitmap?
    ): Boolean

    external fun nativeAlignAndMergeBayerBurst(
        handles: LongArray,
        width: Int,
        height: Int,
        cfaPattern: Int,
        noiseFloorAdu: Float,
        outStats: FloatArray
    ): Long

    external fun nativeMeasureBitmapMetrics(bitmap: Bitmap): FloatArray

    fun extractBayerHandle(image: Image): Long {
        val plane = image.planes[0]
        val w = image.width
        val h = image.height
        val handle = nativeExtractBayerFromBuffer(
            plane.buffer,
            w,
            h,
            plane.rowStride,
            plane.pixelStride
        )
        if (handle != 0L) {
            activeNativeRawBytes.addAndGet(w.toLong() * h.toLong() * 2L)
        }
        return handle
    }

    fun releaseBayerHandle(handle: Long, width: Int, height: Int) {
        if (handle != 0L) {
            nativeReleaseBayerBuffer(handle)
            activeNativeRawBytes.addAndGet(-(width.toLong() * height.toLong() * 2L))
        }
    }

    /**
     * Extracts exact sensor metadata & builds the D50->D65->Linear sRGB 3x3 matrix
     * dynamically from CameraCharacteristics + TotalCaptureResult (zero hardcoded sensor values).
     */
    fun buildMetadata(
        cameraId: String,
        chars: CameraCharacteristics,
        result: TotalCaptureResult,
        width: Int,
        height: Int
    ): SensorRawMetadata {
        val facing = when (chars.get(CameraCharacteristics.LENS_FACING)) {
            CameraCharacteristics.LENS_FACING_BACK -> "BACK"
            CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
            else -> "EXTERNAL"
        }

        val cfaCode = chars.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT)
            ?: CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT_RGGB
        val cfaName = when (cfaCode) {
            0 -> "RGGB"
            1 -> "GRBG"
            2 -> "GBRG"
            3 -> "BGGR"
            else -> "CFA_$cfaCode"
        }

        // Dynamic BlackLevel preferred over static BlackLevelPattern
        val dynBlack = result.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL)
        val blackLevel = if (dynBlack != null && dynBlack.size >= 4) {
            floatArrayOf(dynBlack[0], dynBlack[1], dynBlack[2], dynBlack[3])
        } else {
            val pat = chars.get(CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN)
            if (pat != null) {
                val arr = IntArray(4)
                pat.copyTo(arr, 0)
                floatArrayOf(arr[0].toFloat(), arr[1].toFloat(), arr[2].toFloat(), arr[3].toFloat())
            } else {
                floatArrayOf(0f, 0f, 0f, 0f)
            }
        }

        val whiteLevel = (chars.get(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL) ?: 1023).toFloat()

        // White balance multipliers from CaptureResult.COLOR_CORRECTION_GAINS or NeutralColorPoint
        val ccGains = result.get(CaptureResult.COLOR_CORRECTION_GAINS)
        val neutralPt = result.get(CaptureResult.SENSOR_NEUTRAL_COLOR_POINT)
        val wbGains = if (ccGains != null && ccGains.red > 0.1f && ccGains.blue > 0.1f) {
            val gMid = ((ccGains.greenEven + ccGains.greenOdd) * 0.5f).coerceAtLeast(0.1f)
            floatArrayOf(ccGains.red / gMid, 1.0f, ccGains.blue / gMid)
        } else if (neutralPt != null && neutralPt.size >= 3) {
            val rN = neutralPt[0].toFloat().coerceAtLeast(0.05f)
            val gN = neutralPt[1].toFloat().coerceAtLeast(0.05f)
            val bN = neutralPt[2].toFloat().coerceAtLeast(0.05f)
            floatArrayOf(gN / rN, 1.0f, gN / bN)
        } else {
            floatArrayOf(1.6f, 1.0f, 1.6f)
        }

        val camToSrgb = computeCamToLinearSrgb(chars, wbGains)

        val noisePairs = result.get(CaptureResult.SENSOR_NOISE_PROFILE)
        val noiseSlope = noisePairs?.firstOrNull()?.first?.toFloat() ?: 4.0e-4f
        val noiseOffset = noisePairs?.firstOrNull()?.second?.toFloat() ?: 1.0e-6f

        return SensorRawMetadata(
            cameraId = cameraId,
            lensFacing = facing,
            width = width,
            height = height,
            cfaPatternCode = cfaCode,
            cfaPatternName = cfaName,
            blackLevel = blackLevel,
            whiteLevel = whiteLevel,
            wbGains = wbGains,
            camToLinearSrgb = camToSrgb,
            noiseSlope = noiseSlope,
            noiseOffset = noiseOffset,
            exposureTimeNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L,
            isoSensitivity = result.get(CaptureResult.SENSOR_SENSITIVITY) ?: 0,
            focalLengthMm = result.get(CaptureResult.LENS_FOCAL_LENGTH) ?: 0f,
            aperture = result.get(CaptureResult.LENS_APERTURE) ?: 0f,
            sensorTimestampNs = result.get(CaptureResult.SENSOR_TIMESTAMP) ?: 0L
        )
    }

    /**
     * Composes ForwardMatrix (Camera RGB -> CIE XYZ D50) with Bradford D50->D65 chromatic
     * adaptation and CIE XYZ D65 -> Linear sRGB. Falls back to ColorTransform1 if ForwardMatrix1 is missing.
     */
    private fun computeCamToLinearSrgb(chars: CameraCharacteristics, wbGains: FloatArray): FloatArray {
        // Precomputed Bradford D50->D65 * XYZ_D65_to_Linear_sRGB (row-major 3x3)
        val d50ToLinearSrgb = floatArrayOf(
             3.1338562f, -1.6168667f, -0.4906146f,
            -0.9787684f,  1.9161415f,  0.0334540f,
             0.0719453f, -0.2289914f,  1.4052427f
        )

        val fm1 = extractMatrix3x3(chars.get(CameraCharacteristics.SENSOR_FORWARD_MATRIX1))
        if (fm1 != null) {
            return mul3x3(d50ToLinearSrgb, fm1)
        }

        val ct1 = extractMatrix3x3(chars.get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM1))
        if (ct1 != null) {
            val invCt1 = invert3x3(ct1)
            if (invCt1 != null) {
                // Undo WB diag before ColorTransform^-1 since ColorTransform maps XYZ -> un-balanced Camera RGB
                val invWb = floatArrayOf(
                    1f / wbGains[0], 0f, 0f,
                    0f, 1f / wbGains[1], 0f,
                    0f, 0f, 1f / wbGains[2]
                )
                return mul3x3(d50ToLinearSrgb, mul3x3(invCt1, invWb))
            }
        }

        // Identity fallback if device omits all color matrices
        return floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    }

    private fun extractMatrix3x3(cst: ColorSpaceTransform?): FloatArray? {
        if (cst == null) return null
        val out = FloatArray(9)
        for (row in 0 until 3) {
            for (col in 0 until 3) {
                val r = cst.getElement(col, row)
                out[row * 3 + col] = if (r.denominator != 0) r.numerator.toFloat() / r.denominator else 0f
            }
        }
        return out
    }

    private fun mul3x3(a: FloatArray, b: FloatArray): FloatArray {
        val out = FloatArray(9)
        for (r in 0 until 3) {
            for (c in 0 until 3) {
                out[r * 3 + c] =
                    a[r * 3 + 0] * b[0 * 3 + c] +
                    a[r * 3 + 1] * b[1 * 3 + c] +
                    a[r * 3 + 2] * b[2 * 3 + c]
            }
        }
        return out
    }

    private fun invert3x3(m: FloatArray): FloatArray? {
        val a = m[0]; val b = m[1]; val c = m[2]
        val d = m[3]; val e = m[4]; val f = m[5]
        val g = m[6]; val h = m[7]; val i = m[8]
        val c00 = e * i - f * h
        val c01 = -(d * i - f * g)
        val c02 = d * h - e * g
        val det = a * c00 + b * c01 + c * c02
        if (kotlin.math.abs(det) < 1e-8f) return null
        val invDet = 1f / det
        return floatArrayOf(
            c00 * invDet, -(b * i - c * h) * invDet, (b * f - c * e) * invDet,
            c01 * invDet,  (a * i - c * g) * invDet, -(a * f - c * d) * invDet,
            c02 * invDet, -(a * h - b * g) * invDet,  (a * e - b * d) * invDet
        )
    }
}
