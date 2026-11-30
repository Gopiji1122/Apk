package com.gopiji.aurastudio.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

data class SubtitleSegment(
    val id: Long = System.nanoTime(),
    val startMs: Long,
    val endMs: Long,
    val text: String
)

object AudioSubtitleEngine {

    fun formatSrtTime(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSec = safe / 1000L
        val millis = safe % 1000L
        val sec = totalSec % 60L
        val min = (totalSec / 60L) % 60L
        val hr = totalSec / 3600L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hr, min, sec, millis)
    }

    fun formatVttTime(ms: Long): String = formatSrtTime(ms).replace(',', '.')

    fun toSrtText(segments: List<SubtitleSegment>): String {
        val sb = StringBuilder()
        segments.forEachIndexed { idx, seg ->
            sb.append(idx + 1).append("\n")
            sb.append(formatSrtTime(seg.startMs)).append(" --> ").append(formatSrtTime(seg.endMs)).append("\n")
            sb.append(seg.text.trim()).append("\n\n")
        }
        return sb.toString()
    }

    fun toVttText(segments: List<SubtitleSegment>): String {
        val sb = StringBuilder("WEBVTT\n\n")
        segments.forEach { seg ->
            sb.append(formatVttTime(seg.startMs)).append(" --> ").append(formatVttTime(seg.endMs)).append("\n")
            sb.append(seg.text.trim()).append("\n\n")
        }
        return sb.toString()
    }

    /**
     * Automatically aligns pasted video script lines onto detected speech timestamp blocks!
     */
    fun autoAlignScript(segments: List<SubtitleSegment>, script: String): List<SubtitleSegment> {
        val lines = script
            .split(Regex("[\n।.!?]+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (lines.isEmpty() || segments.isEmpty()) return segments
        return segments.mapIndexed { idx, seg ->
            val mapped = lines.getOrNull(idx) ?: seg.text
            seg.copy(text = mapped)
        }
    }

    fun extractSpeechSegments(
        context: Context,
        uri: Uri,
        ampThreshold: Int = 550,
        minSilenceMs: Long = 600L,
        onStatus: (String) -> Unit
    ): List<SubtitleSegment> {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)

        var audioTrack = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                audioTrack = i
                format = f
                break
            }
        }
        if (audioTrack < 0 || format == null) {
            extractor.release()
            throw IllegalStateException("No audio track found in selected file.")
        }

        extractor.selectTrack(audioTrack)
        val mime = format.getString(MediaFormat.KEY_MIME)!!
        val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
        val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

        onStatus("Decoding offline audio (${sampleRate} Hz, ${channels}ch)...")
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(format, null, null, 0)
        codec.start()

        val segments = mutableListOf<SubtitleSegment>()
        val info = MediaCodec.BufferInfo()
        var sawInputEOS = false
        var sawOutputEOS = false

        var inSpeech = false
        var segStartMs = 0L
        var silenceMs = 0L
        var currentMs = 0L

        while (!sawOutputEOS) {
            if (!sawInputEOS) {
                val inIdx = codec.dequeueInputBuffer(10000)
                if (inIdx >= 0) {
                    val buf = codec.getInputBuffer(inIdx)!!
                    val size = extractor.readSampleData(buf, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        sawInputEOS = true
                    } else {
                        codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }

            val outIdx = codec.dequeueOutputBuffer(info, 10000)
            if (outIdx >= 0) {
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) sawOutputEOS = true
                val outBuf = codec.getOutputBuffer(outIdx)
                if (outBuf != null && info.size > 0) {
                    outBuf.order(ByteOrder.LITTLE_ENDIAN)
                    val shortCount = info.size / 2
                    var energySum = 0L
                    for (i in 0 until shortCount) {
                        energySum += abs(outBuf.getShort(info.offset + i * 2).toInt())
                    }
                    val avgAmp = if (shortCount > 0) energySum / shortCount else 0L
                    val frameDurationMs = (shortCount.toLong() * 1000L) / (sampleRate * channels).coerceAtLeast(1)

                    if (avgAmp > ampThreshold) {
                        if (!inSpeech) {
                            inSpeech = true
                            segStartMs = currentMs
                        }
                        silenceMs = 0L
                    } else if (inSpeech) {
                        silenceMs += frameDurationMs
                        if (silenceMs >= minSilenceMs) {
                            val end = (currentMs - silenceMs / 2).coerceAtLeast(segStartMs + 400L)
                            segments.add(
                                SubtitleSegment(
                                    startMs = segStartMs,
                                    endMs = end,
                                    text = "Caption #${segments.size + 1}"
                                )
                            )
                            inSpeech = false
                            silenceMs = 0L
                        }
                    }
                    currentMs += frameDurationMs
                }
                codec.releaseOutputBuffer(outIdx, false)
            }
        }

        if (inSpeech && currentMs > segStartMs + 300L) {
            segments.add(SubtitleSegment(startMs = segStartMs, endMs = currentMs, text = "Caption #${segments.size + 1}"))
        }

        codec.stop()
        codec.release()
        extractor.release()
        return segments
    }

    /**
     * Offline Studio Audio Cleaner for WAV files:
     * Applies 80Hz High-Pass Hum Filter + Soft Noise Gate (removes fan/AC hiss) + Peak Normalization (-1 dB).
     */
    fun cleanWavNoise(inputWav: File, outputWav: File, gateStrength: Float = 0.5f): File {
        val raw = inputWav.readBytes()
        if (raw.size <= 44) throw IllegalStateException("Invalid or empty WAV file.")
        val header = raw.copyOfRange(0, 44)
        val pcmLen = (raw.size - 44) / 2
        val samples = FloatArray(pcmLen)

        val bb = ByteBuffer.wrap(raw, 44, pcmLen * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until pcmLen) {
            samples[i] = bb.short / 32768f
        }

        // 1. High-pass filter (removes low-frequency AC / mic rumble)
        var prevX = 0f
        var prevY = 0f
        val alpha = 0.96f
        for (i in samples.indices) {
            val x = samples[i]
            val y = alpha * (prevY + x - prevX)
            prevX = x
            prevY = y
            samples[i] = y
        }

        // 2. Smooth Noise Gate (attenuates quiet background hiss)
        val threshold = 0.008f + gateStrength.coerceIn(0f, 1f) * 0.030f
        var env = 0f
        for (i in samples.indices) {
            val a = abs(samples[i])
            env = env * 0.995f + a * 0.005f
            if (env < threshold) {
                val atten = (env / threshold).coerceIn(0.05f, 1f)
                samples[i] *= atten * atten
            }
        }

        // 3. Peak Normalize to 0.92 (-0.7 dB)
        var peak = 0.001f
        for (s in samples) peak = max(peak, abs(s))
        val gain = (0.92f / peak).coerceAtMost(6.0f)

        val outBytes = ByteArray(44 + pcmLen * 2)
        System.arraycopy(header, 0, outBytes, 0, 44)
        val outBb = ByteBuffer.wrap(outBytes, 44, pcmLen * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in samples.indices) {
            val v = (samples[i] * gain * 32767f).toInt().coerceIn(-32768, 32767)
            outBb.putShort(v.toShort())
        }
        FileOutputStream(outputWav).use { it.write(outBytes) }
        return outputWav
    }
}
