package com.auravid.downloader.provider.dash

import com.auravid.downloader.domain.model.AvailabilityStatus
import com.auravid.downloader.domain.model.InspectResult
import com.auravid.downloader.domain.model.MediaCategory
import com.auravid.downloader.domain.model.MediaFormatOption
import com.auravid.downloader.domain.model.MediaInput
import com.auravid.downloader.provider.MediaProvider
import java.net.URI
import java.util.Locale

class SupportedDashProvider : MediaProvider {
    override fun canHandle(input: MediaInput): Boolean {
        val lowerUrl = input.url.lowercase(Locale.US)
        val mime = input.contentTypeHint?.lowercase(Locale.US).orEmpty()
        return lowerUrl.contains(".mpd") || mime.contains("application/dash+xml")
    }

    override suspend fun inspect(input: MediaInput): InspectResult {
        val host = runCatching { URI(input.url).host ?: "unknown" }.getOrDefault("unknown")
        val title = input.pageTitle?.takeIf { it.isNotBlank() }
            ?: input.url.substringAfterLast('/').substringBefore('?').ifBlank { "DASH Stream" }
        return InspectResult(
            title = title,
            sourceUrl = input.url,
            sourceDomain = host,
            category = MediaCategory.STREAM_DASH,
            availability = AvailabilityStatus.DOWNLOADABLE,
            formats = listOf(
                MediaFormatOption(
                    id = "dash_auto",
                    label = "DASH Offline Stream (Media3)",
                    url = input.url,
                    mimeType = "application/dash+xml",
                    isStream = true
                )
            ),
            explanation = "Non-DRM DASH manifest ready for Media3 offline caching."
        )
    }
}
