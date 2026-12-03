package com.auravid.downloader.provider.youtube_metadata

import com.auravid.downloader.domain.model.AvailabilityStatus
import com.auravid.downloader.domain.model.InspectResult
import com.auravid.downloader.domain.model.MediaCategory
import com.auravid.downloader.domain.model.MediaInput
import com.auravid.downloader.domain.model.PlaylistEntry
import com.auravid.downloader.provider.MediaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.util.Locale

class YouTubeMetadataProvider(
    private val client: OkHttpClient,
    private val apiKeyProvider: suspend () -> String
) : MediaProvider {

    companion object {
        private val YT_HOSTS = setOf(
            "youtube.com", "www.youtube.com", "m.youtube.com",
            "music.youtube.com", "youtu.be"
        )

        fun extractVideoId(url: String): String? {
            val uri = runCatching { URI(url) }.getOrNull() ?: return null
            val host = uri.host?.lowercase(Locale.US) ?: return null
            if (host == "youtu.be") {
                return uri.path?.trim('/')?.substringBefore('/')?.takeIf { it.isNotBlank() }
            }
            val path = uri.path ?: ""
            if (path.startsWith("/shorts/")) {
                return path.removePrefix("/shorts/").substringBefore('/').takeIf { it.isNotBlank() }
            }
            if (path.startsWith("/embed/")) {
                return path.removePrefix("/embed/").substringBefore('/').takeIf { it.isNotBlank() }
            }
            val query = uri.rawQuery ?: return null
            return query.split('&')
                .mapNotNull { part ->
                    val kv = part.split('=', limit = 2)
                    if (kv.size == 2 && kv[0] == "v") kv[1] else null
                }
                .firstOrNull()
        }

        fun extractPlaylistId(url: String): String? {
            val uri = runCatching { URI(url) }.getOrNull() ?: return null
            val query = uri.rawQuery ?: return null
            return query.split('&')
                .mapNotNull { part ->
                    val kv = part.split('=', limit = 2)
                    if (kv.size == 2 && kv[0] == "list") kv[1] else null
                }
                .firstOrNull()
        }
    }

    override fun canHandle(input: MediaInput): Boolean {
        val host = runCatching { URI(input.url).host?.lowercase(Locale.US) }.getOrNull() ?: return false
        return host in YT_HOSTS
    }

    override suspend fun inspect(input: MediaInput): InspectResult = withContext(Dispatchers.IO) {
        val videoId = extractVideoId(input.url)
        val playlistId = extractPlaylistId(input.url)
        val apiKey = apiKeyProvider().trim()

        val explanation = "YouTube Terms of Service do not permit unofficial stream extraction. " +
            "Aura Vid Downloader supports official YouTube metadata, bookmarking, and opening in YouTube's official offline download feature."

        if (apiKey.isBlank()) {
            return@withContext InspectResult(
                title = input.pageTitle?.takeIf { it.isNotBlank() }
                    ?: when {
                        playlistId != null -> "YouTube Playlist ($playlistId)"
                        videoId != null -> "YouTube Video ($videoId)"
                        else -> "YouTube Link"
                    },
                sourceUrl = input.url,
                sourceDomain = "youtube.com",
                thumbnailUri = videoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" },
                category = MediaCategory.METADATA_ONLY,
                availability = AvailabilityStatus.METADATA_ONLY_YOUTUBE,
                explanation = "$explanation Add a YouTube Data API v3 key in Settings to load full playlist entries and titles."
            )
        }

        if (playlistId != null) {
            val entries = fetchPlaylistItems(playlistId, apiKey)
            return@withContext InspectResult(
                title = input.pageTitle?.takeIf { it.isNotBlank() } ?: "YouTube Playlist ($playlistId)",
                sourceUrl = input.url,
                sourceDomain = "youtube.com",
                thumbnailUri = entries.firstOrNull()?.thumbnailUri,
                category = MediaCategory.METADATA_ONLY,
                availability = AvailabilityStatus.METADATA_ONLY_YOUTUBE,
                explanation = explanation,
                playlistItems = entries
            )
        }

        if (videoId != null) {
            val meta = fetchVideoMetadata(videoId, apiKey)
            return@withContext InspectResult(
                title = meta?.first ?: input.pageTitle ?: "YouTube Video ($videoId)",
                sourceUrl = input.url,
                sourceDomain = "youtube.com",
                thumbnailUri = meta?.second ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
                category = MediaCategory.METADATA_ONLY,
                availability = AvailabilityStatus.METADATA_ONLY_YOUTUBE,
                explanation = explanation
            )
        }

        InspectResult(
            title = input.pageTitle ?: "YouTube Link",
            sourceUrl = input.url,
            sourceDomain = "youtube.com",
            category = MediaCategory.METADATA_ONLY,
            availability = AvailabilityStatus.METADATA_ONLY_YOUTUBE,
            explanation = explanation
        )
    }

    private fun fetchVideoMetadata(videoId: String, apiKey: String): Pair<String, String?>? {
        val url = "https://www.googleapis.com/youtube/v3/videos?part=snippet&id=" +
            URLEncoder.encode(videoId, "UTF-8") + "&key=" + URLEncoder.encode(apiKey, "UTF-8")
        val request = Request.Builder().url(url).get().build()
        return runCatching {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string() ?: return@use null
                val items = JSONObject(body).optJSONArray("items") ?: return@use null
                if (items.length() == 0) return@use null
                val snippet = items.getJSONObject(0).getJSONObject("snippet")
                val title = snippet.optString("title", "YouTube Video")
                val thumb = snippet.optJSONObject("thumbnails")
                    ?.optJSONObject("high")
                    ?.optString("url")
                title to thumb
            }
        }.getOrNull()
    }

    private fun fetchPlaylistItems(playlistId: String, apiKey: String): List<PlaylistEntry> {
        val results = mutableListOf<PlaylistEntry>()
        var pageToken: String? = null
        var pagesFetched = 0

        while (pagesFetched < 3) {
            val tokenParam = if (!pageToken.isNullOrBlank()) "&pageToken=${URLEncoder.encode(pageToken, "UTF-8")}" else ""
            val url = "https://www.googleapis.com/youtube/v3/playlistItems?part=snippet&maxResults=25&playlistId=" +
                URLEncoder.encode(playlistId, "UTF-8") + tokenParam + "&key=" + URLEncoder.encode(apiKey, "UTF-8")
            val request = Request.Builder().url(url).get().build()
            val nextToken = runCatching {
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string() ?: return@use null
                    val json = JSONObject(body)
                    val items = json.optJSONArray("items") ?: return@use null
                    for (i in 0 until items.length()) {
                        val snippet = items.getJSONObject(i).optJSONObject("snippet") ?: continue
                        val vidId = snippet.optJSONObject("resourceId")?.optString("videoId").orEmpty()
                        if (vidId.isBlank()) continue
                        val title = snippet.optString("title", "Video $vidId")
                        val thumb = snippet.optJSONObject("thumbnails")
                            ?.optJSONObject("medium")
                            ?.optString("url")
                        results.add(
                            PlaylistEntry(
                                id = vidId,
                                title = title,
                                url = "https://www.youtube.com/watch?v=$vidId",
                                thumbnailUri = thumb,
                                downloadable = false
                            )
                        )
                    }
                    json.optString("nextPageToken", "").takeIf { it.isNotBlank() }
                }
            }.getOrNull()

            pagesFetched++
            if (nextToken == null) break
            pageToken = nextToken
        }
        return results
    }
}
