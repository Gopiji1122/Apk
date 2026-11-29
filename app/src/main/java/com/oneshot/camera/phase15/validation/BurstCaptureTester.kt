package com.oneshot.camera.phase15.validation

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.os.Debug
import android.view.Surface
import com.oneshot.camera.phase15.camera.CameraLifecycleManager
import com.oneshot.camera.phase15.model.BurstTestReport
import com.oneshot.camera.phase15.model.StreamProfile
import com.oneshot.camera.phase15.model.ValidationStatus
import com.oneshot.camera.phase15.storage.CaptureStorage
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class BurstCaptureTester(
    private val context: Context,
    private val lifecycle: CameraLifecycleManager
) {
    fun runBurstSync(
        cameraId: String,
        streamType: String, // "JPEG", "YUV_420_888", "RAW_SENSOR"
        frameCount: Int,
        previewSurface: Surface?
    ): BurstTestReport {
        val profile = when (streamType) {
            "JPEG" -> StreamProfile.PREVIEW_JPEG
            "YUV_420_888" -> StreamProfile.PREVIEW_YUV
            "RAW_SENSOR" -> StreamProfile.PREVIEW_RAW
            else -> throw IllegalArgumentException("Unknown streamType $streamType")
        }

        val chars = lifecycle.getCharacteristics(cameraId)
        val javaBefore = usedJavaHeapMb()
        val nativeBefore = usedNativeHeapMb()
        var javaPeak = javaBefore
        var nativePeak = nativeBefore

        val savedFiles = Collections.synchronizedList(mutableListOf<String>())
        val captureResults = Collections.synchronizedList(mutableListOf<TotalCaptureResult>())
        val imageTimestamps = Collections.synchronizedList(mutableListOf<Long>())
        val receivedCounter = AtomicInteger(0)
        var outWidth = 0
        var outHeight = 0

        val wallStart = System.nanoTime()

        try {
            lifecycle.openSessionSync(
                cameraId = cameraId,
                profile = profile,
                previewSurface = previewSurface,
                bufferCapacity = (frameCount + 2).coerceAtMost(12)
            )
            val (device, session) = lifecycle.requireReadySession()

            val targetSurface = when (streamType) {
                "JPEG" -> lifecycle.jpegReader?.surface
                "YUV_420_888" -> lifecycle.yuvReader?.surface
                "RAW_SENSOR" -> lifecycle.rawReader?.surface
                else -> null
            } ?: throw IllegalStateException("Target surface unavailable for $streamType")

            val framesLatch = CountDownLatch(frameCount)
            val resultsLatch = CountDownLatch(frameCount)

            val onImageReady: (android.media.ImageReader) -> Unit = { reader ->
                val img = reader.acquireNextImage()
                if (img != null) {
                    try {
                        val idx = receivedCounter.incrementAndGet()
                        outWidth = img.width
                        outHeight = img.height
                        imageTimestamps.add(img.timestamp)

                        javaPeak = maxOf(javaPeak, usedJavaHeapMb())
                        nativePeak = maxOf(nativePeak, usedNativeHeapMb())

                        // Save first and last JPEG frames (or first 2 RAW frames) as real verification artifacts
                        if (streamType == "JPEG" && (idx == 1 || idx == frameCount)) {
                            val buf = img.planes[0].buffer
                            val bytes = ByteArray(buf.remaining())
                            buf.get(bytes)
                            val name = "OneShot_P15_BurstJPEG_${frameCount}x_f${idx}_${System.currentTimeMillis()}.jpg"
                            val path = CaptureStorage.saveBinaryCapture(context, name, "image/jpeg") { it.write(bytes) }
                            savedFiles.add(path)
                        } else if (streamType == "RAW_SENSOR" && idx <= 2) {
                            // Wait briefly for matching TotalCaptureResult to write real DNG
                            val matchingRes = captureResults.getOrNull(idx - 1) ?: captureResults.lastOrNull()
                            if (matchingRes != null) {
                                val name = "OneShot_P15_BurstRAW_${frameCount}x_f${idx}_${System.currentTimeMillis()}.dng"
                                val path = CaptureStorage.saveBinaryCapture(context, name, "image/x-adobe-dng") { out ->
                                    DngCreator(chars, matchingRes).use { dng -> dng.writeImage(out, img) }
                                }
                                savedFiles.add(path)
                            }
                        }
                    } finally {
                        img.close()
                        framesLatch.countDown()
                    }
                }
            }

            when (streamType) {
                "JPEG" -> lifecycle.jpegReader?.setOnImageAvailableListener(onImageReady, lifecycle.imageExecutor)
                "YUV_420_888" -> lifecycle.yuvReader?.setOnImageAvailableListener(onImageReady, lifecycle.imageExecutor)
                "RAW_SENSOR" -> lifecycle.rawReader?.setOnImageAvailableListener(onImageReady, lifecycle.imageExecutor)
            }

            val template = if (streamType == "JPEG") {
                CameraDevice.TEMPLATE_STILL_CAPTURE
            } else {
                CameraDevice.TEMPLATE_MANUAL
            }

            val requests = (0 until frameCount).map {
                device.createCaptureRequest(template).apply {
                    addTarget(targetSurface)
                    set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
                    set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                    if (cameraId == "0") {
                        set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    }
                    if (streamType == "JPEG") {
                        set(CaptureRequest.JPEG_QUALITY, 95.toByte())
                    } else {
                        set(CaptureRequest.NOISE_REDUCTION_MODE, CaptureRequest.NOISE_REDUCTION_MODE_OFF)
                        set(CaptureRequest.EDGE_MODE, CaptureRequest.EDGE_MODE_OFF)
                    }
                }.build()
            }

            session.captureBurst(requests, object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    s: CameraCaptureSession,
                    r: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    captureResults.add(result)
                    resultsLatch.countDown()
                }

                override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) {
                    resultsLatch.countDown()
                }
            }, lifecycle.callbackExecutor)

            resultsLatch.await(10, TimeUnit.SECONDS)
            framesLatch.await(10, TimeUnit.SECONDS)
            val totalDurationMs = (System.nanoTime() - wallStart) / 1_000_000L

            val received = receivedCounter.get()
            val drops = (frameCount - received).coerceAtLeast(0)

            val sortedTimestamps = captureResults.mapNotNull { it.get(CaptureResult.SENSOR_TIMESTAMP) }.sorted()
            val intervalsMs = if (sortedTimestamps.size >= 2) {
                sortedTimestamps.zipWithNext { a, b -> (b - a) / 1_000_000.0 }
            } else emptyList()

            val minInt = intervalsMs.minOrNull() ?: 0.0
            val avgInt = if (intervalsMs.isNotEmpty()) intervalsMs.average() else 0.0
            val maxInt = intervalsMs.maxOrNull() ?: 0.0
            val burstFps = if (avgInt > 0.0) 1000.0 / avgInt else 0.0

            val isos = captureResults.mapNotNull { it.get(CaptureResult.SENSOR_SENSITIVITY) }
            val exps = captureResults.mapNotNull { it.get(CaptureResult.SENSOR_EXPOSURE_TIME) }
            val isoMin = isos.minOrNull() ?: 0
            val isoMax = isos.maxOrNull() ?: 0
            val expMin = exps.minOrNull() ?: 0L
            val expMax = exps.maxOrNull() ?: 0L
            val exposureConsistent = (isoMax - isoMin) <= (isoMin * 0.1).toInt().coerceAtLeast(10) &&
                (expMax - expMin) <= (expMin * 0.1).toLong().coerceAtLeast(500_000L)

            val status = when {
                received == frameCount && drops == 0 -> ValidationStatus.VERIFIED
                received > 0 -> ValidationStatus.DISCREPANCY
                else -> ValidationStatus.FAILED
            }

            return BurstTestReport(
                cameraId = cameraId,
                streamType = streamType,
                requestedFrames = frameCount,
                receivedFrames = received,
                frameDrops = drops,
                dimensions = "${outWidth}x${outHeight}",
                minIntervalMs = minInt,
                avgIntervalMs = avgInt,
                maxIntervalMs = maxInt,
                effectiveBurstFps = burstFps,
                isoRangeInBurst = "$isoMin - $isoMax",
                exposureRangeInBurst = "${"%.2f".format(expMin / 1e6)}ms - ${"%.2f".format(expMax / 1e6)}ms",
                exposureConsistent = exposureConsistent,
                javaHeapDeltaMb = (javaPeak - javaBefore).coerceAtLeast(0.0),
                nativeHeapDeltaMb = (nativePeak - nativeBefore).coerceAtLeast(0.0),
                totalDurationMs = totalDurationMs,
                savedFiles = savedFiles.toList(),
                status = status,
                notes = "Received $received/$frameCount frames at ${"%.1f".format(burstFps)} fps (avg interval ${"%.1f".format(avgInt)} ms)."
            )
        } catch (e: Exception) {
            val totalDurationMs = (System.nanoTime() - wallStart) / 1_000_000L
            return BurstTestReport(
                cameraId = cameraId,
                streamType = streamType,
                requestedFrames = frameCount,
                receivedFrames = receivedCounter.get(),
                frameDrops = frameCount - receivedCounter.get(),
                dimensions = "0x0",
                minIntervalMs = 0.0,
                avgIntervalMs = 0.0,
                maxIntervalMs = 0.0,
                effectiveBurstFps = 0.0,
                isoRangeInBurst = "N/A",
                exposureRangeInBurst = "N/A",
                exposureConsistent = false,
                javaHeapDeltaMb = 0.0,
                nativeHeapDeltaMb = 0.0,
                totalDurationMs = totalDurationMs,
                savedFiles = savedFiles.toList(),
                status = ValidationStatus.FAILED,
                notes = "Burst failed: ${e.cause?.message ?: e.message}"
            )
        } finally {
            runCatching {
                lifecycle.openSessionSync(cameraId, StreamProfile.PREVIEW_JPEG, previewSurface, bufferCapacity = 3)
            }
        }
    }

    private fun usedJavaHeapMb(): Double {
        val rt = Runtime.getRuntime()
        return (rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0)
    }

    private fun usedNativeHeapMb(): Double =
        Debug.getNativeHeapAllocatedSize() / (1024.0 * 1024.0)
}
