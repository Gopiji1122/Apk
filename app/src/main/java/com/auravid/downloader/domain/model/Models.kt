package com.auravid.downloader.domain.model

enum class DownloadStatus {
    QUEUED, RUNNING, PAUSED, COMPLETE, FAILED, CANCELLED
}

enum class MediaCategory {
    VIDEO, AUDIO, IMAGE, STREAM_HLS, STREAM_DASH, METADATA_ONLY, OTHER
}

enum class AvailabilityStatus {
    DOWNLOADABLE,
    METADATA_ONLY_YOUTUBE,
    REQUIRES_HTTP_CONFIRMATION,
    UNSUPPORTED_OR_PROTECTED
}

data class MediaInput(
    val url: String,
    val pageTitle: String? = null,
    val contentTypeHint: String? = null,
    val allowHttp: Boolean = false
)

data class MediaFormatOption(
    val id: String,
    val label: String,
    val url: String,
    val mimeType: String,
    val sizeBytes: Long? = null,
    val isStream: Boolean = false
)

data class InspectResult(
    val title: String,
    val sourceUrl: String,
    val sourceDomain: String,
    val thumbnailUri: String? = null,
    val category: MediaCategory,
    val availability: AvailabilityStatus,
    val formats: List<MediaFormatOption> = emptyList(),
    val expectedSizeBytes: Long? = null,
    val supportsByteRanges: Boolean = false,
    val eTag: String? = null,
    val lastModified: String? = null,
    val explanation: String? = null,
    val playlistItems: List<PlaylistEntry> = emptyList()
)

data class PlaylistEntry(
    val id: String,
    val title: String,
    val url: String,
    val thumbnailUri: String? = null,
    val durationLabel: String? = null,
    val mimeType: String? = null,
    val downloadable: Boolean = false,
    val selected: Boolean = false
)

data class QuickSite(
    val id: String,
    val name: String,
    val url: String,
    val note: String,
    val isOfficialMetadataOnly: Boolean = false
)

data class DetectedBrowserMedia(
    val url: String,
    val title: String,
    val mimeType: String,
    val sizeBytes: Long? = null,
    val isStream: Boolean = false
)

data class StatusMediaItem(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val isVideo: Boolean,
    val lastModified: Long,
    val sizeBytes: Long
)
