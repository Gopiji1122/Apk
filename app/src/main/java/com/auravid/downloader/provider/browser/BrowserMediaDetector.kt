package com.auravid.downloader.provider.browser

import com.auravid.downloader.core.storage.FileSanitizer
import com.auravid.downloader.domain.model.DetectedBrowserMedia
import java.util.Locale

object BrowserMediaDetector {
    private val SUPPORTED_EXTENSIONS = mapOf(
        "mp4" to "video/mp4",
        "webm" to "video/webm",
        "mp3" to "audio/mpeg",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        "ogg" to "audio/ogg",
        "m3u8" to "application/vnd.apple.mpegurl",
        "mpd" to "application/dash+xml"
    )

    private val BLOCKED_HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "googlevideo.com", "youtu.be")

    fun detectFromRequestUrl(url: String, pageTitle: String?): DetectedBrowserMedia? {
        if (!url.startsWith("https://", true) && !url.startsWith("http://", true)) return null
        val lower = url.lowercase(Locale.US)
        if (BLOCKED_HOSTS.any { lower.contains(it) }) return null

        val pathPart = lower.substringBefore('?').substringBefore('#')
        val ext = pathPart.substringAfterLast('.', "")
        val mime = SUPPORTED_EXTENSIONS[ext] ?: return null
        val isStream = ext == "m3u8" || ext == "mpd"
        val rawName = url.substringBefore('?').substringAfterLast('/').ifBlank {
            pageTitle ?: "detected_media.$ext"
        }
        return DetectedBrowserMedia(
            url = url,
            title = FileSanitizer.sanitizeFilename(rawName, ext),
            mimeType = mime,
            isStream = isStream
        )
    }
}
