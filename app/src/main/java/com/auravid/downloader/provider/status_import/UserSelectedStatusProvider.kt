package com.auravid.downloader.provider.status_import

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.auravid.downloader.core.storage.MediaStoreSaver
import com.auravid.downloader.domain.model.StatusMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class UserSelectedStatusProvider(private val context: Context) {

    suspend fun listFromSafTree(treeUri: Uri): List<StatusMediaItem> = withContext(Dispatchers.IO) {
        val tree = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        tree.listFiles()
            .filter { it.isFile && isSupportedMedia(it.type, it.name) }
            .map { doc ->
                val mime = doc.type ?: guessMime(doc.name.orEmpty())
                StatusMediaItem(
                    uriString = doc.uri.toString(),
                    displayName = doc.name ?: "status_item",
                    mimeType = mime,
                    isVideo = mime.startsWith("video/"),
                    lastModified = doc.lastModified(),
                    sizeBytes = doc.length()
                )
            }
            .sortedByDescending { it.lastModified }
    }

    suspend fun saveCopyToGallery(item: StatusMediaItem, customTreeUri: Uri? = null): Uri = withContext(Dispatchers.IO) {
        val sourceUri = Uri.parse(item.uriString)
        val tempFile = File(context.cacheDir, "status_copy_${System.currentTimeMillis()}_${item.displayName}")
        try {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(tempFile).use { out ->
                    input.copyTo(out, 64 * 1024)
                }
            } ?: throw IllegalStateException("Cannot read selected status file")
            MediaStoreSaver.saveToSharedStorage(
                context = context,
                sourceFile = tempFile,
                desiredDisplayName = item.displayName,
                mimeType = item.mimeType,
                customSafTreeUri = customTreeUri
            )
        } finally {
            tempFile.delete()
        }
    }

    private fun isSupportedMedia(mime: String?, name: String?): Boolean {
        val m = mime ?: guessMime(name.orEmpty())
        return m.startsWith("image/") || m.startsWith("video/")
    }

    private fun guessMime(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "mp4", "mkv", "webm" -> "video/mp4"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "application/octet-stream"
        }
    }
}
