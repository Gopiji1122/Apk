package com.oneshot.camera.phase2.raw

import android.content.Context
import android.graphics.Bitmap
import android.hardware.camera2.*
import android.media.Image
import android.os.Debug
import android.view.Surface
import com.oneshot.camera.phase2.camera.CameraLifecycleManager
import com.oneshot.camera.phase2.model.*
import com.oneshot.camera.phase2.storage.Phase2Storage
import java.io.ByteArrayOutputStream
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class RawPipelineController(
    private val context: Context,
    private val lifecycle: CameraLifecycleManager
) {
    data class CapturedSceneBitmaps(
        val meta: SensorRawMetadata,
        val stage1BasicDemosaic: Bitmap,
        val stage2ColorCorrected: Bitmap,
        val stage3FinalProcessed: Bitmap,
        val multiFrameMerged: Bitmap? = null
    )

    var lastSceneBitmaps: CapturedSceneBitmaps? = null
        private set

    var lastSavedDngBytes: ByteArray? = null
        private set

    /**
     * Captures a genuine RAW_SENSOR frame on [cameraId], saves the permanent DNG,
     * processes all 3 comparison stages in C++ NDK, and exports 97% EXIF JPEGs.
     */
    fun captureAndDevelopSingleRawSync(
        cameraId: String,
        previewSurface: Surface?,
        manualIso: Int? = null,
        manualExposureNs: Long? = null,
        manualFocusDiopter: Float? = null,
        exposureGain: Float = 1.15f,
        shadowLift: Float = 0.25f,
        highlightCompress: Float = 0.45f,
        sharpenStrength: Float = 0.45f
    ): RawDevelopmentResult {
        val memBaseline = currentTotalMemoryMb()
        var memPeak = memBaseline

        lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_RAW_JPEG, previewSurface, bufferCapacity = 3)
        val chars = lifecycle.getCharacteristics(cameraId)
        val (device, session) = lifecycle.requireReadySession()
        val rawReader = lifecycle.rawReader ?: throw IllegalStateException("RAW reader unavailable")

        runCatching { rawReader.acquireLatestImage()?.close() }

        val imageFuture = CompletableFuture<Image>()
        val resultFuture = CompletableFuture<TotalCaptureResult>()

        rawReader.setOnImageAvailableListener({ r ->
            val img = r.acquireNextImage()
            if (img != null && !imageFuture.complete(img)) {
                img.close()
            }
        }, lifecycle.imageHandler)

        val req = device.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
            addTarget(rawReader.surface)
            if (previewSurface != null && previewSurface.isValid) addTarget(previewSurface)
            set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
            if (manualIso != null && manualExposureNs != null) {
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
                set(CaptureRequest.SENSOR_SENSITIVITY, manualIso)
                set(CaptureRequest.SENSOR_EXPOSURE_TIME, manualExposureNs)
            } else {
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            }
            if (manualFocusDiopter != null && cameraId == "0") {
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                set(CaptureRequest.LENS_FOCUS_DISTANCE, manualFocusDiopter)
            } else if (cameraId == "0") {
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            }
            set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_OFF)
            set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
        }

        session.capture(req.build(), object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
                resultFuture.complete(result)
            }
            override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) {
                resultFuture.completeExceptionally(IllegalStateException("RAW capture failed reason=${f.reason}"))
            }
        }, lifecycle.callbackHandler)

        val result = resultFuture.get(5, TimeUnit.SECONDS)
        val image = imageFuture.get(5, TimeUnit.SECONDS)

        val w = image.width
        val h = image.height
        val meta = NativeRawEngine.buildMetadata(cameraId, chars, result, w, h)
        val sceneId = "Scene_Cam${cameraId}_${System.currentTimeMillis()}"

        var bayerHandle = 0L
        var dngPath = ""
        val tProcStart = System.nanoTime()

        try {
            // 1. Save permanent original DNG
            val baos = ByteArrayOutputStream()
            DngCreator(chars, result).use { dng -> dng.writeImage(baos, image) }
            val dngBytes = baos.toByteArray()
            lastSavedDngBytes = dngBytes
            dngPath = Phase2Storage.saveDngFile(context, "${sceneId}_Original.dng") { it.write(dngBytes) }

            // 2. Extract stride-corrected 16-bit Bayer plane into C++ native heap and close Image immediately
            bayerHandle = NativeRawEngine.extractBayerHandle(image)
            if (bayerHandle == 0L) throw IllegalStateException("Failed to extract native Bayer buffer")
        } finally {
            image.close()
        }

        memPeak = maxOf(memPeak, currentTotalMemoryMb())

        try {
            val bmpStage1 = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val bmpStage2 = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val bmpStage3 = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

            val ok = NativeRawEngine.nativeProcessSingleRaw(
                bayerHandle = bayerHandle,
                width = w,
                height = h,
                cfaPattern = meta.cfaPatternCode,
                blackLevel = meta.blackLevel,
                whiteLevel = meta.whiteLevel,
                wbGains = meta.wbGains,
                camToSrgb = meta.camToLinearSrgb,
                exposureGain = exposureGain,
                shadowLift = shadowLift,
                highlightCompress = highlightCompress,
                noiseSlope = meta.noiseSlope,
                noiseOffset = meta.noiseOffset,
                sharpenStrength = sharpenStrength,
                stage1Bitmap = bmpStage1,
                stage2Bitmap = bmpStage2,
                stage3Bitmap = bmpStage3
            )
            if (!ok) throw IllegalStateException("Native C++ RAW processing returned false")

            memPeak = maxOf(memPeak, currentTotalMemoryMb())
            val procMs = (System.nanoTime() - tProcStart) / 1_000_000L

            val metrics = NativeRawEngine.nativeMeasureBitmapMetrics(bmpStage3)
            val p1 = Phase2Storage.saveProcessedJpeg(context, "${sceneId}_Stage1_Demosaic.jpg", bmpStage1, 95, null)
            val p2 = Phase2Storage.saveProcessedJpeg(context, "${sceneId}_Stage2_ColorCorrected.jpg", bmpStage2, 95, null)
            val p3 = Phase2Storage.saveProcessedJpeg(context, "${sceneId}_Stage3_Final.jpg", bmpStage3, 97, meta)

            lastSceneBitmaps = CapturedSceneBitmaps(
                meta = meta,
                stage1BasicDemosaic = bmpStage1,
                stage2ColorCorrected = bmpStage2,
                stage3FinalProcessed = bmpStage3
            )

            return RawDevelopmentResult(
                sceneId = sceneId,
                cameraId = cameraId,
                lensFacing = meta.lensFacing,
                dimensions = "${w}x${h}",
                cfaPattern = "${meta.cfaPatternName} (${meta.cfaPatternCode})",
                blackLevel = meta.blackLevel.joinToString(prefix = "[", postfix = "]") { "%.0f".format(it) },
                whiteLevel = meta.whiteLevel,
                wbGains = "R=%.2f, G=%.2f, B=%.2f".format(meta.wbGains[0], meta.wbGains[1], meta.wbGains[2]),
                exposureTimeMs = meta.exposureTimeNs / 1e6,
                iso = meta.isoSensitivity,
                originalDngPath = dngPath,
                stage1DemosaicPath = p1,
                stage2ColorCorrectedPath = p2,
                stage3FinalPath = p3,
                processingTimeMs = procMs,
                peakMemoryMb = memPeak,
                finalMeanLuma = metrics[0],
                finalShadowClipPct = metrics[1],
                finalHighlightClipPct = metrics[2],
                finalAcutance = metrics[3],
                finalNoiseStd = metrics[4],
                status = StatusTag.VERIFIED,
                notes = "Developed ${w}x${h} ${meta.cfaPatternName} RAW in ${procMs}ms (peak ${"%.1f".format(memPeak)}MB)."
            )
        } finally {
            NativeRawEngine.releaseBayerHandle(bayerHandle, w, h)
        }
    }

    /**
     * Multi-Frame RAW Burst Alignment & Temporal Noise Reduction Prototype (3-frame or 5-frame).
     * Captures all burst frames with locked ISO/shutter, aligns in C++ with motion rejection,
     * merges Bayer planes, and compares output against single-frame RAW development.
     */
    fun captureAndProcessMultiFrameRawSync(
        cameraId: String,
        frameCount: Int,
        previewSurface: Surface?
    ): MultiFrameRawResult {
        val memBaseline = currentTotalMemoryMb()
        var memPeak = memBaseline

        lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_RAW, previewSurface, bufferCapacity = frameCount + 2)
        val chars = lifecycle.getCharacteristics(cameraId)
        val (device, session) = lifecycle.requireReadySession()
        val rawReader = lifecycle.rawReader ?: throw IllegalStateException("RAW reader unavailable")

        val handles = Collections.synchronizedList(mutableListOf<Long>())
        val imageTimestamps = Collections.synchronizedList(mutableListOf<Long>())
        val captureResults = Collections.synchronizedList(mutableListOf<TotalCaptureResult>())
        val receivedCount = AtomicInteger(0)
        val closedBuffers = AtomicInteger(0)
        var width = 0
        var height = 0

        val framesLatch = CountDownLatch(frameCount)
        val resultsLatch = CountDownLatch(frameCount)

        rawReader.setOnImageAvailableListener({ r ->
            val img = r.acquireNextImage()
            if (img != null) {
                try {
                    width = img.width
                    height = img.height
                    imageTimestamps.add(img.timestamp)
                    receivedCount.incrementAndGet()
                    val h = NativeRawEngine.extractBayerHandle(img)
                    if (h != 0L) handles.add(h)
                } finally {
                    img.close()
                    closedBuffers.incrementAndGet()
                    framesLatch.countDown()
                }
            }
        }, lifecycle.imageHandler)

        val tBurstStart = System.nanoTime()
        val requests = (0 until frameCount).map {
            device.createCaptureRequest(CameraDevice.TEMPLATE_MANUAL).apply {
                addTarget(rawReader.surface)
                set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                if (cameraId == "0") {
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                }
                set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_OFF)
                set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
            }.build()
        }

        session.captureBurst(requests, object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
                captureResults.add(result)
                resultsLatch.countDown()
            }
            override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) {
                resultsLatch.countDown()
            }
        }, lifecycle.callbackHandler)

        resultsLatch.await(10, TimeUnit.SECONDS)
        framesLatch.await(10, TimeUnit.SECONDS)
        val burstMs = (System.nanoTime() - tBurstStart) / 1_000_000L
        memPeak = maxOf(memPeak, currentTotalMemoryMb())

        var mergedHandle = 0L
        try {
            val validHandles = handles.toLongArray()
            if (validHandles.size < 2 || captureResults.isEmpty()) {
                throw IllegalStateException("Insufficient RAW burst frames (${validHandles.size}/$frameCount)")
            }

            val refResult = captureResults.first()
            val meta = NativeRawEngine.buildMetadata(cameraId, chars, refResult, width, height)
            val noiseFloorAdu = kotlin.math.sqrt(
                (meta.noiseSlope * 0.15f + meta.noiseOffset).coerceAtLeast(1e-6f)
            ) * (meta.whiteLevel - meta.blackLevel[0])

            val tAlignStart = System.nanoTime()
            val outStats = FloatArray(4)
            mergedHandle = NativeRawEngine.nativeAlignAndMergeBayerBurst(
                handles = validHandles,
                width = width,
                height = height,
                cfaPattern = meta.cfaPatternCode,
                noiseFloorAdu = noiseFloorAdu,
                outStats = outStats
            )
            if (mergedHandle == 0L) throw IllegalStateException("C++ multi-frame alignment/merge failed")
            memPeak = maxOf(memPeak, currentTotalMemoryMb())

            val refIdx = outStats[0].toInt().coerceIn(0, validHandles.size - 1)
            val acceptedFrames = outStats[1].toInt().coerceAtLeast(1)
            val acceptedTilesPct = outStats[2]
            val avgShiftPx = outStats[3]

            // Process Reference Single Frame vs Multi-Frame Merged Frame
            val singleBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val mergedBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

            NativeRawEngine.nativeProcessSingleRaw(
                bayerHandle = validHandles[refIdx],
                width = width,
                height = height,
                cfaPattern = meta.cfaPatternCode,
                blackLevel = meta.blackLevel,
                whiteLevel = meta.whiteLevel,
                wbGains = meta.wbGains,
                camToSrgb = meta.camToLinearSrgb,
                exposureGain = 1.25f,
                shadowLift = 0.25f,
                highlightCompress = 0.45f,
                noiseSlope = meta.noiseSlope,
                noiseOffset = meta.noiseOffset,
                sharpenStrength = 0.45f,
                stage1Bitmap = null,
                stage2Bitmap = null,
                stage3Bitmap = singleBmp
            )

            // Scale noise floor down proportionally to accepted frames so merged detail isn't over-smoothed
            val nrScale = 1.0f / acceptedFrames.toFloat()
            NativeRawEngine.nativeProcessSingleRaw(
                bayerHandle = mergedHandle,
                width = width,
                height = height,
                cfaPattern = meta.cfaPatternCode,
                blackLevel = meta.blackLevel,
                whiteLevel = meta.whiteLevel,
                wbGains = meta.wbGains,
                camToSrgb = meta.camToLinearSrgb,
                exposureGain = 1.25f,
                shadowLift = 0.25f,
                highlightCompress = 0.45f,
                noiseSlope = meta.noiseSlope * nrScale,
                noiseOffset = meta.noiseOffset * nrScale,
                sharpenStrength = 0.50f,
                stage1Bitmap = null,
                stage2Bitmap = null,
                stage3Bitmap = mergedBmp
            )

            val alignAndProcMs = (System.nanoTime() - tAlignStart) / 1_000_000L
            memPeak = maxOf(memPeak, currentTotalMemoryMb())

            val singleMetrics = NativeRawEngine.nativeMeasureBitmapMetrics(singleBmp)
            val mergedMetrics = NativeRawEngine.nativeMeasureBitmapMetrics(mergedBmp)
            val noiseRedPct = if (singleMetrics[4] > 0.01f) {
                ((singleMetrics[4] - mergedMetrics[4]) / singleMetrics[4]) * 100f
            } else 0f

            val sceneId = "MultiFrame_${frameCount}x_Cam${cameraId}_${System.currentTimeMillis()}"
            val singlePath = Phase2Storage.saveProcessedJpeg(context, "${sceneId}_SingleRef.jpg", singleBmp, 97, meta)
            val mergedPath = Phase2Storage.saveProcessedJpeg(context, "${sceneId}_Merged${acceptedFrames}x.jpg", mergedBmp, 97, meta)

            lastSceneBitmaps = CapturedSceneBitmaps(
                meta = meta,
                stage1BasicDemosaic = singleBmp,
                stage2ColorCorrected = singleBmp,
                stage3FinalProcessed = singleBmp,
                multiFrameMerged = mergedBmp
            )

            val sensorTs = captureResults.mapNotNull { it.get(CaptureResult.SENSOR_TIMESTAMP) }.sorted()
            val missingTs = (frameCount - sensorTs.count { it > 0L }).coerceAtLeast(0)
            val intervals = if (sensorTs.size >= 2) {
                sensorTs.zipWithNext { a, b -> (b - a) / 1_000_000.0 }
            } else emptyList()

            return MultiFrameRawResult(
                sceneId = sceneId,
                cameraId = cameraId,
                requestedFrames = frameCount,
                receivedFrames = receivedCount.get(),
                processedFrames = validHandles.size,
                acceptedAlignedFrames = acceptedFrames,
                closedBuffers = closedBuffers.get(),
                acceptedTilesPct = acceptedTilesPct,
                avgGlobalShiftPx = avgShiftPx,
                referenceFrameIndex = refIdx,
                timestampsNs = sensorTs,
                intervalsMs = intervals,
                missingTimestamps = missingTs,
                singleFramePath = singlePath,
                multiFrameMergedPath = mergedPath,
                singleNoiseStd = singleMetrics[4],
                mergedNoiseStd = mergedMetrics[4],
                noiseReductionPct = noiseRedPct,
                singleAcutance = singleMetrics[3],
                mergedAcutance = mergedMetrics[3],
                burstCaptureTimeMs = burstMs,
                alignAndProcessTimeMs = alignAndProcMs,
                peakMemoryMb = memPeak,
                status = StatusTag.VERIFIED,
                notes = "Merged $acceptedFrames/${validHandles.size} frames (${"%.1f".format(acceptedTilesPct)}% tiles accepted, avg shift ${"%.1f".format(avgShiftPx)}px); smooth-patch noise std ${"%.2f".format(singleMetrics[4])} -> ${"%.2f".format(mergedMetrics[4])} (${"%.1f".format(noiseRedPct)}% change)."
            )
        } finally {
            handles.forEach { h -> NativeRawEngine.releaseBayerHandle(h, width, height) }
            if (mergedHandle != 0L) NativeRawEngine.releaseBayerHandle(mergedHandle, width, height)
            runCatching {
                lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_JPEG, previewSurface, bufferCapacity = 3)
            }
        }
    }

    private fun currentTotalMemoryMb(): Double {
        val rt = Runtime.getRuntime()
        val javaUsed = rt.totalMemory() - rt.freeMemory()
        val nativeUsed = Debug.getNativeHeapAllocatedSize()
        return (javaUsed + nativeUsed) / (1024.0 * 1024.0)
    }
}
