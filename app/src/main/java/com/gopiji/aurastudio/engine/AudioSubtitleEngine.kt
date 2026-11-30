package com.gopiji.aurastudio.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs

data class SubtitleSegment(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String
)

object AudioSubtitleEngine {

    fun formatSrtTime(ms: Long): String {
        val totalSec = ms / 1000L
        val millis = ms % 1000L
        val sec = totalSec % 60L
        val min = (totalSec / 60L) % 60L
        val hr = totalSec / 3600L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hr, min, sec, millis)
    }

    fun toSrtText(segments: List<SubtitleSegment>): String {
        val sb = StringBuilder()
        segments.forEachIndexed { idx, seg ->
            sb.append(idx + 1).append("\n")
            sb.append(formatSrtTime(seg.startMs)).append(" --> ").append(formatSrtTime(seg.endMs)).append("\n")
            sb.append(seg.text.trim()).append("\n\n")
        }
        return sb.toString()
    }

    /**
     * Decodes audio track from any MP4 / MP3 / M4A / WAV file completely offline using Android MediaExtractor + MediaCodec,
     * detects speech segments via energy-based VAD, and prepares timestamped subtitle blocks ready for Whisper ONNX or quick editing.
     */
    fun extractSpeechSegments(
        context: Context,
        uri: Uri,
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

        onStatus("Decoding audio (${sampleRate} Hz, ${channels}ch)...")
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
                if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    sawOutputEOS = true
                }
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

                    if (avgAmp > 550) {
                        if (!inSpeech) {
                            inSpeech = true
                            segStartMs = currentMs
                        }
                        silenceMs = 0L
                    } else if (inSpeech) {
                        silenceMs += frameDurationMs
                        if (silenceMs >= 650L) {
                            val end = (currentMs - silenceMs / 2).coerceAtLeast(segStartMs + 400L)
                            segments.add(
                                SubtitleSegment(
                                    index = segments.size + 1,
                                    startMs = segStartMs,
                                    endMs = end,
                                    text = "Speech segment #${segments.size + 1} (tap to edit)"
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
            segments.add(
                SubtitleSegment(
                    index = segments.size + 1,
                    startMs = segStartMs,
                    endMs = currentMs,
                    text = "Speech segment #${segments.size + 1} (tap to edit)"
                )
            )
        }

        codec.stop()
        codec.release()
        extractor.release()
        return segments
    }

    fun exportSrtFile(segments: List<SubtitleSegment>, outFile: File): File {
        outFile.writeText(toSrtText(segments))
        return outFile
    }
}
