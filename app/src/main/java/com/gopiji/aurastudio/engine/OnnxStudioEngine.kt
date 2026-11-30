package com.gopiji.aurastudio.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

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
     * Pro ONNX Background Removal (RMBG-1.4, U2-Net, MODNet) with adjustable edge threshold.
     */
    fun removeBackground(
        source: Bitmap,
        modelFile: File,
        threads: Int = 4,
        edgeThreshold: Int = 24,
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

        onStatus("Applying smooth alpha mask...")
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
        val thr = edgeThreshold.coerceIn(5, 120)
        for (i in srcPx.indices) {
            val alpha = Color.alpha(mskPx[i])
            val c = srcPx[i]
            outPx[i] = if (alpha < thr) Color.TRANSPARENT else Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    /**
     * Composites a transparent cutout onto a Solid Color, Blurred Original (DSLR bokeh), or Custom Photo backdrop.
     */
    fun applyBackdrop(cutout: Bitmap, solidColor: Int?, customBg: Bitmap?, blurOriginal: Bitmap?): Bitmap {
        val w = cutout.width
        val h = cutout.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)

        when {
            customBg != null -> {
                c.drawBitmap(customBg, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            blurOriginal != null -> {
                val tiny = Bitmap.createScaledBitmap(blurOriginal, (w / 18).coerceAtLeast(16), (h / 18).coerceAtLeast(16), true)
                val blurred = Bitmap.createScaledBitmap(tiny, w, h, true)
                tiny.recycle()
                c.drawBitmap(blurred, 0f, 0f, null)
                blurred.recycle()
            }
            solidColor != null -> {
                c.drawColor(solidColor)
            }
        }
        c.drawBitmap(cutout, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /**
     * Seamless 64x64 Padded Tiled ONNX Super-Resolution Upscaler (Swin2SR / Real-ESRGAN).
     * Pads every edge tile to exact 64x64 using edge-pixel replication + 8px overlap to eliminate
     * both Reshape errors AND visible tile grid seams on ANY image aspect ratio!
     */
    fun upscaleImageTiled(
        source: Bitmap,
        modelFile: File,
        threads: Int = 4,
        isCancelled: () -> Boolean,
        onProgress: (Float, String) -> Unit
    ): Bitmap {
        onProgress(0.04f, "Loading ${modelFile.name}...")
        val session = getOrLoadSession(modelFile, threads)
        val inputName = session.inputNames.first()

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
        val overlap = 8
        val step = tile - overlap * 2 // 48px core stride

        val cols = max(1, (workBmp.width + step - 1) / step)
        val rows = max(1, (workBmp.height + step - 1) / step)
        val totalTiles = cols * rows

        // Probe with an exact 64x64 padded tile
        val pRaw = Bitmap.createBitmap(workBmp, 0, 0, min(tile, workBmp.width), min(tile, workBmp.height))
        val pPad = padTileToSize(pRaw, tile)
        val probeOut = runUpscaleTile(session, inputName, pPad)
        if (pPad !== pRaw) pPad.recycle()
        pRaw.recycle()
        val factor = (probeOut.width / tile).coerceIn(2, 4)
        probeOut.recycle()

        val outBmp = Bitmap.createBitmap(workBmp.width * factor, workBmp.height * factor, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)

        var done = 0
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (isCancelled()) throw IllegalStateException("Upscaling cancelled.")

                val coreX = c * step
                val coreY = r * step
                val coreW = min(step, workBmp.width - coreX)
                val coreH = min(step, workBmp.height - coreY)
                if (coreW <= 0 || coreH <= 0) continue

                val srcX = max(0, coreX - overlap)
                val srcY = max(0, coreY - overlap)
                val srcW = min(tile, workBmp.width - srcX)
                val srcH = min(tile, workBmp.height - srcY)

                val sub = Bitmap.createBitmap(workBmp, srcX, srcY, srcW, srcH)
                val padded = padTileToSize(sub, tile)
                val upFull = runUpscaleTile(session, inputName, padded)
                if (padded !== sub) padded.recycle()
                sub.recycle()

                // Crop only the clean inner core region so edges blend with zero seams
                val offsetX = (coreX - srcX) * factor
                val offsetY = (coreY - srcY) * factor
                val dstRect = Rect(
                    coreX * factor,
                    coreY * factor,
                    (coreX + coreW) * factor,
                    (coreY + coreH) * factor
                )
                val srcRect = Rect(
                    offsetX,
                    offsetY,
                    offsetX + coreW * factor,
                    offsetY + coreH * factor
                )
                canvas.drawBitmap(upFull, srcRect, dstRect, null)
                upFull.recycle()

                done++
                onProgress(done.toFloat() / totalTiles, "Upscaling tile $done / $totalTiles (${factor}x HD)...")
            }
        }
        if (workBmp !== source) workBmp.recycle()
        return outBmp
    }

    private fun padTileToSize(src: Bitmap, targetSize: Int): Bitmap {
        if (src.width == targetSize && src.height == targetSize) return src
        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(src, 0f, 0f, null)
        if (src.width < targetSize) {
            val rightStrip = Bitmap.createBitmap(src, src.width - 1, 0, 1, src.height)
            c.drawBitmap(rightStrip, null, Rect(src.width, 0, targetSize, src.height), null)
            rightStrip.recycle()
        }
        if (src.height < targetSize) {
            val bottomStrip = Bitmap.createBitmap(out, 0, src.height - 1, targetSize, 1)
            c.drawBitmap(bottomStrip, null, Rect(0, src.height, targetSize, targetSize), null)
            bottomStrip.recycle()
        }
        return out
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
     * Built-in fast 2x Unsharp-Mask HD Enhancer when no ONNX upscaler is downloaded yet.
     */
    fun quickEnhance2x(source: Bitmap): Bitmap {
        val w = (source.width * 2).coerceAtMost(2048)
        val h = (source.height * 2).coerceAtMost(2048)
        val up = Bitmap.createScaledBitmap(source, w, h, true)
        val px = IntArray(w * h)
        up.getPixels(px, 0, w, 0, 0, w, h)
        val out = px.clone()

        // Fast 3x3 sharpening pass
        for (y in 1 until h - 1) {
            val row = y * w
            for (x in 1 until w - 1) {
                val idx = row + x
                val c = px[idx]
                val l = px[idx - 1]
                val r = px[idx + 1]
                val t = px[idx - w]
                val b = px[idx + w]
                val rr = (5 * Color.red(c) - Color.red(l) - Color.red(r) - Color.red(t) - Color.red(b)).coerceIn(0, 255)
                val gg = (5 * Color.green(c) - Color.green(l) - Color.green(r) - Color.green(t) - Color.green(b)).coerceIn(0, 255)
                val bb = (5 * Color.blue(c) - Color.blue(l) - Color.blue(r) - Color.blue(t) - Color.blue(b)).coerceIn(0, 255)
                out[idx] = Color.argb(Color.alpha(c), rr, gg, bb)
            }
        }
        up.setPixels(out, 0, w, 0, 0, w, h)
        return up
    }
}
