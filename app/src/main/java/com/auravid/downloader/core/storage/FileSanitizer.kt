package com.auravid.downloader.core.storage

import java.util.Locale

object FileSanitizer {
    private val INVALID_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    private val MULTI_DOTS = Regex("\\.{2,}")

    fun sanitizeFilename(rawName: String, fallbackExtension: String = "bin"): String {
        val stripped = rawName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(MULTI_DOTS, "_")
            .replace(INVALID_CHARS, "_")
            .trim()
            .trim('.')

        val safeBase = if (stripped.isBlank() || stripped == "." || stripped == "..") {
            "aura_media_${System.currentTimeMillis()}.$fallbackExtension"
        } else {
            stripped
        }

        val capped = if (safeBase.length > 120) {
            val dotIdx = safeBase.lastIndexOf('.')
            if (dotIdx > 0 && safeBase.length - dotIdx <= 10) {
                val ext = safeBase.substring(dotIdx)
                safeBase.substring(0, 120 - ext.length) + ext
            } else {
                safeBase.substring(0, 120)
            }
        } else {
            safeBase
        }

        return if (capped.contains('.')) capped else "$capped.$fallbackExtension"
    }

    fun extensionForMime(mimeType: String?): String {
        val clean = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US) ?: return "bin"
        return when (clean) {
            "video/mp4" -> "mp4"
            "video/webm" -> "webm"
            "video/x-matroska" -> "mkv"
            "audio/mpeg" -> "mp3"
            "audio/mp4", "audio/aac" -> "m4a"
            "audio/ogg" -> "ogg"
            "audio/wav" -> "wav"
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "application/vnd.apple.mpegurl", "application/x-mpegurl" -> "m3u8"
            "application/dash+xml" -> "mpd"
            else -> "bin"
        }
    }
}
