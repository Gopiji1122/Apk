package com.oneshot.camera.diag.model

enum class SupportStatus(val label: String) {
    SUPPORTED("Supported"),
    UNSUPPORTED("Unsupported"),
    UNKNOWN("Unknown"),
    TEST_FAILED("Test failed")
}

data class DeviceInfo(
    val manufacturer: String,
    val model: String,
    val device: String,
    val product: String,
    val hardware: String,
    val socModel: String,
    val androidVersion: String,
    val sdkInt: Int,
    val buildDisplay: String,
    val totalCameraIds: Int
)

data class CameraCapabilityReport(
    val cameraId: String,
    val lensFacing: String,
    val isLogicalMultiCamera: SupportStatus,
    val physicalCameraIds: List<String>,
    val hardwareLevel: String,
    val rawSensorSupport: SupportStatus,
    val manualSensorSupport: SupportStatus,
    val manualPostProcessingSupport: SupportStatus,
    val oisSupport: SupportStatus,
    val oisModes: List<String>,
    val videoStabilizationModes: List<String>,
    val jpegSizes: List<String>,
    val yuvSizes: List<String>,
    val rawSizes: List<String>,
    val maxJpegSize: String,
    val maxYuvSize: String,
    val maxRawSize: String,
    val isoRange: String,
    val exposureTimeRange: String,
    val aeCompensationRange: String,
    val afModes: List<String>,
    val minFocusDistance: String,
    val hyperfocalDistance: String,
    val focusCalibration: String,
    val awbModes: List<String>,
    val fpsRanges: List<String>,
    val flashAvailable: SupportStatus,
    val maxDigitalZoom: String,
    val zoomRatioRange: String,
    val focalLengthsMm: List<String>,
    val apertures: List<String>,
    val sensorPhysicalSizeMm: String,
    val pixelArraySize: String,
    val activeArraySize: String,
    val noiseReductionModes: List<String>,
    val edgeModes: List<String>,
    val distortionCorrectionModes: List<String>,
    val aberrationCorrectionModes: List<String>,
    val rawCapabilities: List<String>
)

data class TestResult(
    val testName: String,
    val cameraId: String,
    val status: SupportStatus,
    val detail: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class FullDiagnosticReport(
    val generatedAtIso: String,
    val deviceInfo: DeviceInfo,
    val cameras: List<CameraCapabilityReport>,
    val testResults: List<TestResult>,
    val metadataLogs: List<String>
)
