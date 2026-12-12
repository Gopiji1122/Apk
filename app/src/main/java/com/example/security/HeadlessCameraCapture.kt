package com.example.security

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.util.Size
import androidx.core.content.ContextCompat
import com.example.data.SecurityReportRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream

/**
 * Headless Camera2 + ImageReader front-camera capture utility.
 * Opens the front camera with no UI preview, captures a single JPEG in under 1 second,
 * saves it into private internal storage (filesDir/intruders/), and immediately closes the camera.
 */
object HeadlessCameraCapture {

    private const val TAG = "HeadlessCameraCapture"
    private const val CAPTURE_TIMEOUT_MS = 950L
    private val captureMutex = Mutex()

    @SuppressLint("MissingPermission")
    suspend fun captureFrontSelfie(context: Context): String? = captureMutex.withLock {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Camera permission not granted; skipping intruder capture.")
            return@withLock null
        }

        withContext(Dispatchers.IO) {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return@withContext null

            val frontCameraId = findFrontCameraId(cameraManager) ?: run {
                Log.w(TAG, "No front-facing camera found on device.")
                return@withContext null
            }

            val characteristics = cameraManager.getCameraCharacteristics(frontCameraId)
            val sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 270
            val captureSize = chooseOptimalJpegSize(characteristics)

            val thread = HandlerThread("GuardCamera2Thread").apply { start() }
            val handler = Handler(thread.looper)

            var cameraDevice: CameraDevice? = null
            var captureSession: CameraCaptureSession? = null
            var imageReader: ImageReader? = null

            try {
                val jpegBytesDeferred = CompletableDeferred<ByteArray?>()

                imageReader = ImageReader.newInstance(
                    captureSize.width,
                    captureSize.height,
                    ImageFormat.JPEG,
                    2
                ).apply {
                    setOnImageAvailableListener({ reader ->
                        val image = runCatching { reader.acquireLatestImage() }.getOrNull()
                        if (image != null) {
                            try {
                                val buffer = image.planes[0].buffer
                                val bytes = ByteArray(buffer.remaining())
                                buffer.get(bytes)
                                jpegBytesDeferred.complete(bytes)
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed reading JPEG buffer", e)
                                jpegBytesDeferred.complete(null)
                            } finally {
                                image.close()
                            }
                        }
                    }, handler)
                }

                val openedDeviceDeferred = CompletableDeferred<CameraDevice?>()
                cameraManager.openCamera(
                    frontCameraId,
                    object : CameraDevice.StateCallback() {
                        override fun onOpened(camera: CameraDevice) {
                            openedDeviceDeferred.complete(camera)
                        }

                        override fun onDisconnected(camera: CameraDevice) {
                            camera.close()
                            openedDeviceDeferred.complete(null)
                        }

                        override fun onError(camera: CameraDevice, error: Int) {
                            Log.e(TAG, "Camera open error: $error")
                            camera.close()
                            openedDeviceDeferred.complete(null)
                        }
                    },
                    handler
                )

                cameraDevice = withTimeoutOrNull(500L) { openedDeviceDeferred.await() }
                    ?: return@withContext null

                val sessionDeferred = CompletableDeferred<CameraCaptureSession?>()
                val surface = imageReader.surface

                @Suppress("DEPRECATION")
                cameraDevice.createCaptureSession(
                    listOf(surface),
                    object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            sessionDeferred.complete(session)
                        }

                        override fun onConfigureFailed(session: CameraCaptureSession) {
                            sessionDeferred.complete(null)
                        }
                    },
                    handler
                )

                captureSession = withTimeoutOrNull(350L) { sessionDeferred.await() }
                    ?: return@withContext null

                val captureRequest = cameraDevice.createCaptureRequest(
                    CameraDevice.TEMPLATE_STILL_CAPTURE
                ).apply {
                    addTarget(surface)
                    set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                    set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                    set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
                    set(CaptureRequest.JPEG_QUALITY, 82.toByte())
                    set(CaptureRequest.JPEG_ORIENTATION, sensorOrientation)
                }.build()

                captureSession.capture(captureRequest, null, handler)

                val jpegBytes = withTimeoutOrNull(CAPTURE_TIMEOUT_MS) {
                    jpegBytesDeferred.await()
                } ?: return@withContext null

                savePrivateIntruderPhoto(context, jpegBytes)
            } catch (e: Exception) {
                Log.e(TAG, "Headless camera capture failed", e)
                null
            } finally {
                runCatching { captureSession?.close() }
                runCatching { cameraDevice?.close() }
                runCatching { imageReader?.close() }
                runCatching {
                    thread.quitSafely()
                }
            }
        }
    }

    private fun findFrontCameraId(cameraManager: CameraManager): String? {
        return runCatching {
            cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            }
        }.getOrNull()
    }

    private fun chooseOptimalJpegSize(characteristics: CameraCharacteristics): Size {
        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(ImageFormat.JPEG).orEmpty()
        if (sizes.isEmpty()) return Size(640, 480)
        // Prefer a compact fast resolution around 640x480..1280x960 for sub-1s capture
        val preferred = sizes
            .filter { it.width in 480..1280 && it.height in 360..960 }
            .minByOrNull { kotlin.math.abs(it.width - 800) }
        return preferred ?: sizes.minByOrNull { it.width * it.height } ?: Size(640, 480)
    }

    private fun savePrivateIntruderPhoto(context: Context, jpegBytes: ByteArray): String? {
        return runCatching {
            val dir = File(context.filesDir, SecurityReportRepository.INTRUDERS_DIR_NAME)
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val noMedia = File(dir, ".nomedia")
            if (!noMedia.exists()) {
                noMedia.createNewFile()
            }
            val file = File(dir, "intruder_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                out.write(jpegBytes)
                out.flush()
            }
            file.absolutePath
        }.onFailure {
            Log.e(TAG, "Failed saving private intruder image", it)
        }.getOrNull()
    }
}
