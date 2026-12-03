package com.auravid.downloader.provider.ytdlp

import android.content.Context
import android.net.Uri
import com.auravid.downloader.AuraApplication
import com.auravid.downloader.domain.model.AvailabilityStatus
import com.auravid.downloader.domain.model.InspectResult
import com.auravid.downloader.domain.model.MediaCategory
import com.auravid.downloader.domain.model.MediaFormatOption
import com.auravid.downloader.domain.model.MediaInput
import com.auravid.downloader.domain.model.PlaylistEntry
import com.auravid.downloader.provider.MediaProvider
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class YtDlpMediaProvider(
    private val context: Context
) : MediaProvider {

    private data class CachedInspect(val result: InspectResult, val ts: Long)
    private val cache = ConcurrentHashMap<String, CachedInspect>()

    companion object {
        private const val CACHE_TTL_MS = 10L * 60L * 1000L

        private val SUPPORTED_DOMAINS = listOf(
            "youtube.com", "youtu.be", "music.youtube.com",
            "instagram.com", "facebook.com", "fb.watch",
            "x.com", "twitter.com", "tiktok.com",
            "vimeo.com", "dailymotion.com", "soundcloud.com",
            "reddit.com", "pinterest.com", "pin.it", "twitch.tv"
        )

        fun buildYtDlpTaskUrl(
            sourceUrl: String,
            formatSelector: String,
            isAudioOnly: Boolean,
            audioBitrateKbps: Int,
            extension: String,
            cookiesPath: String?
        ): String {
            val builder = Uri.Builder()
                .scheme("ytdlp")
                .authority("download")
                .appendQueryParameter("url", sourceUrl)
                .appendQueryParameter("fmt", formatSelector)
                .appendQueryParameter("audio", isAudioOnly.toString())
                .appendQueryParameter("bitrate", audioBitrateKbps.toString())
                .appendQueryParameter("ext", extension)
            if (!cookiesPath.isNullOrBlank()) {
                builder.appendQueryParameter("cookies", cookiesPath)
            }
            return builder.build().toString()
        }
    }

    override fun canHandle(input: MediaInput): Boolean {
        val host = runCatching { URI(input.url).host?.lowercase(Locale.US) }.getOrNull() ?: return false
        return SUPPORTED_DOMAINS.any { host == it || host.endsWith(".$it") }
    }

    override suspend fun inspect(input: MediaInput): InspectResult = withContext(Dispatchers.IO) {
        val url = input.url
        val cached = cache[url]
        if (cached != null && (System.currentTimeMillis() - cached.ts) < CACHE_TTL_MS) {
            return@withContext cached.result
        }

        val ready = AuraApplication.instance.awaitEngineReady()
        val domain = runCatching { URI(url).host.orEmpty() }.getOrDefault("")
        if (!ready) {
            return@withContext InspectResult(
                title = input.pageTitle ?: "Engine Starting",
                sourceUrl = url,
                sourceDomain = domain,
                category = MediaCategory.VIDEO,
                availability = AvailabilityStatus.UNSUPPORTED_OR_PROTECTED,
                explanation = "Download engine is still initializing. Please try again in a few seconds."
            )
        }

        val cookieFile = YtDlpCookieHelper.exportCookiesForUrl(context, url)
        val isPlaylistOnly = url.contains("youtube.com/playlist", ignoreCase = true)

        val result = runCatching {
            if (isPlaylistOnly) {
                inspectPlaylist(url, domain, cookieFile?.absolutePath)
            } else {
                inspectSingleVideo(url, domain, cookieFile?.absolutePath)
            }
        }.getOrElse { err ->
            InspectResult(
                title = input.pageTitle ?: "Extraction Error",
                sourceUrl = url,
                sourceDomain = domain,
                category = MediaCategory.VIDEO,
                availability = AvailabilityStatus.UNSUPPORTED_OR_PROTECTED,
                explanation = err.localizedMessage ?: "Could not extract formats from this link."
            )
        }

        if (result.availability == AvailabilityStatus.DOWNLOADABLE) {
            cache[url] = CachedInspect(result, System.currentTimeMillis())
        }
        result
    }

    private fun inspectPlaylist(url: String, domain: String, cookiesPath: String?): InspectResult {
        val request = YoutubeDLRequest(url).apply {
            addOption("--flat-playlist")
            addOption("--dump-single-json")
            addOption("--no-warnings")
            addOption("--skip-download")
            addOption("--no-check-certificates")
            addOption("--socket-timeout", "15")
            if (!cookiesPath.isNullOrBlank()) addOption("--cookies", cookiesPath)
        }
        val response = YoutubeDL.getInstance().execute(request)
        val raw = response.out.trim()
        val jsonStart = raw.indexOf('{')
        if (jsonStart < 0) throw IllegalStateException("Could not read playlist metadata.")

        val root = JSONObject(raw.substring(jsonStart))
        val title = root.optString("title").ifBlank { "YouTube Playlist" }
        val entriesJson = root.optJSONArray("entries") ?: JSONArray()

        val items = mutableListOf<PlaylistEntry>()
        for (i in 0 until entriesJson.length()) {
            val e = entriesJson.optJSONObject(i) ?: continue
            val id = e.optString("id").takeIf { it.isNotBlank() } ?: continue
            val itemTitle = e.optString("title").ifBlank { "Video ${i + 1}" }
            val watchUrl = e.optString("url").takeIf { it.startsWith("http") }
                ?: "https://www.youtube.com/watch?v=$id"
            val taskUrl = buildYtDlpTaskUrl(
                sourceUrl = watchUrl,
                formatSelector = "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=720]+bestaudio/best[height<=720]/best",
                isAudioOnly = false,
                audioBitrateKbps = 192,
                extension = "mp4",
                cookiesPath = cookiesPath
            )
            items.add(
                PlaylistEntry(
                    id = id,
                    title = itemTitle,
                    url = taskUrl,
                    thumbnailUri = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                    mimeType = "video/mp4",
                    downloadable = true,
                    selected = true
                )
            )
        }

        val formats = listOf(
            MediaFormatOption("pl_1080", "1080p Full HD (MP4)", buildYtDlpTaskUrl(url, "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/best[height<=1080]/best", false, 192, "mp4", cookiesPath), "video/mp4"),
            MediaFormatOption("pl_720", "720p HD (MP4)", buildYtDlpTaskUrl(url, "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/best[height<=720]/best", false, 192, "mp4", cookiesPath), "video/mp4"),
            MediaFormatOption("pl_mp3", "MP3 Audio (192 kbps)", buildYtDlpTaskUrl(url, "bestaudio/best", true, 192, "mp3", cookiesPath), "audio/mpeg")
        )

        return InspectResult(
            title = "$title (${items.size} videos)",
            sourceUrl = url,
            sourceDomain = domain,
            thumbnailUri = items.firstOrNull()?.thumbnailUri,
            category = MediaCategory.VIDEO,
            availability = AvailabilityStatus.DOWNLOADABLE,
            formats = formats,
            playlistItems = items
        )
    }

    private fun inspectSingleVideo(url: String, domain: String, cookiesPath: String?): InspectResult {
        val request = YoutubeDLRequest(url).apply {
            addOption("--dump-single-json")
            addOption("--no-warnings")
            addOption("--no-playlist")
            addOption("--skip-download")
            addOption("--no-check-certificates")
            addOption("--no-check-formats")
            addOption("--socket-timeout", "15")
            addOption("--geo-bypass")
            if (!cookiesPath.isNullOrBlank()) addOption("--cookies", cookiesPath)
        }

        val response = YoutubeDL.getInstance().execute(request)
        val raw = response.out.trim()
        val jsonStart = raw.indexOf('{')
        if (jsonStart < 0) throw IllegalStateException("No downloadable media found.")

        val root = JSONObject(raw.substring(jsonStart))
        val title = root.optString("title").ifBlank { "Video_${System.currentTimeMillis() % 100000}" }
        val thumbnail = root.optString("thumbnail").takeIf { it.isNotBlank() }
        val duration = root.optDouble("duration", 0.0).toLong().coerceAtLeast(0L)
        val formatsJson = root.optJSONArray("formats") ?: JSONArray()

        val bestAudioBytes = findBestAudioSize(formatsJson, duration)
        val options = mutableListOf<MediaFormatOption>()

        // Video options grouped by height
        val byHeight = linkedMapOf<Int, MediaFormatOption>()
        for (i in 0 until formatsJson.length()) {
            val f = formatsJson.optJSONObject(i) ?: continue
            if (f.optString("vcodec", "none") == "none") continue
            val height = f.optInt("height", 0)
            if (height < 144) continue

            val hasAudio = f.optString("acodec", "none") != "none"
            val rawBytes = resolveBytes(f, duration)
            val totalBytes = if (rawBytes > 0L && !hasAudio) rawBytes + bestAudioBytes else rawBytes
            val tag = when {
                height >= 2160 -> "4K"
                height >= 1440 -> "2K"
                height >= 1080 -> "Full HD"
                height >= 720 -> "HD"
                else -> "SD"
            }
            val selector = "bestvideo[height<=$height][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=$height]+bestaudio/best[height<=$height]/best"
            val taskUrl = buildYtDlpTaskUrl(url, selector, false, 192, "mp4", cookiesPath)
            val candidate = MediaFormatOption(
                id = "v_${height}p",
                label = "${height}p $tag (MP4)",
                url = taskUrl,
                mimeType = "video/mp4",
                sizeBytes = totalBytes.takeIf { it > 0L }
            )
            val existing = byHeight[height]
            if (existing == null || (candidate.sizeBytes ?: 0L) > (existing.sizeBytes ?: 0L)) {
                byHeight[height] = candidate
            }
        }

        val sortedVideos = byHeight.entries.sortedByDescending { it.key }.map { it.value }
        if (sortedVideos.isNotEmpty()) {
            options.addAll(sortedVideos)
        } else {
            options.add(
                MediaFormatOption(
                    id = "v_best",
                    label = "Best Quality (MP4)",
                    url = buildYtDlpTaskUrl(url, "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best", false, 192, "mp4", cookiesPath),
                    mimeType = "video/mp4"
                )
            )
        }

        // Audio options (MP3 320/192/128 + M4A)
        fun estAudio(kbps: Int): Long? = if (duration > 0L) (duration * kbps * 1000L) / 8L else bestAudioBytes.takeIf { it > 0L }
        options.add(MediaFormatOption("a_mp3_320", "MP3 High (320 kbps)", buildYtDlpTaskUrl(url, "bestaudio/best", true, 320, "mp3", cookiesPath), "audio/mpeg", estAudio(320)))
        options.add(MediaFormatOption("a_mp3_192", "MP3 Standard (192 kbps)", buildYtDlpTaskUrl(url, "bestaudio/best", true, 192, "mp3", cookiesPath), "audio/mpeg", estAudio(192)))
        options.add(MediaFormatOption("a_mp3_128", "MP3 Compact (128 kbps)", buildYtDlpTaskUrl(url, "bestaudio/best", true, 128, "mp3", cookiesPath), "audio/mpeg", estAudio(128)))
        options.add(MediaFormatOption("a_m4a", "M4A Original Audio", buildYtDlpTaskUrl(url, "bestaudio[ext=m4a]/bestaudio/best", true, 192, "m4a", cookiesPath), "audio/mp4", bestAudioBytes.takeIf { it > 0L } ?: estAudio(160)))

        return InspectResult(
            title = title,
            sourceUrl = url,
            sourceDomain = domain,
            thumbnailUri = thumbnail,
            category = MediaCategory.VIDEO,
            availability = AvailabilityStatus.DOWNLOADABLE,
            formats = options,
            expectedSizeBytes = options.firstOrNull()?.sizeBytes
        )
    }

    private fun findBestAudioSize(formats: JSONArray, duration: Long): Long {
        var best = 0L
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            if (f.optString("vcodec", "none") == "none" && f.optString("acodec", "none") != "none") {
                val sz = resolveBytes(f, duration)
                if (sz > best) best = sz
            }
        }
        return if (best > 0L) best else if (duration > 0L) duration * 16_000L else 0L
    }

    private fun resolveBytes(f: JSONObject, duration: Long): Long {
        val exact = f.optLong("filesize", 0L)
        if (exact > 0L) return exact
        val approx = f.optLong("filesize_approx", 0L)
        if (approx > 0L) return approx
        val tbr = f.optDouble("tbr", 0.0)
        if (tbr > 0.0 && duration > 0L) return ((tbr * 1000.0 * duration) / 8.0).toLong()
        return 0L
    }
}
