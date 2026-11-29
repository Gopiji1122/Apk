package com.oneshot.camera.phase15.model

enum class ValidationStatus(val label: String) {
    VERIFIED("VERIFIED"),
    SUPPORTED("SUPPORTED"),
    UNSUPPORTED("UNSUPPORTED"),
    DISCREPANCY("DISCREPANCY"),
    FAILED("FAILED"),
    NOT_RUN("NOT_RUN")
}

enum class CameraLifecycleState {
    CLOSED,
    OPENING,
    OPEN,
    CONFIGURING,
    READY,
    CAPTURING,
    CLOSING,
    ERROR
}

enum class StreamProfile(val label: String) {
    PREVIEW_ONLY("Preview Only"),
    PREVIEW_JPEG("Preview + JPEG"),
    PREVIEW_YUV("Preview + YUV_420_888"),
    PREVIEW_RAW("Preview + RAW_SENSOR"),
    PREVIEW_RAW_JPEG("Preview + RAW + JPEG")
}

data class DeviceSummary(
    val manufacturer: String,
    val model: String,
    val device: String,
    val socModel: String,
    val androidVersion: String,
    val sdkInt: Int,
    val buildDisplay: String,
    val cameraIds: List<String>
)

data class LifecycleLogEntry(
    val timestampMs: Long,
    val cameraId: String,
    val fromState: CameraLifecycleState,
    val toState: CameraLifecycleState,
    val note: String
)

data class RawValidationReport(
    val cameraId: String,
    val lensFacing: String,
    val characteristicsRawCapability: Boolean,
    val reportedRawSizes: List<String>,
    val cfaPattern: String,
    val staticBlackLevel: String,
    val staticWhiteLevel: String,
    val referenceIlluminant1: String,
    val referenceIlluminant2: String,
    val colorTransform1: String,
    val calibrationTransform1: String,
    val forwardMatrix1: String,
    val rawOnlySessionStatus: ValidationStatus,
    val rawPlusJpegSessionStatus: ValidationStatus,
    val dynamicBlackLevel: String,
    val neutralColorPoint: String,
    val noiseProfile: String,
    val sensorTimestampNs: Long,
    val exposureTimeNs: Long,
    val isoSensitivity: Int,
    val bayerPixelStats: String,
    val dngSaved: Boolean,
    val dngFileName: String,
    val dngSizeBytes: Long,
    val dngHeaderValid: Boolean,
    val status: ValidationStatus,
    val conclusion: String
)

data class ManualControlCheckItem(
    val cameraId: String,
    val controlGroup: String,
    val testName: String,
    val requested: String,
    val actualReadback: String,
    val rawMetadataSnippet: String,
    val status: ValidationStatus
)

data class BurstTestReport(
    val cameraId: String,
    val streamType: String,
    val requestedFrames: Int,
    val receivedFrames: Int,
    val frameDrops: Int,
    val dimensions: String,
    val minIntervalMs: Double,
    val avgIntervalMs: Double,
    val maxIntervalMs: Double,
    val effectiveBurstFps: Double,
    val isoRangeInBurst: String,
    val exposureRangeInBurst: String,
    val exposureConsistent: Boolean,
    val javaHeapDeltaMb: Double,
    val nativeHeapDeltaMb: Double,
    val totalDurationMs: Long,
    val savedFiles: List<String>,
    val status: ValidationStatus,
    val notes: String
)

data class ReliabilityAndPerfReport(
    val cameraId: String,
    val openCloseCyclesRequested: Int,
    val openCloseCyclesPassed: Int,
    val openTimesMs: List<Long>,
    val closeTimesMs: List<Long>,
    val avgOpenMs: Double,
    val avgCloseMs: Double,
    val measuredPreviewFps: Double,
    val previewFramesCounted: Int,
    val singleCaptureLatencyMs: Long,
    val consecutiveCyclesRequested: Int,
    val consecutiveCyclesPassed: Int,
    val consecutiveAvgLatencyMs: Double,
    val consecutiveMaxLatencyMs: Long,
    val startTempC: Float,
    val endTempC: Float,
    val tempDeltaC: Float,
    val thermalStatus: String,
    val baselineMemoryMb: Double,
    val peakMemoryMb: Double,
    val status: ValidationStatus,
    val notes: String
)

data class Phase15FullReport(
    val generatedAtIso: String,
    val device: DeviceSummary,
    val lifecycleLogs: List<LifecycleLogEntry>,
    val rawValidations: List<RawValidationReport>,
    val manualControlChecks: List<ManualControlCheckItem>,
    val burstReports: List<BurstTestReport>,
    val reliabilityReports: List<ReliabilityAndPerfReport>,
    val capturedArtifacts: List<String>
)
