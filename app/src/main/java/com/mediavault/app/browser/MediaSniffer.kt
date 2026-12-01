package com.mediavault.app.browser

import android.net.Uri
import java.util.Locale

data class SniffedMedia(
    val url: String,
    val label: String,
    val isDirectStream: Boolean
)

object MediaSniffer {

    private val directStreamExtensions = listOf(
        ".mp4", ".m3u8", ".mpd", ".webm", ".mp3", ".m4a", ".aac", ".ogg", ".mov", ".mkv"
    )

    private val blockedNoiseKeywords = listOf(
        "doubleclick.net", "googlesyndication", "google-analytics",
        "adservice", "pixel.", "tracking", "telemetry", "beacon",
        ".ts?", ".m4s?", "init.mp4", "segment"
    )

    fun isYouTubePlaylistUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase(Locale.ROOT)
        if (!lower.contains("youtube.com") && !lower.contains("youtu.be")) return false
        return lower.contains("/playlist?list=") || lower.contains("&list=") || lower.contains("?list=")
    }

    fun extractYouTubeVideoId(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(url)
            val host = uri.host?.lowercase(Locale.ROOT) ?: return null
            when {
                host.contains("youtu.be") -> uri.lastPathSegment?.takeIf { it.length == 11 }
                host.contains("youtube.com") -> {
                    val v = uri.getQueryParameter("v")
                    if (!v.isNullOrBlank() && v.length == 11) return v
                    val segs = uri.pathSegments
                    val shortsIdx = segs.indexOf("shorts")
                    if (shortsIdx >= 0 && shortsIdx + 1 < segs.size) {
                        segs[shortsIdx + 1].takeIf { it.length == 11 }
                    } else null
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    fun isKnownMediaPage(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase(Locale.ROOT)
        return when {
            lower.contains("youtube.com/watch") ||
                lower.contains("youtube.com/shorts/") ||
                lower.contains("youtube.com/playlist") ||
                lower.contains("youtu.be/") ||
                lower.contains("music.youtube.com/watch") -> true

            lower.contains("instagram.com/reel/") ||
                lower.contains("instagram.com/reels/") ||
                lower.contains("instagram.com/p/") ||
                lower.contains("instagram.com/stories/") ||
                lower.contains("instagram.com/tv/") -> true

            lower.contains("facebook.com/watch") ||
                lower.contains("facebook.com/reel") ||
                lower.contains("facebook.com/share/v") ||
                lower.contains("facebook.com/share/r") ||
                lower.contains("fb.watch/") ||
                (lower.contains("facebook.com/") && lower.contains("/videos/")) -> true

            (lower.contains("x.com/") || lower.contains("twitter.com/")) &&
                lower.contains("/status/") -> true

            lower.contains("tiktok.com/") && lower.contains("/video/") -> true
            lower.contains("vimeo.com/") && lower.substringAfter("vimeo.com/").any { it.isDigit() } -> true
            lower.contains("dailymotion.com/video/") -> true
            lower.contains("soundcloud.com/") -> true
            lower.contains("reddit.com/r/") && lower.contains("/comments/") -> true
            lower.contains("pinterest.com/pin/") || lower.contains("pin.it/") -> true
            lower.contains("twitch.tv/videos/") || lower.contains("clips.twitch.tv/") -> true
            else -> false
        }
    }

    fun inspectNetworkRequest(requestUrl: String?): SniffedMedia? {
        if (requestUrl.isNullOrBlank()) return null
        val lower = requestUrl.lowercase(Locale.ROOT)
        if (blockedNoiseKeywords.any { lower.contains(it) }) return null
        if (lower.contains("googlevideo.com/videoplayback")) return null

        val matchedExt = directStreamExtensions.firstOrNull { ext ->
            val clean = lower.substringBefore("?").substringBefore("#")
            clean.endsWith(ext) || lower.contains("$ext?")
        } ?: return null

        val label = when (matchedExt) {
            ".m3u8" -> "HLS Video Stream (.m3u8)"
            ".mpd" -> "DASH Video Stream (.mpd)"
            ".mp3", ".m4a", ".aac", ".ogg" -> "Audio Stream (${matchedExt.uppercase(Locale.ROOT)})"
            else -> "Direct Video (${matchedExt.uppercase(Locale.ROOT)})"
        }
        return SniffedMedia(
            url = requestUrl,
            label = label,
            isDirectStream = true
        )
    }

    fun normalizeUserInputToUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return "https://www.google.com"
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        if (!trimmed.contains(" ") && trimmed.contains(".")) {
            return "https://$trimmed"
        }
        val encoded = Uri.encode(trimmed)
        return "https://www.google.com/search?q=$encoded"
    }

    fun extractFirstUrl(sharedText: String?): String? {
        if (sharedText.isNullOrBlank()) return null
        val regex = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
        return regex.find(sharedText)?.value
    }
}
