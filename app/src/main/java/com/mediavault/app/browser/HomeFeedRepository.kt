package com.mediavault.app.browser

import com.mediavault.app.MediaVaultApp
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class HomeVideoItem(
    val id: String,
    val title: String,
    val channel: String,
    val thumbnailUrl: String,
    val watchUrl: String,
    val durationSeconds: Long
)

object HomeFeedRepository {

    suspend fun fetchVideos(query: String, limit: Int = 12): Result<List<HomeVideoItem>> =
        withContext(Dispatchers.IO) {
            val ready = MediaVaultApp.instance.awaitEngineReady()
            if (!ready) {
                return@withContext Result.failure(IllegalStateException("Engine is starting up..."))
            }
            runCatching {
                val request = YoutubeDLRequest("ytsearch$limit:$query").apply {
                    addOption("--flat-playlist")
                    addOption("--dump-single-json")
                    addOption("--no-warnings")
                    addOption("--skip-download")
                    addOption("--no-check-certificates")
                }
                val response = YoutubeDL.getInstance().execute(request)
                val raw = response.out.trim()
                val jsonStart = raw.indexOf('{')
                if (jsonStart < 0) return@runCatching emptyList()

                val root = JSONObject(raw.substring(jsonStart))
                val entries = root.optJSONArray("entries") ?: return@runCatching emptyList()
                val list = mutableListOf<HomeVideoItem>()
                for (i in 0 until entries.length()) {
                    val item = entries.optJSONObject(i) ?: continue
                    val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val title = item.optString("title").ifBlank { "YouTube Video" }
                    val channel = item.optString("channel")
                        .ifBlank { item.optString("uploader", "YouTube") }
                    val duration = item.optDouble("duration", 0.0).toLong().coerceAtLeast(0L)
                    val thumb = "https://i.ytimg.com/vi/$id/hqdefault.jpg"
                    val watchUrl = "https://m.youtube.com/watch?v=$id"
                    list.add(
                        HomeVideoItem(
                            id = id,
                            title = title,
                            channel = channel,
                            thumbnailUrl = thumb,
                            watchUrl = watchUrl,
                            durationSeconds = duration
                        )
                    )
                }
                list
            }
        }
}
