package com.auravid.downloader.provider.hls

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

class SupportedHlsProvider(private val client: OkHttpClient) : MediaProvider {

    private val resRegex = Regex("""RESOLUTION=(\d+x\d+)""", RegexOption.IGNORE_CASE)
    private val bwRegex = Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
    private val uriAttrRegex = Regex("""URI="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val nameAttrRegex = Regex("""NAME="([^"]+)"""", RegexOption.IGNORE_CASE)

    override fun canHandle(input: MediaInput): Boolean {
        val lowerUrl = input.url.lowercase(Locale.US)
        val mime = input.contentTypeHint?.lowercase(Locale.US).orEmpty()
        return lowerUrl.contains(".m3u8") ||
            mime.contains("application/vnd.apple.mpegurl") ||
            mime.contains("application/x-mpegurl")
    }

    override suspend fun inspect(input: MediaInput): InspectResult = withContext(Dispatchers.IO) {
        val baseUri = runCatching { URI(input.url) }.getOrNull()
        val host = baseUri?.host ?: "unknown"
        val title = input.pageTitle?.takeIf { it.isNotBlank() }
            ?: input.url.substringAfterLast('/').substringBefore('?').ifBlank { "HLS Stream" }

        val parsedFormats = parseHlsManifest(input.url, baseUri)
        val formats = if (parsedFormats.isNotEmpty()) {
            parsedFormats
        } else {
            listOf(
                MediaFormatOption(
                    id = "hls_auto",
                    label = "Auto Quality (HLS)",
                    url = input.url,
                    mimeType = "application/vnd.apple.mpegurl",
                    isStream = true
                )
            )
        }

        InspectResult(
            title = title,
            sourceUrl = input.url,
            sourceDomain = host,
            category = MediaCategory.STREAM_HLS,
            availability = AvailabilityStatus.DOWNLOADABLE,
            formats = formats,
            explanation = "Detected ${formats.size} non-DRM HLS variant(s) ready for offline download."
        )
    }

    private fun parseHlsManifest(url: String, baseUri: URI?): List<MediaFormatOption> {
        val req = Request.Builder().url(url).get().build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val raw = resp.body?.string()?.take(512 * 1024) ?: return@use emptyList()
                val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val options = mutableListOf<MediaFormatOption>()

                for (i in lines.indices) {
                    val line = lines[i]
                    if (line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true) && i + 1 < lines.size) {
                        val nextLine = lines[i + 1]
                        if (nextLine.startsWith("#")) continue
                        val resolved = resolveUrl(baseUri, nextLine) ?: continue
                        val res = resRegex.find(line)?.groupValues?.getOrNull(1)
                        val heightLabel = res?.substringAfter('x')?.let { "${it}p" } ?: "Video"
                        val bw = bwRegex.find(line)?.groupValues?.getOrNull(1)?.toLongOrNull()
                        val kbps = bw?.let { "${it / 1000} kbps" }
                        val label = listOfNotNull(heightLabel, kbps).joinToString(" • ")
                        options.add(
                            MediaFormatOption(
                                id = "hls_v_$i",
                                label = label,
                                url = resolved,
                                mimeType = "video/mp4",
                                isStream = true
                            )
                        )
                    } else if (line.startsWith("#EXT-X-MEDIA:", ignoreCase = true) && line.contains("TYPE=AUDIO", ignoreCase = true)) {
                        val relUri = uriAttrRegex.find(line)?.groupValues?.getOrNull(1) ?: continue
                        val resolved = resolveUrl(baseUri, relUri) ?: continue
                        val trackName = nameAttrRegex.find(line)?.groupValues?.getOrNull(1) ?: "Audio Track"
                        options.add(
                            MediaFormatOption(
                                id = "hls_a_$i",
                                label = "$trackName (Audio)",
                                url = resolved,
                                mimeType = "audio/mp4",
                                isStream = true
                            )
                        )
                    }
                }
                options.distinctBy { it.url }
            }
        }.getOrDefault(emptyList())
    }

    private fun resolveUrl(base: URI?, target: String): String? {
        if (target.startsWith("http://", true) || target.startsWith("https://", true)) return target
        return runCatching { base?.resolve(target)?.toASCIIString() }.getOrNull()
    }
}
