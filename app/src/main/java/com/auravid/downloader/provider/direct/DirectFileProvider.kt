package com.auravid.downloader.provider.direct

import com.auravid.downloader.core.storage.FileSanitizer
import com.auravid.downloader.domain.model.AvailabilityStatus
import com.auravid.downloader.domain.model.InspectResult
import com.auravid.downloader.domain.model.MediaCategory
import com.auravid.downloader.domain.model.MediaFormatOption
import com.auravid.downloader.domain.model.MediaInput
import com.auravid.downloader.domain.model.PlaylistEntry
import com.auravid.downloader.provider.MediaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.Locale

class DirectFileProvider(private val client: OkHttpClient) : MediaProvider {

    private val directMediaExt = setOf("mp4", "webm", "mkv", "mp3", "m4a", "aac", "ogg", "wav", "jpg", "jpeg", "png", "webp")
    private val mediaLinkRegex = Regex("""https?://[^\s"'<>]+\.(?:mp4|webm|mp3|m4a|m3u8|mpd)(?:\?[^\s"'<>]*)?""", RegexOption.IGNORE_CASE)

    override fun canHandle(input: MediaInput): Boolean = true

    override suspend fun inspect(input: MediaInput): InspectResult = withContext(Dispatchers.IO) {
        val host = runCatching { URI(input.url).host ?: "unknown" }.getOrDefault("unknown")
        val headRequest = Request.Builder().url(input.url).head().build()

        val headResult = runCatching {
            client.newCall(headRequest).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val contentType = resp.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase(Locale.US)
                val length = resp.header("Content-Length")?.toLongOrNull()
                val acceptRanges = resp.header("Accept-Ranges")?.contains("bytes", ignoreCase = true) == true
                val eTag = resp.header("ETag")
                val lastMod = resp.header("Last-Modified")
                val disposition = resp.header("Content-Disposition")
                HeadMeta(contentType, length, acceptRanges, eTag, lastMod, disposition)
            }
        }.getOrNull()

        val mime = headResult?.contentType ?: inferMimeFromUrl(input.url)
        val isDirectMedia = mime.startsWith("video/") || mime.startsWith("audio/") || mime.startsWith("image/")

        if (isDirectMedia) {
            val fileName = parseFilename(headResult?.contentDisposition, input.url, input.pageTitle, mime)
            val category = when {
                mime.startsWith("video/") -> MediaCategory.VIDEO
                mime.startsWith("audio/") -> MediaCategory.AUDIO
                mime.startsWith("image/") -> MediaCategory.IMAGE
                else -> MediaCategory.OTHER
            }
            return@withContext InspectResult(
                title = fileName,
                sourceUrl = input.url,
                sourceDomain = host,
                category = category,
                availability = AvailabilityStatus.DOWNLOADABLE,
                formats = listOf(
                    MediaFormatOption(
                        id = "direct_source",
                        label = "Original (${mime.substringAfter('/').uppercase(Locale.US)})",
                        url = input.url,
                        mimeType = mime,
                        sizeBytes = headResult?.contentLength
                    )
                ),
                expectedSizeBytes = headResult?.contentLength,
                supportsByteRanges = headResult?.supportsRanges == true,
                eTag = headResult?.eTag,
                lastModified = headResult?.lastModified
            )
        }

        // If HTML page, scan up to 256 KiB for ordinary exposed direct media links
        if (mime.contains("text/html")) {
            val discovered = scanPageForDirectLinks(input.url)
            if (discovered.isNotEmpty()) {
                return@withContext InspectResult(
                    title = input.pageTitle ?: "Media on $host",
                    sourceUrl = input.url,
                    sourceDomain = host,
                    category = MediaCategory.VIDEO,
                    availability = AvailabilityStatus.DOWNLOADABLE,
                    formats = discovered.mapIndexed { idx, entry ->
                        MediaFormatOption(
                            id = "found_$idx",
                            label = entry.title,
                            url = entry.url,
                            mimeType = entry.mimeType ?: "video/mp4",
                            isStream = entry.url.contains(".m3u8") || entry.url.contains(".mpd")
                        )
                    },
                    playlistItems = discovered
                )
            }
        }

        InspectResult(
            title = input.pageTitle ?: host,
            sourceUrl = input.url,
            sourceDomain = host,
            category = MediaCategory.OTHER,
            availability = AvailabilityStatus.UNSUPPORTED_OR_PROTECTED,
            explanation = "No directly downloadable non-DRM media was exposed at this URL. Open it in the in-app Browser to check playable streams."
        )
    }

    private fun scanPageForDirectLinks(pageUrl: String): List<PlaylistEntry> {
        val req = Request.Builder().url(pageUrl).get().build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val bodyStream = resp.body?.byteStream() ?: return@use emptyList()
                val buf = ByteArray(256 * 1024)
                val read = bodyStream.read(buf)
                if (read <= 0) return@use emptyList()
                val snippet = String(buf, 0, read, Charsets.UTF_8)
                mediaLinkRegex.findAll(snippet)
                    .map { it.value }
                    .distinct()
                    .take(20)
                    .mapIndexed { idx, foundUrl ->
                        val name = foundUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Media ${idx + 1}" }
                        PlaylistEntry(
                            id = "page_$idx",
                            title = FileSanitizer.sanitizeFilename(name, "mp4"),
                            url = foundUrl,
                            mimeType = inferMimeFromUrl(foundUrl),
                            downloadable = true,
                            selected = idx == 0
                        )
                    }
                    .toList()
            }
        }.getOrDefault(emptyList())
    }

    private fun inferMimeFromUrl(url: String): String {
        val clean = url.substringBefore('?').lowercase(Locale.US)
        val ext = clean.substringAfterLast('.', "")
        return when (ext) {
            "mp4" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "m3u8" -> "application/vnd.apple.mpegurl"
            "mpd" -> "application/dash+xml"
            else -> if (ext in directMediaExt) "application/octet-stream" else "text/html"
        }
    }

    private fun parseFilename(disposition: String?, url: String, pageTitle: String?, mime: String): String {
        val fromHeader = disposition?.let {
            Regex("""filename="?([^";]+)"?""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.getOrNull(1)
        }
        val fromUrl = url.substringBefore('?').substringAfterLast('/').takeIf { it.contains('.') }
        val raw = fromHeader ?: fromUrl ?: pageTitle ?: "aura_download"
        return FileSanitizer.sanitizeFilename(raw, FileSanitizer.extensionForMime(mime))
    }

    private data class HeadMeta(
        val contentType: String?,
        val contentLength: Long?,
        val supportsRanges: Boolean,
        val eTag: String?,
        val lastModified: String?,
        val contentDisposition: String?
    )
}
