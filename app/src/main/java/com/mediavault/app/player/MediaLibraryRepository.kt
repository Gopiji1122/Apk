package com.mediavault.app.player

import android.net.Uri
import android.os.Environment
import com.mediavault.app.data.LocalMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object MediaLibraryRepository {

    private val videoExts = setOf("mp4", "mkv", "webm", "mov", "3gp", "avi")
    private val audioExts = setOf("mp3", "m4a", "aac", "ogg", "wav", "flac", "opus")

    suspend fun loadDownloadedMedia(): List<LocalMediaItem> = withContext(Dispatchers.IO) {
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "MediaVault"
        )
        if (!dir.exists() || !dir.isDirectory) return@withContext emptyList()

        dir.listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.length() > 0L }
            ?.mapNotNull { file ->
                val ext = file.extension.lowercase()
                val isVideo = ext in videoExts
                val isAudio = ext in audioExts
                if (!isVideo && !isAudio) return@mapNotNull null

                LocalMediaItem(
                    id = file.absolutePath,
                    name = file.name,
                    uri = Uri.fromFile(file),
                    filePath = file.absolutePath,
                    isVideo = isVideo,
                    sizeBytes = file.length(),
                    dateModifiedSeconds = file.lastModified() / 1000L
                )
            }
            ?.sortedByDescending { it.dateModifiedSeconds }
            ?.toList()
            ?: emptyList()
    }
}
