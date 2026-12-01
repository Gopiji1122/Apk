package com.mediavault.app.downloader

import android.content.Context
import com.mediavault.app.MediaVaultApp
import com.mediavault.app.browser.CookieHelper
import com.mediavault.app.browser.SniffedMedia
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object MediaExtractor {

    suspend fun extract(
        context: Context,
        url: String,
        fallbackStreams: List<SniffedMedia> = emptyList()
    ): Result<ExtractedMediaInfo> = withContext(Dispatchers.IO) {
        val ready = MediaVaultApp.instance.awaitEngineReady()
        if (!ready) {
            return@withContext Result.failure(
                IllegalStateException(
                    MediaVaultApp.instance.engineError.value ?: "Download engine is still initializing. Please try again."
                )
            )
        }
        val cookieFile = CookieHelper.exportCookiesForUrl(context, url)
        val primaryAttempt = runCatching {
            fetchWithYtDlp(url, cookieFile?.absolutePath)
        }
        if (primaryAttempt.isSuccess) {
            return@withContext primaryAttempt
        }

        // Fallback to first sniffed direct stream if yt-dlp couldn't parse the wrapper page
        val directStream = fallbackStreams.firstOrNull()
        if (directStream != null && directStream.url != url) {
            val fallbackAttempt = runCatching {
                fetchWithYtDlp(directStream.url, cookieFile?.absolutePath)
            }
            if (fallbackAttempt.isSuccess) {
                return@withContext fallbackAttempt
            }

            // Build a direct downloadable entry if stream metadata dump isn't supported
            return@withContext Result.success(
                ExtractedMediaInfo(
                    sourceUrl = directStream.url,
                    title = "Media_${System.currentTimeMillis() % 100000}",
                    uploader = "Web Stream",
                    thumbnailUrl = null,
                    durationSeconds = 0L,
                    videoFormats = listOf(
                        SelectableFormat(
                            id = "direct_best",
                            formatSelector = "best",
                            label = directStream.label,
                            badge = "DIRECT",
                            extension = "mp4",
                            isAudioOnly = false
                        )
                    ),
                    audioFormats = listOf(
                        SelectableFormat(
                            id = "direct_mp3",
                            formatSelector = "bestaudio/best",
                            label = "MP3 Audio (192 kbps)",
                            badge = "MP3",
                            extension = "mp3",
                            isAudioOnly = true,
                            audioBitrateKbps = 192
                        )
                    ),
                    cookiesFilePath = cookieFile?.absolutePath
                )
            )
        }

        primaryAttempt
    }

    private fun fetchWithYtDlp(url: String, cookiesPath: String?): ExtractedMediaInfo {
        val request = YoutubeDLRequest(url).apply {
            addOption("--dump-single-json")
            addOption("--no-warnings")
            addOption("--no-playlist")
            addOption("--skip-download")
            addOption("--no-check-certificates")
            addOption("--geo-bypass")
            if (url.contains("youtube.com", ignoreCase = true) || url.contains("youtu.be", ignoreCase = true)) {
                addOption("--extractor-args", "youtube:player_client=android_vr,android,web")
            }
            if (!cookiesPath.isNullOrBlank()) {
                addOption("--cookies", cookiesPath)
            }
        }

        val response = YoutubeDL.getInstance().execute(request)
        val rawOut = response.out.trim()
        val jsonStart = rawOut.indexOf('{')
        if (jsonStart < 0) {
            throw IllegalStateException("No media metadata found for this link.")
        }

        val root = JSONObject(rawOut.substring(jsonStart))
        val title = root.optString("title").ifBlank { "Video_${System.currentTimeMillis() % 100000}" }
        val uploader = root.optString("uploader").ifBlank { root.optString("extractor_key", "Web") }
        val thumbnail = root.optString("thumbnail").takeIf { it.isNotBlank() }
        val duration = root.optDouble("duration", 0.0).toLong().coerceAtLeast(0L)
        val formatsJson = root.optJSONArray("formats") ?: JSONArray()

        val bestAudioBytes = findBestAudioSize(formatsJson, duration)
        val videoFormats = buildVideoFormats(formatsJson, duration, bestAudioBytes)
        val audioFormats = buildAudioFormats(duration, bestAudioBytes)

        return ExtractedMediaInfo(
            sourceUrl = url,
            title = title,
            uploader = uploader,
            thumbnailUrl = thumbnail,
            durationSeconds = duration,
            videoFormats = videoFormats,
            audioFormats = audioFormats,
            cookiesFilePath = cookiesPath
        )
    }

    private fun findBestAudioSize(formats: JSONArray, duration: Long): Long {
        var bestSize = 0L
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val vcodec = f.optString("vcodec", "none")
            val acodec = f.optString("acodec", "none")
            if (vcodec == "none" && acodec != "none") {
                val sz = resolveFormatBytes(f, duration)
                if (sz > bestSize) bestSize = sz
            }
        }
        return if (bestSize > 0L) bestSize else if (duration > 0L) (duration * 16_000L) else 0L
    }

    private fun buildVideoFormats(
        formats: JSONArray,
        duration: Long,
        bestAudioBytes: Long
    ): List<SelectableFormat> {
        val byHeight = linkedMapOf<Int, SelectableFormat>()

        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            val vcodec = f.optString("vcodec", "none")
            if (vcodec == "none") continue

            val height = f.optInt("height", 0)
            if (height < 144) continue

            val acodec = f.optString("acodec", "none")
            val hasAudio = acodec != "none"
            val fps = f.optDouble("fps", 30.0).toInt().coerceAtLeast(0)
            val ext = f.optString("ext", "mp4").ifBlank { "mp4" }
            val rawBytes = resolveFormatBytes(f, duration)
            val totalBytes = if (rawBytes > 0L && !hasAudio) rawBytes + bestAudioBytes else rawBytes

            val qualityTag = when {
                height >= 2160 -> "4K UHD"
                height >= 1440 -> "2K QHD"
                height >= 1080 -> "Full HD"
                height >= 720 -> "HD"
                else -> "SD"
            }

            val fpsSuffix = if (fps >= 50) " • ${fps}fps" else ""
            val label = "${height}p $qualityTag$fpsSuffix"
            val selector = "bestvideo[height<=$height][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=$height]+bestaudio/best[height<=$height]/best"

            val candidate = SelectableFormat(
                id = "video_${height}p",
                formatSelector = selector,
                label = label,
                badge = if (height >= 1080) "MP4 • $qualityTag" else "MP4",
                extension = "mp4",
                isAudioOnly = false,
                height = height,
                fps = fps,
                estimatedSizeBytes = totalBytes
            )

            val existing = byHeight[height]
            if (existing == null ||
                (ext == "mp4" && candidate.fps >= existing.fps) ||
                candidate.estimatedSizeBytes > existing.estimatedSizeBytes
            ) {
                byHeight[height] = candidate
            }
        }

        val sorted = byHeight.values.sortedByDescending { it.height }
        if (sorted.isNotEmpty()) return sorted

        return listOf(
            SelectableFormat(
                id = "video_best",
                formatSelector = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best",
                label = "Best Quality Video",
                badge = "MP4",
                extension = "mp4",
                isAudioOnly = false,
                estimatedSizeBytes = 0L
            )
        )
    }

    private fun buildAudioFormats(duration: Long, bestAudioBytes: Long): List<SelectableFormat> {
        fun estimateKbps(kbps: Int): Long {
            return if (duration > 0L) (duration * kbps * 1000L) / 8L else bestAudioBytes
        }

        return listOf(
            SelectableFormat(
                id = "audio_mp3_320",
                formatSelector = "bestaudio/best",
                label = "MP3 High (320 kbps)",
                badge = "MP3",
                extension = "mp3",
                isAudioOnly = true,
                audioBitrateKbps = 320,
                estimatedSizeBytes = estimateKbps(320)
            ),
            SelectableFormat(
                id = "audio_mp3_192",
                formatSelector = "bestaudio/best",
                label = "MP3 Standard (192 kbps)",
                badge = "MP3",
                extension = "mp3",
                isAudioOnly = true,
                audioBitrateKbps = 192,
                estimatedSizeBytes = estimateKbps(192)
            ),
            SelectableFormat(
                id = "audio_mp3_128",
                formatSelector = "bestaudio/best",
                label = "MP3 Compact (128 kbps)",
                badge = "MP3",
                extension = "mp3",
                isAudioOnly = true,
                audioBitrateKbps = 128,
                estimatedSizeBytes = estimateKbps(128)
            ),
            SelectableFormat(
                id = "audio_m4a_best",
                formatSelector = "bestaudio[ext=m4a]/bestaudio/best",
                label = "M4A Original Audio",
                badge = "M4A",
                extension = "m4a",
                isAudioOnly = true,
                audioBitrateKbps = 192,
                estimatedSizeBytes = if (bestAudioBytes > 0L) bestAudioBytes else estimateKbps(160)
            )
        )
    }

    private fun resolveFormatBytes(f: JSONObject, duration: Long): Long {
        val exact = f.optLong("filesize", 0L)
        if (exact > 0L) return exact
        val approx = f.optLong("filesize_approx", 0L)
        if (approx > 0L) return approx
        val tbr = f.optDouble("tbr", 0.0)
        if (tbr > 0.0 && duration > 0L) {
            return ((tbr * 1000.0 * duration) / 8.0).toLong()
        }
        return 0L
    }
}
