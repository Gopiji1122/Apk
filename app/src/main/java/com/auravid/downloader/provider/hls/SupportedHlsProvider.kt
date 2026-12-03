package com.auravid.downloader.provider.hls

import com.auravid.downloader.domain.model.AvailabilityStatus
import com.auravid.downloader.domain.model.InspectResult
import com.auravid.downloader.domain.model.MediaCategory
import com.auravid.downloader.domain.model.MediaFormatOption
import com.auravid.downloader.domain.model.MediaInput
import com.auravid.downloader.provider.MediaProvider
import java.net.URI
import java.util.Locale

class SupportedHlsProvider : MediaProvider {
    override fun canHandle(input: MediaInput): Boolean {
        val lowerUrl = input.url.lowercase(Locale.US)
        val mime = input.contentTypeHint?.lowercase(Locale.US).orEmpty()
        return lowerUrl.contains(".m3u8") ||
            mime.contains("application/vnd.apple.mpegurl") ||
            mime.contains("application/x-mpegurl")
    }

    override suspend fun inspect(input: MediaInput): InspectResult {
        val host = runCatching { URI(input.url).host ?: "unknown" }.getOrDefault("unknown")
        val title = input.pageTitle?.takeIf { it.isNotBlank() }
            ?: input.url.substringAfterLast('/').substringBefore('?').ifBlank { "HLS Stream" }
        return InspectResult(
            title = title,
            sourceUrl = input.url,
            sourceDomain = host,
            category = MediaCategory.STREAM_HLS,
            availability = AvailabilityStatus.DOWNLOADABLE,
            formats = listOf(
                MediaFormatOption(
                    id = "hls_auto",
                    label = "HLS Offline Stream (Media3)",
                    url = input.url,
                    mimeType = "application/vnd.apple.mpegurl",
                    isStream = true
                )
            ),
            explanation = "Non-DRM HLS manifest ready for Media3 offline caching."
        )
    }
}
