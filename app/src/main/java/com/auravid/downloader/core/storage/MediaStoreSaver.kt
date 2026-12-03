package com.auravid.downloader.core.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileInputStream
import java.io.IOException

object MediaStoreSaver {

    fun saveToSharedStorage(
        context: Context,
        sourceFile: File,
        desiredDisplayName: String,
        mimeType: String,
        customSafTreeUri: Uri? = null
    ): Uri {
        val safeName = FileSanitizer.sanitizeFilename(
            desiredDisplayName,
            FileSanitizer.extensionForMime(mimeType)
        )

        if (customSafTreeUri != null) {
            val tree = DocumentFile.fromTreeUri(context, customSafTreeUri)
            if (tree != null && tree.canWrite()) {
                val uniqueName = resolveUniqueSafName(tree, safeName)
                val targetDoc = tree.createFile(mimeType, uniqueName)
                    ?: throw IOException("Could not create SAF file for $uniqueName")
                context.contentResolver.openOutputStream(targetDoc.uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                    out.flush()
                } ?: throw IOException("Unable to open SAF output stream")
                return targetDoc.uri
            }
        }

        val resolver = context.contentResolver
        val isAudio = mimeType.startsWith("audio/")
        val isVideo = mimeType.startsWith("video/")
        val isImage = mimeType.startsWith("image/")

        val collection: Uri = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isVideo ->
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isAudio ->
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isImage ->
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else -> MediaStore.Files.getContentUri("external")
        }

        val relativeSubDir = when {
            isVideo -> "${Environment.DIRECTORY_MOVIES}/AuraVidDownloader"
            isAudio -> "${Environment.DIRECTORY_MUSIC}/AuraVidDownloader"
            isImage -> "${Environment.DIRECTORY_PICTURES}/AuraVidDownloader"
            else -> "${Environment.DIRECTORY_DOWNLOADS}/AuraVidDownloader"
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativeSubDir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val itemUri = resolver.insert(collection, values)
            ?: throw IOException("Failed to create MediaStore record for $safeName")

        try {
            resolver.openOutputStream(itemUri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
                out.flush()
            } ?: throw IOException("Failed to open MediaStore output stream")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(itemUri, doneValues, null, null)
            }
            return itemUri
        } catch (e: Exception) {
            resolver.delete(itemUri, null, null)
            throw e
        }
    }

    private fun resolveUniqueSafName(tree: DocumentFile, desiredName: String): String {
        if (tree.findFile(desiredName) == null) return desiredName
        val dot = desiredName.lastIndexOf('.')
        val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var counter = 1
        while (tree.findFile("${base}_$counter$ext") != null && counter < 999) {
            counter++
        }
        return "${base}_$counter$ext"
    }
}
