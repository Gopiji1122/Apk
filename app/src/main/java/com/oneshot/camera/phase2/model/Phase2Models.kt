package com.oneshot.camera.phase2.model

enum class StatusTag(val label: String) {
    VERIFIED("VERIFIED"),
    SUPPORTED("SUPPORTED"),
    UNSUPPORTED("UNSUPPORTED"),
    DISCREPANCY("DISCREPANCY"),
    INCONCLUSIVE("INCONCLUSIVE"),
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
    PREVIEW_JPEG("Preview + JPEG"),
    PREVIEW_YUV("Preview + YUV_420_888"),
    PREVIEW_RAW("Preview + RAW_SENSOR"),
    PREVIEW_RAW_JPEG("Preview + RAW + JPEG")
}

data class DeviceInfo(
    val manufacturer: String,
    val model: String,
    val device: String,
    val socModel: String,
    val androidVersion: String,
    val sdkInt: Int,
    val buildDisplay: String,
    val cameraIds: List<String>
)

data class SensorRawMetadata(
    val cameraId: String,
    val lensFacing: String,
    val width: Int,
    val height: Int,
    val cfaPatternCode: Int,
    val cfaPatternName: String,
    val blackLevel: FloatArray,
    val whiteLevel: Float,
    val wbGains: FloatArray,
    val camToLinearSrgb: FloatArray,
    val noiseSlope: Float,
    val noiseOffset: Float,
    val exposureTimeNs: Long,
    val isoSensitivity: Int,
    val focalLengthMm: Float,
    val aperture: Float,
    val sensorTimestampNs: Long
)

data class RawDevelopmentResult(
    val sceneId: String,
    val cameraId: String,
    val lensFacing: String,
    val dimensions: String,
    val cfaPattern: String,
    val blackLevel: String,
    val whiteLevel: Float,
    val wbGains: String,
    val exposureTimeMs: Double,
    val iso: Int,
    val originalDngPath: String,
    val stage1DemosaicPath: String,
    val stage2ColorCorrectedPath: String,
    val stage3FinalPath: String,
    val processingTimeMs: Long,
    val peakMemoryMb: Double,
    val finalMeanLuma: Float,
    val finalShadowClipPct: Float,
    val finalHighlightClipPct: Float,
    val finalAcutance: Float,
    val finalNoiseStd: Float,
    val status: StatusTag,
    val notes: String
)

data class MultiFrameRawResult(
    val sceneId: String,
    val cameraId: String,
    val requestedFrames: Int,
    val receivedFrames: Int,
    val processedFrames: Int,
    val acceptedAlignedFrames: Int,
    val closedBuffers: Int,
    val acceptedTilesPct: Float,
    val avgGlobalShiftPx: Float,
    val referenceFrameIndex: Int,
    val timestampsNs: List<Long>,
    val intervalsMs: List<Double>,
    val missingTimestamps: Int,
    val singleFramePath: String,
    val multiFrameMergedPath: String,
    val singleNoiseStd: Float,
    val mergedNoiseStd: Float,
    val noiseReductionPct: Float,
    val singleAcutance: Float,
    val mergedAcutance: Float,
    val burstCaptureTimeMs: Long,
    val alignAndProcessTimeMs: Long,
    val peakMemoryMb: Double,
    val status: StatusTag,
    val notes: String
)

data class FocusValidationEntry(
    val cameraId: String,
    val requestedDiopter: Float,
    val actualDiopter: Float,
    val lensState: Int,
    val settlingTimeMs: Long,
    val centerSharpnessScore: Float,
    val status: StatusTag,
    val note: String
)

data class OisValidationReport(
    val cameraId: String,
    val metadataOffVerified: Boolean,
    val metadataOnVerified: Boolean,
    val oisOffJitterPx: Float,
    val oisOnJitterPx: Float,
    val jitterReductionPct: Float,
    val metadataStatus: StatusTag,
    val physicalStatus: StatusTag,
    val notes: String
)

data class BurstAccountingReport(
    val cameraId: String,
    val streamType: String,
    val requestedFrames: Int,
    val receivedFrames: Int,
    val processedFrames: Int,
    val savedFrames: Int,
    val closedBuffers: Int,
    val timestampSource: String,
    val missingTimestamps: Int,
    val minIntervalMs: Double,
    val avgIntervalMs: Double,
    val maxIntervalMs: Double,
    val javaHeapPeakMb: Double,
    val nativeHeapPeakMb: Double,
    val leakDetected: Boolean,
    val status: StatusTag,
    val notes: String
)

data class PerformanceAndRecoveryReport(
    val rear12MpProcessTimeMs: Long,
    val front4MpProcessTimeMs: Long,
    val repeatedStabilityPassed: String,
    val startTempC: Float,
    val endTempC: Float,
    val tempDeltaC: Float,
    val thermalStatus: String,
    val baselineMemoryMb: Double,
    val peakMemoryMb: Double,
    val postCleanupMemoryMb: Double,
    val leakDetected: Boolean,
    val corruptedDngRecoveryStatus: StatusTag,
    val corruptedDngDetails: String,
    val status: StatusTag
)

data class StockComparisonSummary(
    val oneShotPath: String,
    val stockCameraPath: String,
    val oneShotMeanLuma: Float,
    val stockMeanLuma: Float,
    val oneShotShadowClipPct: Float,
    val stockShadowClipPct: Float,
    val oneShotHighlightClipPct: Float,
    val stockHighlightClipPct: Float,
    val oneShotAcutance: Float,
    val stockAcutance: Float,
    val oneShotNoiseStd: Float,
    val stockNoiseStd: Float
)

data class Phase2FullDiagnosticReport(
    val generatedAtIso: String,
    val device: DeviceInfo,
    val rawDevelopments: List<RawDevelopmentResult>,
    val multiFrameResults: List<MultiFrameRawResult>,
    val focusValidations: List<FocusValidationEntry>,
    val oisReports: List<OisValidationReport>,
    val burstAccountings: List<BurstAccountingReport>,
    val performanceReport: PerformanceAndRecoveryReport?,
    val stockComparisons: List<StockComparisonSummary>
)
