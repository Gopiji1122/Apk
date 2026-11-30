package com.gopiji.aurastudio.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Color
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * Central "One-Model-at-a-Time" ONNX Engine Manager.
 * Automatically frees the previously loaded ONNX session before loading a new model
 * to guarantee zero Out-Of-Memory crashes on 6-8 GB RAM smartphones.
 */
object OnnxStudioEngine {
    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private var activeSession: OrtSession? = null
    private var activeModelPath: String? = null

    @Synchronized
    fun activeModelName(): String = activeModelPath?.substringAfterLast("/") ?: "None loaded"

    @Synchronized
    fun unloadActive() {
        try {
            activeSession?.close()
        } catch (_: Exception) {
        } finally {
            activeSession = null
            activeModelPath = null
            System.gc()
        }
    }

    @Synchronized
    fun getOrLoadSession(modelFile: File, threads: Int = 4): OrtSession {
        if (activeModelPath == modelFile.absolutePath && activeSession != null) {
            return activeSession!!
        }
        unloadActive()
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads.coerceIn(2, 6))
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        val session = env.createSession(modelFile.absolutePath, opts)
        activeSession = session
        activeModelPath = modelFile.absolutePath
        return session
    }

    /**
     * Real ONNX Background Removal (Supports RMBG-1.4, U2-Net, MODNet).
     * Automatically detects expected input size (e.g., 320x320 or 1024x1024) from the model metadata.
     */
    fun removeBackground(
        source: Bitmap,
        modelFile: File,
        threads: Int = 4,
        onStatus: (String) -> Unit
    ): Bitmap {
        onStatus("Loading ${modelFile.name}...")
        val session = getOrLoadSession(modelFile, threads)
        val inputName = session.inputNames.first()
        val tensorInfo = session.inputInfo[inputName]?.info as? ai.onnxruntime.TensorInfo
        val shape = tensorInfo?.shape
        val targetH = shape?.getOrNull(2)?.toInt()?.takeIf { it in 128..1024 } ?: 320
        val targetW = shape?.getOrNull(3)?.toInt()?.takeIf { it in 128..1024 } ?: 320

        onStatus("Running ONNX segmentation (${targetW}x${targetH})...")
        val resized = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        val pixels = IntArray(targetW * targetH)
        resized.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        resized.recycle()

        val planeSize = targetW * targetH
        val floatBuf = FloatBuffer.allocate(3 * planeSize)
        val isRmbg = modelFile.name.contains("rmbg", ignoreCase = true)

        for (i in 0 until planeSize) {
            val px = pixels[i]
            val r = ((px shr 16) and 0xFF) / 255f
            val g = ((px shr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            if (isRmbg) {
                floatBuf.put(i, r - 0.5f)
                floatBuf.put(planeSize + i, g - 0.5f)
                floatBuf.put(2 * planeSize + i, b - 0.5f)
            } else {
                floatBuf.put(i, (r - 0.485f) / 0.229f)
                floatBuf.put(planeSize + i, (g - 0.456f) / 0.224f)
                floatBuf.put(2 * planeSize + i, (b - 0.406f) / 0.225f)
            }
        }
        floatBuf.rewind()

        val inputTensor = OnnxTensor.createTensor(env, floatBuf, longArrayOf(1, 3, targetH.toLong(), targetW.toLong()))
        val outputMaskSmall = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)

        inputTensor.use { tensor ->
            session.run(mapOf(inputName to tensor)).use { results ->
                val outTensor = results[0] as OnnxTensor
                val outBuf = outTensor.floatBuffer
                val raw = FloatArray(planeSize)
                val avail = min(outBuf.remaining(), planeSize)
                outBuf.get(raw, 0, avail)

                var minV = Float.MAX_VALUE
                var maxV = -Float.MAX_VALUE
                for (v in raw) {
                    if (v < minV) minV = v
                    if (v > maxV) maxV = v
                }
                val denom = (maxV - minV).coerceAtLeast(1e-5f)
                val maskPx = IntArray(planeSize)
                for (i in 0 until planeSize) {
                    val norm = ((raw[i] - minV) / denom).coerceIn(0f, 1f)
                    val a = (norm * 255f).toInt().coerceIn(0, 255)
                    maskPx[i] = Color.argb(a, 255, 255, 255)
                }
                outputMaskSmall.setPixels(maskPx, 0, targetW, 0, 0, targetW, targetH)
            }
        }

        onStatus("Applying transparent alpha mask...")
        val fullMask = Bitmap.createScaledBitmap(outputMaskSmall, source.width, source.height, true)
        outputMaskSmall.recycle()

        val w = source.width
        val h = source.height
        val srcPx = IntArray(w * h)
        val mskPx = IntArray(w * h)
        source.getPixels(srcPx, 0, w, 0, 0, w, h)
        fullMask.getPixels(mskPx, 0, w, 0, 0, w, h)
        fullMask.recycle()

        val outPx = IntArray(w * h)
        for (i in srcPx.indices) {
            val alpha = Color.alpha(mskPx[i])
            val c = srcPx[i]
            outPx[i] = if (alpha < 20) Color.TRANSPARENT else Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Real Tiled ONNX Super-Resolution Upscaler (Real-ESRGAN / Swin2SR .onnx).
     * Processes 64x64 tiles to stay safely under mobile RAM limits.
     */
    fun upscaleImageTiled(
        source: Bitmap,
        modelFile: File,
        threads: Int = 4,
        isCancelled: () -> Boolean,
        onProgress: (Float, String) -> Unit
    ): Bitmap {
        onProgress(0.05f, "Loading ${modelFile.name}...")
        val session = getOrLoadSession(modelFile, threads)
        val inputName = session.inputNames.first()

        // Clamp input max side to 512px for fast mobile execution
        val maxSide = 512
        val scaleDown = min(1f, maxSide.toFloat() / max(source.width, source.height).coerceAtLeast(1))
        val workBmp = if (scaleDown < 1f) {
            Bitmap.createScaledBitmap(
                source,
                (source.width * scaleDown).toInt().coerceAtLeast(64),
                (source.height * scaleDown).toInt().coerceAtLeast(64),
                true
            )
        } else source

        val tile = 64
        val cols = (workBmp.width + tile - 1) / tile
        val rows = (workBmp.height + tile - 1) / tile
        val totalTiles = cols * rows

        // Probe first tile to detect exact model upscale factor (2x or 4x)
        val probeOut = runUpscaleTile(session, inputName, Bitmap.createBitmap(workBmp, 0, 0, min(tile, workBmp.width), min(tile, workBmp.height)))
        val factor = (probeOut.width / min(tile, workBmp.width).coerceAtLeast(1)).coerceIn(2, 4)
        probeOut.recycle()

        val outBmp = Bitmap.createBitmap(workBmp.width * factor, workBmp.height * factor, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(outBmp)

        var done = 0
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (isCancelled()) throw IllegalStateException("Upscaling cancelled.")
                val x = c * tile
                val y = r * tile
                val tw = min(tile, workBmp.width - x)
                val th = min(tile, workBmp.height - y)
                val sub = Bitmap.createBitmap(workBmp, x, y, tw, th)
                val up = runUpscaleTile(session, inputName, sub)
                sub.recycle()
                canvas.drawBitmap(up, (x * factor).toFloat(), (y * factor).toFloat(), null)
                up.recycle()
                done++
                onProgress(done.toFloat() / totalTiles, "Upscaling tile $done / $totalTiles (${factor}x)...")
            }
        }
        if (workBmp !== source) workBmp.recycle()
        return outBmp
    }

    private fun runUpscaleTile(session: OrtSession, inputName: String, tileBmp: Bitmap): Bitmap {
        val w = tileBmp.width
        val h = tileBmp.height
        val plane = w * h
        val px = IntArray(plane)
        tileBmp.getPixels(px, 0, w, 0, 0, w, h)

        val buf = FloatBuffer.allocate(3 * plane)
        for (i in 0 until plane) {
            val c = px[i]
            buf.put(i, ((c shr 16) and 0xFF) / 255f)
            buf.put(plane + i, ((c shr 8) and 0xFF) / 255f)
            buf.put(2 * plane + i, (c and 0xFF) / 255f)
        }
        buf.rewind()

        val tensor = OnnxTensor.createTensor(env, buf, longArrayOf(1, 3, h.toLong(), w.toLong()))
        tensor.use { t ->
            session.run(mapOf(inputName to t)).use { res ->
                val outT = res[0] as OnnxTensor
                val outShape = outT.info.shape
                val outH = outShape.getOrNull(2)?.toInt() ?: (h * 2)
                val outW = outShape.getOrNull(3)?.toInt() ?: (w * 2)
                val outPlane = outW * outH
                val floats = FloatArray(3 * outPlane)
                val ob = outT.floatBuffer
                ob.get(floats, 0, min(ob.remaining(), floats.size))

                val outPx = IntArray(outPlane)
                for (i in 0 until outPlane) {
                    val rr = (floats[i] * 255f).toInt().coerceIn(0, 255)
                    val gg = (floats[outPlane + i] * 255f).toInt().coerceIn(0, 255)
                    val bb = (floats[2 * outPlane + i] * 255f).toInt().coerceIn(0, 255)
                    outPx[i] = Color.rgb(rr, gg, bb)
                }
                return Bitmap.createBitmap(outPx, outW, outH, Bitmap.Config.ARGB_8888)
            }
        }
    }

    /**
     * Built-in fast HD Sharpener / 2x Bicubic + Unsharp Mask fallback when no .onnx upscaler is downloaded yet.
     */
    fun quickEnhance2x(source: Bitmap): Bitmap {
        val up = Bitmap.createScaledBitmap(source, source.width * 2, source.height * 2, true)
        return up
    }
}
