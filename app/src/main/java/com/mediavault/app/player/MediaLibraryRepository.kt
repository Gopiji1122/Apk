package com.mediavault.app.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.mediavault.app.data.LocalMediaItem
import com.mediavault.app.storage.FileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object MediaLibraryRepository {

    private val videoExts = setOf("mp4", "mkv", "webm", "mov", "3gp", "avi")
    private val audioExts = setOf("mp3", "m4a", "aac", "ogg", "wav", "flac", "opus")

    suspend fun loadDownloadedMedia(context: Context): List<LocalMediaItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) queryMediaStore(context) else listLegacy()
    }

    // Android 10+: files this app created in Downloads/MediaVault are readable without any storage permission.
    private fun queryMediaStore(context: Context): List<LocalMediaItem> {
        val out = mutableListOf<LocalMediaItem>()
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.SIZE,
            MediaStore.Downloads.DATE_MODIFIED, MediaStore.Downloads.MIME_TYPE
        )
        context.contentResolver.query(
            collection, projection,
            "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?", arrayOf("Download/${FileStore.FOLDER}/%"),
            "${MediaStore.Downloads.DATE_MODIFIED} DESC"
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Downloads._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
            val iSize = c.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
            val iDate = c.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)
            val iMime = c.getColumnIndexOrThrow(MediaStore.Downloads.MIME_TYPE)
            while (c.moveToNext()) {
                val name = c.getString(iName) ?: continue
                val mime = c.getString(iMime).orEmpty()
                val ext = name.substringAfterLast('.', "").lowercase()
                val isVideo = mime.startsWith("video/") || ext in videoExts
                val isAudio = mime.startsWith("audio/") || ext in audioExts
                if (!isVideo && !isAudio) continue
                val uri: Uri = ContentUris.withAppendedId(collection, c.getLong(iId))
                out += LocalMediaItem(
                    id = uri.toString(), name = name, uri = uri, filePath = uri.toString(),
                    isVideo = isVideo && !(mime.startsWith("audio/")),
                    sizeBytes = c.getLong(iSize), dateModifiedSeconds = c.getLong(iDate)
                )
            }
        }
        return out
    }

    private fun listLegacy(): List<LocalMediaItem> {
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FileStore.FOLDER)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles().orEmpty()
            .filter { it.isFile && it.length() > 0L }
            .mapNotNull { file ->
                val ext = file.extension.lowercase()
                val isVideo = ext in videoExts
                if (!isVideo && ext !in audioExts) return@mapNotNull null
                LocalMediaItem(
                    id = file.absolutePath, name = file.name, uri = Uri.fromFile(file), filePath = file.absolutePath,
                    isVideo = isVideo, sizeBytes = file.length(), dateModifiedSeconds = file.lastModified() / 1000L
                )
            }
            .sortedByDescending { it.dateModifiedSeconds }
    }
}
