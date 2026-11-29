package com.oneshot.camera.diag.camera

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.os.Build
import android.util.Size
import com.oneshot.camera.diag.model.CameraCapabilityReport
import com.oneshot.camera.diag.model.DeviceInfo
import com.oneshot.camera.diag.model.SupportStatus

class Camera2Inspector(context: Context) {

    private val cameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    fun getDeviceInfo(): DeviceInfo {
        val ids = runCatching { cameraManager.cameraIdList }.getOrDefault(emptyArray())
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL
        } else {
            Build.HARDWARE
        }
        return DeviceInfo(
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            device = Build.DEVICE,
            product = Build.PRODUCT,
            hardware = Build.HARDWARE,
            socModel = soc,
            androidVersion = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            buildDisplay = Build.DISPLAY,
            totalCameraIds = ids.size
        )
    }

    fun inspectAllCameras(): List<CameraCapabilityReport> {
        val ids = runCatching { cameraManager.cameraIdList }.getOrDefault(emptyArray())
        return ids.mapNotNull { id ->
            runCatching { inspectCamera(id) }.getOrNull()
        }
    }

    private fun inspectCamera(cameraId: String): CameraCapabilityReport {
        val c = cameraManager.getCameraCharacteristics(cameraId)
        val caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)?.toSet() ?: emptySet()
        val map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)

        val isLogical = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_LOGICAL_MULTI_CAMERA)) {
                SupportStatus.SUPPORTED
            } else SupportStatus.UNSUPPORTED
        } else SupportStatus.UNKNOWN

        val physicalIds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { c.physicalCameraIds.toList().sorted() }.getOrDefault(emptyList())
        } else emptyList()

        val jpegSizes = map?.getOutputSizes(ImageFormat.JPEG)?.sortedByDescending { it.width * it.height } ?: emptyList()
        val yuvSizes = map?.getOutputSizes(ImageFormat.YUV_420_888)?.sortedByDescending { it.width * it.height } ?: emptyList()
        val rawSizes = map?.getOutputSizes(ImageFormat.RAW_SENSOR)?.sortedByDescending { it.width * it.height } ?: emptyList()

        val hasRawCap = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) && rawSizes.isNotEmpty()
        val rawStatus = if (hasRawCap) SupportStatus.SUPPORTED else SupportStatus.UNSUPPORTED

        val manualSensor = if (caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)) {
            SupportStatus.SUPPORTED
        } else SupportStatus.UNSUPPORTED

        val manualPost = if (caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_POST_PROCESSING)) {
            SupportStatus.SUPPORTED
        } else SupportStatus.UNSUPPORTED

        val oisArray = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION)
        val oisSupport = when {
            oisArray == null -> SupportStatus.UNKNOWN
            oisArray.contains(CameraMetadata.LENS_OPTICAL_STABILIZATION_MODE_ON) -> SupportStatus.SUPPORTED
            else -> SupportStatus.UNSUPPORTED
        }

        val flash = when (c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE)) {
            true -> SupportStatus.SUPPORTED
            false -> SupportStatus.UNSUPPORTED
            null -> SupportStatus.UNKNOWN
        }

        val iso = c.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
        val exp = c.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
        val aeCompRange = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        val aeCompStep = c.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)

        val zoomRange = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            c.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let { "${it.lower}x - ${it.upper}x" } ?: "Unknown"
        } else "Unknown (API < 30)"

        val distortionModes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            c.get(CameraCharacteristics.DISTORTION_CORRECTION_AVAILABLE_MODES)?.map { distortionModeName(it) }
                ?: listOf("Unknown")
        } else listOf("Unknown (API < 28)")

        val physSize = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        val pixelArray = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
        val activeArray = c.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)

        return CameraCapabilityReport(
            cameraId = cameraId,
            lensFacing = lensFacingName(c.get(CameraCharacteristics.LENS_FACING)),
            isLogicalMultiCamera = isLogical,
            physicalCameraIds = physicalIds,
            hardwareLevel = hardwareLevelName(c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)),
            rawSensorSupport = rawStatus,
            manualSensorSupport = manualSensor,
            manualPostProcessingSupport = manualPost,
            oisSupport = oisSupport,
            oisModes = oisArray?.map { if (it == 1) "ON" else "OFF" } ?: listOf("Unknown"),
            videoStabilizationModes = c.get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES)
                ?.map { videoStabName(it) } ?: listOf("Unknown"),
            jpegSizes = jpegSizes.map { formatSize(it) },
            yuvSizes = yuvSizes.map { formatSize(it) },
            rawSizes = rawSizes.map { formatSize(it) },
            maxJpegSize = jpegSizes.firstOrNull()?.let { formatSize(it) } ?: "Unsupported",
            maxYuvSize = yuvSizes.firstOrNull()?.let { formatSize(it) } ?: "Unsupported",
            maxRawSize = rawSizes.firstOrNull()?.let { formatSize(it) } ?: "Unsupported",
            isoRange = iso?.let { "${it.lower} - ${it.upper}" } ?: "Unknown",
            exposureTimeRange = exp?.let { "${formatNs(it.lower)} - ${formatNs(it.upper)}" } ?: "Unknown",
            aeCompensationRange = if (aeCompRange != null && aeCompStep != null) {
                "${aeCompRange.lower} to ${aeCompRange.upper} (step ${aeCompStep.numerator}/${aeCompStep.denominator} EV)"
            } else "Unknown",
            afModes = c.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES)?.map { afModeName(it) } ?: listOf("Unknown"),
            minFocusDistance = c.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE)
                ?.let { "%.3f diopters".format(it) } ?: "Unknown",
            hyperfocalDistance = c.get(CameraCharacteristics.LENS_INFO_HYPERFOCAL_DISTANCE)
                ?.let { "%.3f diopters".format(it) } ?: "Unknown",
            focusCalibration = focusCalibName(c.get(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION)),
            awbModes = c.get(CameraCharacteristics.CONTROL_AWB_AVAILABLE_MODES)?.map { awbModeName(it) } ?: listOf("Unknown"),
            fpsRanges = c.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                ?.map { "[${it.lower}, ${it.upper}]" } ?: listOf("Unknown"),
            flashAvailable = flash,
            maxDigitalZoom = c.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)
                ?.let { "%.2fx".format(it) } ?: "Unknown",
            zoomRatioRange = zoomRange,
            focalLengthsMm = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                ?.map { "%.2f mm".format(it) } ?: listOf("Unknown"),
            apertures = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                ?.map { "f/%.2f".format(it) } ?: listOf("Unknown"),
            sensorPhysicalSizeMm = physSize?.let { "%.2f x %.2f mm".format(it.width, it.height) } ?: "Unknown",
            pixelArraySize = pixelArray?.let { "${it.width} x ${it.height}" } ?: "Unknown",
            activeArraySize = activeArray?.let { "${it.width()} x ${it.height()}" } ?: "Unknown",
            noiseReductionModes = c.get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES)
                ?.map { nrModeName(it) } ?: listOf("Unknown"),
            edgeModes = c.get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES)
                ?.map { edgeModeName(it) } ?: listOf("Unknown"),
            distortionCorrectionModes = distortionModes,
            aberrationCorrectionModes = c.get(CameraCharacteristics.COLOR_CORRECTION_AVAILABLE_ABERRATION_MODES)
                ?.map { aberrationName(it) } ?: listOf("Unknown"),
            rawCapabilities = caps.map { capabilityName(it) }.sorted()
        )
    }

    private fun formatSize(s: Size): String {
        val mp = (s.width.toLong() * s.height.toLong()) / 1_000_000.0
        return "${s.width}x${s.height} (%.1f MP)".format(mp)
    }

    private fun formatNs(ns: Long): String = when {
        ns >= 1_000_000_000L -> "%.2fs".format(ns / 1e9)
        ns >= 1_000_000L -> "%.2fms".format(ns / 1e6)
        else -> "1/${(1_000_000_000L / ns.coerceAtLeast(1L))}s"
    }

    private fun lensFacingName(v: Int?) = when (v) {
        CameraCharacteristics.LENS_FACING_BACK -> "BACK"
        CameraCharacteristics.LENS_FACING_FRONT -> "FRONT"
        CameraCharacteristics.LENS_FACING_EXTERNAL -> "EXTERNAL"
        else -> "UNKNOWN"
    }

    private fun hardwareLevelName(v: Int?) = when (v) {
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEVEL_3 -> "LEVEL_3"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "FULL"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "LIMITED"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "LEGACY"
        CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "EXTERNAL"
        else -> "UNKNOWN"
    }

    private fun focusCalibName(v: Int?) = when (v) {
        CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED -> "UNCALIBRATED"
        CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_APPROXIMATE -> "APPROXIMATE"
        CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_CALIBRATED -> "CALIBRATED"
        else -> "UNKNOWN"
    }

    private fun afModeName(v: Int) = when (v) {
        0 -> "OFF"; 1 -> "AUTO"; 2 -> "MACRO"; 3 -> "CONTINUOUS_VIDEO"
        4 -> "CONTINUOUS_PICTURE"; 5 -> "EDOF"; else -> "MODE_$v"
    }

    private fun awbModeName(v: Int) = when (v) {
        0 -> "OFF"; 1 -> "AUTO"; 2 -> "INCANDESCENT"; 3 -> "FLUORESCENT"
        4 -> "WARM_FLUORESCENT"; 5 -> "DAYLIGHT"; 6 -> "CLOUDY_DAYLIGHT"
        7 -> "TWILIGHT"; 8 -> "SHADE"; else -> "MODE_$v"
    }

    private fun videoStabName(v: Int) = when (v) {
        0 -> "OFF"; 1 -> "ON"; 2 -> "PREVIEW_STABILIZATION"; else -> "MODE_$v"
    }

    private fun nrModeName(v: Int) = when (v) {
        0 -> "OFF"; 1 -> "FAST"; 2 -> "HIGH_QUALITY"; 3 -> "MINIMAL"; 4 -> "ZERO_SHUTTER_LAG"; else -> "MODE_$v"
    }

    private fun edgeModeName(v: Int) = when (v) {
        0 -> "OFF"; 1 -> "FAST"; 2 -> "HIGH_QUALITY"; 3 -> "ZERO_SHUTTER_LAG"; else -> "MODE_$v"
    }

    private fun distortionModeName(v: Int) = when (v) {
        0 -> "OFF"; 1 -> "FAST"; 2 -> "HIGH_QUALITY"; else -> "MODE_$v"
    }

    private fun aberrationName(v: Int) = when (v) {
        0 -> "OFF"; 1 -> "FAST"; 2 -> "HIGH_QUALITY"; else -> "MODE_$v"
    }

    private fun capabilityName(v: Int) = when (v) {
        0 -> "BACKWARD_COMPATIBLE"; 1 -> "MANUAL_SENSOR"; 2 -> "MANUAL_POST_PROCESSING"
        3 -> "RAW"; 4 -> "PRIVATE_REPROCESSING"; 5 -> "READ_SENSOR_SETTINGS"
        6 -> "BURST_CAPTURE"; 7 -> "YUV_REPROCESSING"; 8 -> "DEPTH_OUTPUT"
        9 -> "CONSTRAINED_HIGH_SPEED_VIDEO"; 10 -> "MOTION_TRACKING"
        11 -> "LOGICAL_MULTI_CAMERA"; 12 -> "MONOCHROME"; 13 -> "SECURE_IMAGE_DATA"
        14 -> "SYSTEM_CAMERA"; 15 -> "OFFLINE_PROCESSING"; 16 -> "ULTRA_HIGH_RESOLUTION_SENSOR"
        17 -> "REMOSAIC_REPROCESSING"; 18 -> "DYNAMIC_RANGE_TEN_BIT"; 19 -> "STREAM_USE_CASE"
        else -> "CAP_$v"
    }
}
