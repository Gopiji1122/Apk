package com.mediavault.app.downloader

import java.util.Locale

data class SelectableFormat(
    val id: String,
    val formatSelector: String,
    val label: String,
    val badge: String,
    val extension: String,
    val isAudioOnly: Boolean,
    val audioBitrateKbps: Int = 192,
    val height: Int = 0,
    val fps: Int = 0,
    val estimatedSizeBytes: Long = 0L
)

data class PlaylistVideoEntry(
    val id: String,
    val title: String,
    val url: String,
    val thumbnailUrl: String?
)

data class ExtractedMediaInfo(
    val sourceUrl: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long,
    val videoFormats: List<SelectableFormat>,
    val audioFormats: List<SelectableFormat>,
    val cookiesFilePath: String?,
    val isPlaylist: Boolean = false,
    val playlistEntries: List<PlaylistVideoEntry> = emptyList()
)

object FormatUtils {
    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Auto size"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatDuration(totalSeconds: Long): String {
        if (totalSeconds <= 0L) return ""
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return ""
        return when {
            seconds >= 3600 -> "${seconds / 3600}h ${(seconds % 3600) / 60}m"
            seconds >= 60 -> "${seconds / 60}m ${seconds % 60}s"
            else -> "${seconds}s"
        }
    }
}
