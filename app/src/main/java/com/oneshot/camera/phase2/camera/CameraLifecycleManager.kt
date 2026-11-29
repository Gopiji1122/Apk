package com.oneshot.camera.phase2.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import com.oneshot.camera.phase2.model.CameraLifecycleState
import com.oneshot.camera.phase2.model.StreamProfile
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicReference

/**
 * Preserved Phase 1.5 three-thread Camera2 lifecycle manager:
 * - commandExecutor: serializes open/configure/capture/close commands
 * - callbackThread / callbackHandler: receives HAL callbacks independently (zero deadlocks)
 * - imageThread / imageHandler: drains ImageReaders without blocking Camera2 callbacks
 */
class CameraLifecycleManager(
    context: Context,
    private val onStateChanged: (CameraLifecycleState, String) -> Unit
) {
    val cameraManager: CameraManager =
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager

    val commandExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "OneShot-CmdExec").apply { isDaemon = true }
    }

    private val callbackThread = HandlerThread("OneShot-CamCbThread").apply { start() }
    val callbackHandler: Handler = Handler(callbackThread.looper)
    val callbackExecutor: Executor = Executor { r -> callbackHandler.post(r) }

    private val imageThread = HandlerThread("OneShot-ImgThread").apply { start() }
    val imageHandler: Handler = Handler(imageThread.looper)

    private val stateRef = AtomicReference(CameraLifecycleState.CLOSED)

    @Volatile private var activeCameraId: String? = null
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

    val currentCameraId: String? get() = activeCameraId

    private fun transition(camId: String, next: CameraLifecycleState, note: String) {
        stateRef.set(next)
        onStateChanged(next, "Cam $camId: $note")
    }

    fun getCharacteristics(cameraId: String): CameraCharacteristics =
        cameraManager.getCameraCharacteristics(cameraId)

    fun maxSizeForFormat(cameraId: String, format: Int): Size? {
        val map = getCharacteristics(cameraId).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        return map?.getOutputSizes(format)?.maxByOrNull { it.width * it.height }
    }

    @SuppressLint("MissingPermission")
    fun openSessionSync(
        cameraId: String,
        profile: StreamProfile,
        previewSurface: Surface?,
        bufferCapacity: Int = 4
    ) {
        closeCameraSync("Reconfiguring Cam $cameraId ($profile)")
        transition(cameraId, CameraLifecycleState.OPENING, "Opening ($profile)")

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
                transition(cameraId, CameraLifecycleState.OPEN, "Opened")
                openedFuture.complete(camera)
            }

            override fun onDisconnected(camera: CameraDevice) {
                runCatching { camera.close() }
                if (activeDevice === camera) {
                    activeDevice = null
                    activeSession = null
                }
                openedFuture.completeExceptionally(IllegalStateException("Disconnected"))
                closedFuture.complete(Unit)
                transition(cameraId, CameraLifecycleState.CLOSED, "Disconnected")
            }

            override fun onError(camera: CameraDevice, error: Int) {
                runCatching { camera.close() }
                if (activeDevice === camera) {
                    activeDevice = null
                    activeSession = null
                }
                openedFuture.completeExceptionally(IllegalStateException("Error $error"))
                closedFuture.complete(Unit)
                transition(cameraId, CameraLifecycleState.ERROR, "Error $error")
            }

            override fun onClosed(camera: CameraDevice) {
                if (activeDevice === camera) {
                    activeDevice = null
                    activeSession = null
                }
                closedFuture.complete(Unit)
                transition(cameraId, CameraLifecycleState.CLOSED, "Closed")
            }
        })

        val device = try {
            openedFuture.get(4, TimeUnit.SECONDS)
        } catch (e: Exception) {
            cleanupReaders()
            throw IllegalStateException("Open failed: ${e.cause?.message ?: e.message}", e)
        }

        transition(cameraId, CameraLifecycleState.CONFIGURING, "Configuring session")
        val surfaces = mutableListOf<Surface>()
        if (previewSurface != null && previewSurface.isValid) {
            surfaces.add(previewSurface)
            activeSurface = previewSurface
        }
        jpegReader?.surface?.let { surfaces.add(it) }
        yuvReader?.surface?.let { surfaces.add(it) }
        rawReader?.surface?.let { surfaces.add(it) }

        val sessionFuture = CompletableFuture<CameraCaptureSession>()
        val stateCb = object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(session: CameraCaptureSession) {
                if (activeDevice == null) {
                    runCatching { session.close() }
                    sessionFuture.completeExceptionally(IllegalStateException("Device closed before onConfigured"))
                    return
                }
                activeSession = session
                sessionFuture.complete(session)
            }

            override fun onConfigureFailed(session: CameraCaptureSession) {
                sessionFuture.completeExceptionally(IllegalStateException("Session configure failed ($profile)"))
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val sessionConfig = SessionConfiguration(
                SessionConfiguration.SESSION_REGULAR,
                surfaces.map { OutputConfiguration(it) },
                callbackExecutor,
                stateCb
            )
            device.createCaptureSession(sessionConfig)
        } else {
            @Suppress("DEPRECATION")
            device.createCaptureSession(surfaces, stateCb, callbackHandler)
        }

        val session = try {
            sessionFuture.get(4, TimeUnit.SECONDS)
        } catch (e: Exception) {
            closeCameraSync("Session config error")
            throw IllegalStateException(e.cause?.message ?: e.message ?: "Session failed", e)
        }

        if (previewSurface != null && previewSurface.isValid) {
            startRepeatingPreview(device, session, previewSurface)
        }
        transition(cameraId, CameraLifecycleState.READY, "READY ($profile)")
    }

    fun startRepeatingPreview(
        device: CameraDevice = activeDevice ?: throw IllegalStateException("No open device"),
        session: CameraCaptureSession = activeSession ?: throw IllegalStateException("No active session"),
        surface: Surface = activeSurface ?: throw IllegalStateException("No preview surface"),
        manualFocusDiopter: Float? = null,
        onFrameResult: ((TotalCaptureResult) -> Unit)? = null
    ) {
        if (!surface.isValid) return
        val req = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(surface)
            set(CaptureRequest.CONTROL_MODE, CameraMetadata.CONTROL_MODE_AUTO)
            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            if (manualFocusDiopter != null) {
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
                set(CaptureRequest.LENS_FOCUS_DISTANCE, manualFocusDiopter)
            } else {
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            }
        }
        session.setRepeatingRequest(
            req.build(),
            if (onFrameResult != null) {
                object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
                        onFrameResult(result)
                    }
                }
            } else null,
            callbackHandler
        )
    }

    fun requireReadySession(): Pair<CameraDevice, CameraCaptureSession> {
        val dev = activeDevice ?: throw IllegalStateException("CameraDevice closed or null")
        val sess = activeSession ?: throw IllegalStateException("CameraCaptureSession closed or null")
        return dev to sess
    }

    fun closeCameraSync(reason: String = "Close") {
        val camId = activeCameraId ?: "none"
        val dev = activeDevice
        val sess = activeSession
        val closedFut = deviceClosedFuture

        if (dev == null && sess == null) {
            cleanupReaders()
            stateRef.set(CameraLifecycleState.CLOSED)
            return
        }

        transition(camId, CameraLifecycleState.CLOSING, "Closing ($reason)")
        if (sess != null) {
            runCatching { sess.stopRepeating() }
            runCatching { sess.abortCaptures() }
            runCatching { sess.close() }
            activeSession = null
        }
        if (dev != null) {
            runCatching { dev.close() }
            activeDevice = null
            runCatching { closedFut?.get(3, TimeUnit.SECONDS) }
        }
        cleanupReaders()
        deviceClosedFuture = null
        stateRef.set(CameraLifecycleState.CLOSED)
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
            commandExecutor.submit { closeCameraSync("Shutdown") }.get(3, TimeUnit.SECONDS)
        }
        commandExecutor.shutdownNow()
        callbackThread.quitSafely()
        imageThread.quitSafely()
    }
}
