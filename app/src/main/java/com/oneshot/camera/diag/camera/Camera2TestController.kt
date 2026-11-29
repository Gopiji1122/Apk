package com.oneshot.camera.diag.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.*
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import com.oneshot.camera.diag.model.SupportStatus
import com.oneshot.camera.diag.model.TestResult
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

class Camera2TestController(
    private val context: Context,
    private val onTestResult: (TestResult) -> Unit,
    private val onMetadataLog: (String) -> Unit
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val openCloseLock = Semaphore(1)

    private var backgroundThread: HandlerThread? = null
    private var backgroundHandler: Handler? = null

    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var jpegReader: ImageReader? = null
    private var rawReader: ImageReader? = null
    private var previewSurface: Surface? = null
    private var currentCameraId: String? = null
    private var currentCharacteristics: CameraCharacteristics? = null

    @Volatile private var pendingRawResult: TotalCaptureResult? = null
    @Volatile private var pendingRawImage: android.media.Image? = null

    fun startBackgroundThread() {
        if (backgroundThread != null) return
        backgroundThread = HandlerThread("OneShotCamera2Thread").also { it.start() }
        backgroundHandler = Handler(backgroundThread!!.looper)
    }

    fun stopBackgroundThread() {
        closeCamera()
        backgroundThread?.quitSafely()
        runCatching { backgroundThread?.join(1500) }
        backgroundThread = null
        backgroundHandler = null
    }

    @SuppressLint("MissingPermission")
    fun openCameraForPreview(cameraId: String, surface: Surface) {
        startBackgroundThread()
        closeCamera()
        previewSurface = surface
        currentCameraId = cameraId

        backgroundHandler?.post {
            try {
                if (!openCloseLock.tryAcquire(2500, TimeUnit.MILLISECONDS)) {
                    onTestResult(TestResult("Open Preview", cameraId, SupportStatus.TEST_FAILED, "Camera lock timeout"))
                    return@post
                }
                val chars = cameraManager.getCameraCharacteristics(cameraId)
                currentCharacteristics = chars
                val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
                val jpegSize = map?.getOutputSizes(ImageFormat.JPEG)?.maxByOrNull { it.width * it.height }
                val rawSize = map?.getOutputSizes(ImageFormat.RAW_SENSOR)?.maxByOrNull { it.width * it.height }

                jpegReader = jpegSize?.let {
                    ImageReader.newInstance(it.width, it.height, ImageFormat.JPEG, 2)
                }
                val hasRaw = chars.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                    ?.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW) == true && rawSize != null
                rawReader = if (hasRaw && rawSize != null) {
                    ImageReader.newInstance(rawSize.width, rawSize.height, ImageFormat.RAW_SENSOR, 2)
                } else null

                cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        openCloseLock.release()
                        cameraDevice = camera
                        createSession(camera, cameraId)
                    }

                    override fun onDisconnected(camera: CameraDevice) {
                        openCloseLock.release()
                        camera.close()
                        cameraDevice = null
                        onTestResult(TestResult("Camera State", cameraId, SupportStatus.TEST_FAILED, "Disconnected"))
                    }

                    override fun onError(camera: CameraDevice, error: Int) {
                        openCloseLock.release()
                        camera.close()
                        cameraDevice = null
                        onTestResult(TestResult("Camera State", cameraId, SupportStatus.TEST_FAILED, "Device error code $error"))
                    }
                }, backgroundHandler)
            } catch (e: Exception) {
                openCloseLock.release()
                onTestResult(TestResult("Open Preview", cameraId, SupportStatus.TEST_FAILED, e.message ?: "Exception"))
            }
        }
    }

    private fun createSession(camera: CameraDevice, cameraId: String) {
        val surface = previewSurface ?: return
        val targets = mutableListOf(surface)
        jpegReader?.surface?.let { targets.add(it) }
        rawReader?.surface?.let { targets.add(it) }

        try {
            @Suppress("DEPRECATION")
            camera.createCaptureSession(targets, object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(session: CameraCaptureSession) {
                    captureSession = session
                    try {
                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(surface)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                            set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                        }
                        session.setRepeatingRequest(req.build(), null, backgroundHandler)
                        onTestResult(TestResult("Live Preview", cameraId, SupportStatus.SUPPORTED, "Preview active"))
                    } catch (e: Exception) {
                        onTestResult(TestResult("Live Preview", cameraId, SupportStatus.TEST_FAILED, e.message ?: "Request failed"))
                    }
                }

                override fun onConfigureFailed(session: CameraCaptureSession) {
                    onTestResult(TestResult("Live Preview", cameraId, SupportStatus.TEST_FAILED, "Session configure failed"))
                }
            }, backgroundHandler)
        } catch (e: Exception) {
            onTestResult(TestResult("Live Preview", cameraId, SupportStatus.TEST_FAILED, e.message ?: "Session exception"))
        }
    }

    fun runAutofocusTest() {
        val camera = cameraDevice
        val session = captureSession
        val surface = previewSurface
        val camId = currentCameraId ?: "Unknown"
        if (camera == null || session == null || surface == null) {
            onTestResult(TestResult("Autofocus Test", camId, SupportStatus.TEST_FAILED, "Open live preview first"))
            return
        }
        backgroundHandler?.post {
            try {
                val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                    addTarget(surface)
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
                    set(CaptureRequest.CONTROL_AF_TRIGGER, CameraMetadata.CONTROL_AF_TRIGGER_START)
                }
                session.capture(req.build(), object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(
                        s: CameraCaptureSession,
                        r: CaptureRequest,
                        result: TotalCaptureResult
                    ) {
                        val afState = result.get(CaptureResult.CONTROL_AF_STATE)
                        val focusDist = result.get(CaptureResult.LENS_FOCUS_DISTANCE)
                        logMetadata("AF_TEST [Cam $camId]", result)
                        val ok = afState == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED ||
                            afState == CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED ||
                            afState == CaptureResult.CONTROL_AF_STATE_ACTIVE_SCAN
                        onTestResult(
                            TestResult(
                                "Autofocus Test",
                                camId,
                                if (ok) SupportStatus.SUPPORTED else SupportStatus.TEST_FAILED,
                                "AF_STATE=$afState, focusDist=${focusDist ?: "N/A"}"
                            )
                        )
                    }

                    override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) {
                        onTestResult(TestResult("Autofocus Test", camId, SupportStatus.TEST_FAILED, "Reason ${f.reason}"))
                    }
                }, backgroundHandler)
            } catch (e: Exception) {
                onTestResult(TestResult("Autofocus Test", camId, SupportStatus.TEST_FAILED, e.message ?: "AF error"))
            }
        }
    }

    fun runJpegCaptureTest() {
        val camera = cameraDevice
        val session = captureSession
        val reader = jpegReader
        val camId = currentCameraId ?: "Unknown"
        if (camera == null || session == null || reader == null) {
            onTestResult(TestResult("JPEG Capture", camId, SupportStatus.TEST_FAILED, "Preview/JPEG stream not ready"))
            return
        }
        backgroundHandler?.post {
            try {
                reader.setOnImageAvailableListener({ r ->
                    val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
                    try {
                        val buf = img.planes[0].buffer
                        val bytes = ByteArray(buf.remaining())
                        buf.get(bytes)
                        val outFile = File(context.cacheDir, "diag_cam${camId}_${System.currentTimeMillis()}.jpg")
                        FileOutputStream(outFile).use { it.write(bytes) }
                        onTestResult(
                            TestResult(
                                "JPEG Capture",
                                camId,
                                SupportStatus.SUPPORTED,
                                "${img.width}x${img.height}, ${bytes.size / 1024} KB saved to cache"
                            )
                        )
                    } catch (e: Exception) {
                        onTestResult(TestResult("JPEG Capture", camId, SupportStatus.TEST_FAILED, e.message ?: "Write error"))
                    } finally {
                        img.close()
                    }
                }, backgroundHandler)

                val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(reader.surface)
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                    set(CaptureRequest.JPEG_QUALITY, 95.toByte())
                }
                session.capture(req.build(), object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, res: TotalCaptureResult) {
                        logMetadata("JPEG [Cam $camId]", res)
                    }
                    override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) {
                        onTestResult(TestResult("JPEG Capture", camId, SupportStatus.TEST_FAILED, "Failure ${f.reason}"))
                    }
                }, backgroundHandler)
            } catch (e: Exception) {
                onTestResult(TestResult("JPEG Capture", camId, SupportStatus.TEST_FAILED, e.message ?: "Capture error"))
            }
        }
    }

    fun runRawDngCaptureTest() {
        val camera = cameraDevice
        val session = captureSession
        val reader = rawReader
        val chars = currentCharacteristics
        val camId = currentCameraId ?: "Unknown"

        if (reader == null || chars == null) {
            onTestResult(TestResult("RAW DNG Capture", camId, SupportStatus.UNSUPPORTED, "RAW_SENSOR not supported on camera $camId"))
            return
        }
        if (camera == null || session == null) {
            onTestResult(TestResult("RAW DNG Capture", camId, SupportStatus.TEST_FAILED, "Open live preview first"))
            return
        }
        backgroundHandler?.post {
            pendingRawImage?.close()
            pendingRawImage = null
            pendingRawResult = null

            reader.setOnImageAvailableListener({ r ->
                pendingRawImage = r.acquireLatestImage()
                tryWriteDng(camId, chars)
            }, backgroundHandler)

            try {
                val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE).apply {
                    addTarget(reader.surface)
                    set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                    set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                }
                session.capture(req.build(), object : CameraCaptureSession.CaptureCallback() {
                    override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, res: TotalCaptureResult) {
                        pendingRawResult = res
                        logMetadata("RAW_DNG [Cam $camId]", res)
                        tryWriteDng(camId, chars)
                    }
                    override fun onCaptureFailed(s: CameraCaptureSession, r: CaptureRequest, f: CaptureFailure) {
                        onTestResult(TestResult("RAW DNG Capture", camId, SupportStatus.TEST_FAILED, "Failure ${f.reason}"))
                    }
                }, backgroundHandler)
            } catch (e: Exception) {
                onTestResult(TestResult("RAW DNG Capture", camId, SupportStatus.TEST_FAILED, e.message ?: "RAW error"))
            }
        }
    }

    @Synchronized
    private fun tryWriteDng(camId: String, chars: CameraCharacteristics) {
        val img = pendingRawImage ?: return
        val res = pendingRawResult ?: return
        pendingRawImage = null
        pendingRawResult = null
        try {
            val outFile = File(context.cacheDir, "diag_cam${camId}_${System.currentTimeMillis()}.dng")
            DngCreator(chars, res).use { dng ->
                FileOutputStream(outFile).use { fos ->
                    dng.writeImage(fos, img)
                }
            }
            onTestResult(
                TestResult(
                    "RAW DNG Capture",
                    camId,
                    SupportStatus.SUPPORTED,
                    "${img.width}x${img.height}, ${outFile.length() / 1024} KB DNG written"
                )
            )
        } catch (e: Exception) {
            onTestResult(TestResult("RAW DNG Capture", camId, SupportStatus.TEST_FAILED, e.message ?: "DNG write failed"))
        } finally {
            img.close()
        }
    }

    @SuppressLint("MissingPermission")
    fun runOpenCloseReliabilityTest(cameraId: String, cycles: Int = 3) {
        startBackgroundThread()
        closeCamera()
        backgroundHandler?.post {
            var passed = 0
            val startAll = System.currentTimeMillis()
            for (i in 1..cycles) {
                val latch = CountDownLatch(1)
                var openedOk = false
                try {
                    cameraManager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                        override fun onOpened(camera: CameraDevice) {
                            openedOk = true
                            camera.close()
                            latch.countDown()
                        }
                        override fun onDisconnected(camera: CameraDevice) {
                            camera.close()
                            latch.countDown()
                        }
                        override fun onError(camera: CameraDevice, error: Int) {
                            camera.close()
                            latch.countDown()
                        }
                    }, backgroundHandler)
                    latch.await(3, TimeUnit.SECONDS)
                    if (openedOk) passed++
                    Thread.sleep(150)
                } catch (_: Exception) {
                    latch.countDown()
                }
            }
            val elapsed = System.currentTimeMillis() - startAll
            val status = if (passed == cycles) SupportStatus.SUPPORTED else SupportStatus.TEST_FAILED
            onTestResult(
                TestResult(
                    "Open/Close Reliability",
                    cameraId,
                    status,
                    "$passed/$cycles cycles passed in ${elapsed}ms"
                )
            )
        }
    }

    fun closeCamera() {
        try {
            openCloseLock.acquire()
            captureSession?.close()
            captureSession = null
            cameraDevice?.close()
            cameraDevice = null
            jpegReader?.close()
            jpegReader = null
            rawReader?.close()
            rawReader = null
            pendingRawImage?.close()
            pendingRawImage = null
        } catch (_: Exception) {
        } finally {
            openCloseLock.release()
        }
    }

    private fun logMetadata(tag: String, r: TotalCaptureResult) {
        val iso = r.get(CaptureResult.SENSOR_SENSITIVITY)
        val exp = r.get(CaptureResult.SENSOR_EXPOSURE_TIME)
        val fl = r.get(CaptureResult.LENS_FOCAL_LENGTH)
        val fd = r.get(CaptureResult.LENS_FOCUS_DISTANCE)
        val ae = r.get(CaptureResult.CONTROL_AE_STATE)
        val af = r.get(CaptureResult.CONTROL_AF_STATE)
        val awb = r.get(CaptureResult.CONTROL_AWB_STATE)
        onMetadataLog("$tag | ISO=$iso | Exp=${exp}ns | FL=${fl}mm | FD=$fd | AE=$ae AF=$af AWB=$awb")
    }
}
