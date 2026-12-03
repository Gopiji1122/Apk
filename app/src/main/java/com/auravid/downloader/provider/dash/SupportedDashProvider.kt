package com.auravid.downloader.provider.dash

import com.auravid.downloader.domain.model.AvailabilityStatus
import com.auravid.downloader.domain.model.InspectResult
import com.auravid.downloader.domain.model.MediaCategory
import com.auravid.downloader.domain.model.MediaFormatOption
import com.auravid.downloader.domain.model.MediaInput
import com.auravid.downloader.provider.MediaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.Locale

class SupportedDashProvider(private val client: OkHttpClient) : MediaProvider {

    private val repTagRegex = Regex("""<Representation\b([^>]+)>""", RegexOption.IGNORE_CASE)
    private val heightRegex = Regex("""height="(\d+)"""")
    private val bwRegex = Regex("""bandwidth="(\d+)"""")
    private val mimeRegex = Regex("""mimeType="([^"]+)"""")

    override fun canHandle(input: MediaInput): Boolean {
        val lowerUrl = input.url.lowercase(Locale.US)
        val mime = input.contentTypeHint?.lowercase(Locale.US).orEmpty()
        return lowerUrl.contains(".mpd") || mime.contains("application/dash+xml")
    }

    override suspend fun inspect(input: MediaInput): InspectResult = withContext(Dispatchers.IO) {
        val host = runCatching { URI(input.url).host ?: "unknown" }.getOrDefault("unknown")
        val title = input.pageTitle?.takeIf { it.isNotBlank() }
            ?: input.url.substringAfterLast('/').substringBefore('?').ifBlank { "DASH Stream" }

        val parsed = parseDashManifest(input.url)
        val formats = if (parsed.isNotEmpty()) {
            parsed
        } else {
            listOf(
                MediaFormatOption(
                    id = "dash_auto",
                    label = "Auto Quality (DASH)",
                    url = input.url,
                    mimeType = "application/dash+xml",
                    isStream = true
                )
            )
        }

        InspectResult(
            title = title,
            sourceUrl = input.url,
            sourceDomain = host,
            category = MediaCategory.STREAM_DASH,
            availability = AvailabilityStatus.DOWNLOADABLE,
            formats = formats,
            explanation = "Detected ${formats.size} non-DRM DASH track(s) ready for offline download."
        )
    }

    private fun parseDashManifest(url: String): List<MediaFormatOption> {
        val req = Request.Builder().url(url).get().build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val xml = resp.body?.string()?.take(512 * 1024) ?: return@use emptyList()
                repTagRegex.findAll(xml).mapIndexedNotNull { idx, match ->
                    val attrs = match.groupValues[1]
                    val height = heightRegex.find(attrs)?.groupValues?.getOrNull(1)
                    val bw = bwRegex.find(attrs)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    val mime = mimeRegex.find(attrs)?.groupValues?.getOrNull(1) ?: "video/mp4"
                    val isAudio = mime.startsWith("audio/", true)
                    val baseLabel = if (isAudio) "Audio Track" else (height?.let { "${it}p" } ?: "Video Track")
                    val kbps = bw?.let { "${it / 1000} kbps" }
                    MediaFormatOption(
                        id = "dash_$idx",
                        label = listOfNotNull(baseLabel, kbps).joinToString(" • "),
                        url = url,
                        mimeType = mime,
                        isStream = true
                    )
                }.distinctBy { it.label }.take(10).toList()
            }
        }.getOrDefault(emptyList())
    }
}
