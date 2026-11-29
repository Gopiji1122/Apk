package com.oneshot.camera.phase15.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.util.Size
import android.view.Surface
import com.oneshot.camera.phase15.model.CameraLifecycleState
import com.oneshot.camera.phase15.model.LifecycleLogEntry
import com.oneshot.camera.phase15.model.StreamProfile
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Serialized, deadlock-free Camera2 lifecycle manager.
 *
 * Key architectural guarantees:
 * 1. commandExecutor runs high-level open/configure/capture/close steps serially.
 * 2. callbackExecutor receives CameraDevice/CameraCaptureSession callbacks independently,
 *    so waiting on CompletableFutures in commandExecutor NEVER deadlocks callbacks.
 * 3. imageExecutor drains ImageReaders without stalling Camera2 capture callbacks.
 * 4. closeCameraSync() closes CaptureSession BEFORE CameraDevice and awaits onClosed().
 */
class CameraLifecycleManager(
    context: Context,
    private val onStateChanged: (CameraLifecycleState, String) -> Unit,
    private val onLifecycleLog: (LifecycleLogEntry) -> Unit
) {
    val cameraManager: CameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    val commandExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "OneShot-CmdExec").apply { isDaemon = true }
    }
    val callbackExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "OneShot-CamCbExec").apply { isDaemon = true }
    }
    val imageExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "OneShot-ImgExec").apply { isDaemon = true }
    }

    private val stateRef = AtomicReference(CameraLifecycleState.CLOSED)

    @Volatile private var activeCameraId: String? = null
    @Volatile private var activeProfile: StreamProfile? = null
    @Volatile private var activeDevice: CameraDevice? = null
    @Volatile private var activeSession: CameraCaptureSession? = null
    @Volatile private var activeSurface: Surface? = null
    @Volatile private var deviceClosedFuture: CompletableFuture<Unit>? = null

    @Volatile var jpegReader: ImageReader? = null
        private set
    @Volatile var yuvReader: ImageReader? = null
        private set
    @Volatile var rawReader: ImageReader? = null
        private set

    private val previewFrameCounter = AtomicInteger(0)
    @Volatile private var countPreviewFrames = false

    val currentState: CameraLifecycleState get() = stateRef.get()
    val currentCameraId: String? get() = activeCameraId

    private fun transition(camId: String, next: CameraLifecycleState, note: String) {
        val prev = stateRef.getAndSet(next)
        onStateChanged(next, "Cam $camId: $note")
        onLifecycleLog(LifecycleLogEntry(System.currentTimeMillis(), camId, prev, next, note))
    }

    fun getCharacteristics(cameraId: String): CameraCharacteristics =
        cameraManager.getCameraCharacteristics(cameraId)

    fun maxSizeForFormat(cameraId: String, format: Int): Size? {
        val map = getCharacteristics(cameraId).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        return map?.getOutputSizes(format)?.maxByOrNull { it.width * it.height }
    }

    /**
     * Opens [cameraId] with [profile] and [previewSurface] on commandExecutor.
     * Always closes any existing session/device cleanly first and awaits HAL onClosed().
     */
    @SuppressLint("MissingPermission")
    fun openSessionSync(
        cameraId: String,
        profile: StreamProfile,
        previewSurface: Surface?,
        bufferCapacity: Int = 3
    ): Pair<Long, Long> {
        closeCameraSync("Reconfiguring for Cam $cameraId ($profile)")

        val openStart = System.nanoTime()
        transition(cameraId, CameraLifecycleState.OPENING, "Opening camera ($profile)")

        val chars = getCharacteristics(cameraId)
        val jpegSize = maxSizeForFormat(cameraId, ImageFormat.JPEG)
        val yuvSize = maxSizeForFormat(cameraId, ImageFormat.YUV_420_888)
        val rawSize = maxSizeForFormat(cameraId, ImageFormat.RAW_SENSOR)

        if (profile == StreamProfile.PREVIEW_JPEG || profile == StreamProfile.PREVIEW_RAW_JPEG) {
            val s = jpegSize ?: throw IllegalStateException("No JPEG output size on Cam $cameraId")
            jpegReader = ImageReader.newInstance(s.width, s.height, ImageFormat.JPEG, bufferCapacity)
        }
        if (profile == StreamProfile.PREVIEW_YUV) {
            val s = yuvSize ?: throw IllegalStateException("No YUV output size on Cam $cameraId")
            yuvReader = ImageReader.newInstance(s.width, s.height, ImageFormat.YUV_420_888, bufferCapacity)
        }
        if (profile == StreamProfile.PREVIEW_RAW || profile == StreamProfile.PREVIEW_RAW_JPEG) {
            val hasRaw = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                ?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true
            if (!hasRaw || rawSize == null) {
                cleanupReaders()
                transition(cameraId, CameraLifecycleState.ERROR, "RAW_SENSOR unsupported in characteristics")
                throw IllegalStateException("RAW_SENSOR unsupported on Cam $cameraId")
            }
            rawReader = ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, bufferCapacity)
        }

        val openedFuture = CompletableFuture<CameraDevice>()
        val closedFuture = CompletableFuture<Unit>()
        deviceClosedFuture = closedFuture

        cameraManager.openCamera(cameraId, callbackExecutor, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                activeDevice = camera
                activeCameraId = cameraId
                transition(cameraId, CameraLifecycleState.OPEN, "CameraDevice opened")
                openedFuture.complete(camera)
            }

            override fun onDisconnected(camera: CameraDevice) {
                transition(cameraId, CameraLifecycleState.CLOSING, "onDisconnected callback")
                runCatching { camera.close() }
                if (activeDevice === camera) {
                    activeDevice = null
                    activeSession = null
                }
                openedFuture.completeExceptionally(IllegalStateException("Camera $cameraId disconnected"))
                closedFuture.complete(Unit)
                transition(cameraId, CameraLifecycleState.CLOSED, "Disconnected & closed")
            }

            override fun onError(camera: CameraDevice, error: Int) {
                transition(cameraId, CameraLifecycleState.ERROR, "onError code=$error")
                runCatching { camera.close() }
                if (activeDevice === camera) {
                    activeDevice = null
                    activeSession = null
                }
                openedFuture.completeExceptionally(IllegalStateException("Camera $cameraId error $error"))
                closedFuture.complete(Unit)
            }

            override fun onClosed(camera: CameraDevice) {
                if (activeDevice === camera) {
                    activeDevice = null
                    activeSession = null
                }
                closedFuture.complete(Unit)
                transition(cameraId, CameraLifecycleState.CLOSED, "HAL onClosed confirmed")
            }
        })

        val device = try {
            openedFuture.get(4, TimeUnit.SECONDS)
        } catch (e: Exception) {
            cleanupReaders()
            throw IllegalStateException("Failed to open Cam $cameraId: ${e.cause?.message ?: e.message}", e)
        }
        val openElapsedMs = (System.nanoTime() - openStart) / 1_000_000L

        // Configure CaptureSession
        transition(cameraId, CameraLifecycleState.CONFIGURING, "Creating session ($profile)")
        val surfaces = mutableListOf<Surface>()
        if (previewSurface != null && previewSurface.isValid) {
            surfaces.add(previewSurface)
            activeSurface = previewSurface
        }
        jpegReader?.surface?.let { surfaces.add(it) }
        yuvReader?.surface?.let { surfaces.add(it) }
        rawReader?.surface?.let { surfaces.add(it) }

        if (surfaces.isEmpty()) {
            closeCameraSync("No valid surfaces available")
            throw IllegalStateException("No valid surfaces to configure session")
        }

        val sessionFuture = CompletableFuture<CameraCaptureSession>()
        val stateCb = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (activeDevice == null) {
                    runCatching { session.close() }
                    sessionFuture.completeExceptionally(IllegalStateException("Device closed before onConfigured"))
                    return
                }
                activeSession = session
                activeProfile = profile
                sessionFuture.complete(session)
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                sessionFuture.completeExceptionally(
                    IllegalStateException("Session onConfigureFailed for $profile on Cam $cameraId")
                )
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val outConfigs = surfaces.map { OutputConfiguration(it) }
            val sessionConfig = SessionConfiguration(
                SessionConfiguration.SESSION_REGULAR,
                outConfigs,
                callbackExecutor,
                stateCb
            )
            device.createCaptureSession(sessionConfig)
        } else {
            @Suppress("DEPRECATION")
            device.createCaptureSession(surfaces, stateCb, null)
        }

        val session = try {
            sessionFuture.get(4, TimeUnit.SECONDS)
        } catch (e: Exception) {
            closeCameraSync("Session config failed: ${e.cause?.message ?: e.message}")
            throw IllegalStateException(e.cause?.message ?: e.message ?: "Session config failed", e)
        }

        // Start repeating preview if previewSurface is attached
        if (previewSurface != null && previewSurface.isValid) {
            startRepeatingPreview(device, session, previewSurface)
        }
        transition(cameraId, CameraLifecycleState.READY, "Session READY ($profile)")
        return openElapsedMs to System.nanoTime()
    }

    fun startRepeatingPreview(
        device: CameraDevice = activeDevice ?: throw IllegalStateException("No open device"),
        session: CameraCaptureSession = activeSession ?: throw IllegalStateException("No active session"),
        surface: Surface = activeSurface ?: throw IllegalStateException("No preview surface")
    ) {
        if (!surface.isValid) return
        val req = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(surface)
            set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        }
        session.setRepeatingRequest(
            req.build(),
            object : CameraCaptureSession.CaptureCallback() {
                override fun onCaptureCompleted(
                    s: CameraCaptureSession,
                    r: CaptureRequest,
                    result: TotalCaptureResult
                ) {
                    if (countPreviewFrames) {
                        previewFrameCounter.incrementAndGet()
                    }
                }
            },
            callbackExecutor
        )
    }

    fun measurePreviewFpsSync(durationMs: Long = 2500L): Pair<Int, Double> {
        previewFrameCounter.set(0)
        countPreviewFrames = true
        val t0 = System.nanoTime()
        Thread.sleep(durationMs)
        countPreviewFrames = false
        val elapsedSec = (System.nanoTime() - t0) / 1_000_000_000.0
        val frames = previewFrameCounter.get()
        val fps = if (elapsedSec > 0.0) frames / elapsedSec else 0.0
        return frames to fps
    }

    fun requireReadySession(): Pair<CameraDevice, CameraCaptureSession> {
        val dev = activeDevice ?: throw IllegalStateException("CameraDevice is closed or null")
        val sess = activeSession ?: throw IllegalStateException("CameraCaptureSession is closed or null")
        return dev to sess
    }

    /**
     * Closes CaptureSession first, then CameraDevice, and awaits HAL onClosed()
     * so subsequent camera opens never collide with an in-flight close.
     */
    fun closeCameraSync(reason: String = "Explicit close"): Long {
        val closeStart = System.nanoTime()
        val camId = activeCameraId ?: "none"
        val dev = activeDevice
        val sess = activeSession
        val closedFut = deviceClosedFuture

        if (dev == null && sess == null) {
            cleanupReaders()
            stateRef.set(CameraLifecycleState.CLOSED)
            return 0L
        }

        transition(camId, CameraLifecycleState.CLOSING, "Closing session then device ($reason)")

        // Step 1: Stop repeating & close CaptureSession FIRST
        if (sess != null) {
            runCatching { sess.stopRepeating() }
            runCatching { sess.abortCaptures() }
            runCatching { sess.close() }
            activeSession = null
        }

        // Step 2: Close CameraDevice SECOND & await onClosed()
        if (dev != null) {
            runCatching { dev.close() }
            activeDevice = null
            runCatching { closedFut?.get(3, TimeUnit.SECONDS) }
        }

        cleanupReaders()
        activeProfile = null
        deviceClosedFuture = null
        if (stateRef.get() != CameraLifecycleState.CLOSED) {
            transition(camId, CameraLifecycleState.CLOSED, "Closed ($reason)")
        }
        return (System.nanoTime() - closeStart) / 1_000_000L
    }

    private fun cleanupReaders() {
        runCatching { jpegReader?.close() }
        jpegReader = null
        runCatching { yuvReader?.close() }
        yuvReader = null
        runCatching { rawReader?.close() }
        rawReader = null
    }

    fun shutdownExecutors() {
        runCatching {
            commandExecutor.submit { closeCameraSync("App shutdown") }.get(3, TimeUnit.SECONDS)
        }
        commandExecutor.shutdownNow()
        callbackExecutor.shutdownNow()
        imageExecutor.shutdownNow()
    }
}
