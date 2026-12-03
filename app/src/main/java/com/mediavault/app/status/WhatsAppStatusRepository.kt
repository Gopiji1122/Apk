package com.mediavault.app.status

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object WhatsAppStatusRepository {

    private const val PREFS_NAME = "mediavault_status_prefs"
    private const val KEY_WA_TREE_URI = "wa_tree_uri"
    private const val KEY_WAB_TREE_URI = "wab_tree_uri"

    fun getSavedTreeUri(context: Context, isBusiness: Boolean): Uri? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(if (isBusiness) KEY_WAB_TREE_URI else KEY_WA_TREE_URI, null)
            ?: return null
        val uri = Uri.parse(raw)
        val hasPerm = context.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
        return if (hasPerm) uri else null
    }

    fun saveTreeUri(context: Context, uri: Uri, isBusiness: Boolean) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(if (isBusiness) KEY_WAB_TREE_URI else KEY_WA_TREE_URI, uri.toString())
            .apply()
    }

    fun buildOpenDocumentTreeIntent(isBusiness: Boolean): Intent {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val docId = if (isBusiness) {
                "primary:Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses"
            } else {
                "primary:Android/media/com.whatsapp/WhatsApp/Media/.Statuses"
            }
            val initialUri = DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                docId
            )
            intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
        }
        return intent
    }

    suspend fun loadStatuses(context: Context, treeUri: Uri): List<StatusItem> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withContext emptyList()
        root.listFiles()
            .asSequence()
            .filter { file ->
                val name = file.name.orEmpty().lowercase()
                file.isFile &&
                    !name.startsWith(".") &&
                    (name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png") ||
                        name.endsWith(".webp") || name.endsWith(".mp4") || name.endsWith(".mkv"))
            }
            .map { file ->
                val name = file.name.orEmpty()
                val lower = name.lowercase()
                StatusItem(
                    uri = file.uri,
                    name = name,
                    isVideo = lower.endsWith(".mp4") || lower.endsWith(".mkv"),
                    sizeBytes = file.length(),
                    lastModified = file.lastModified()
                )
            }
            .sortedByDescending { it.lastModified }
            .toList()
    }

    suspend fun saveStatusToGallery(context: Context, item: StatusItem): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val ext = item.name.substringAfterLast('.', "").lowercase()
            val mimeType = when {
                item.isVideo -> if (ext == "mkv") "video/x-matroska" else "video/mp4"
                ext == "png" -> "image/png"
                ext == "webp" -> "image/webp"
                else -> "image/jpeg"
            }
            val fileName = "Status_${System.currentTimeMillis()}_${item.name}"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val collection = if (item.isVideo) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val relativePath = if (item.isVideo) {
                    "${Environment.DIRECTORY_MOVIES}/MediaVault_Statuses"
                } else {
                    "${Environment.DIRECTORY_PICTURES}/MediaVault_Statuses"
                }

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val destUri = context.contentResolver.insert(collection, values)
                    ?: throw IllegalStateException("Could not create MediaStore entry")

                context.contentResolver.openInputStream(item.uri)?.use { input ->
                    context.contentResolver.openOutputStream(destUri)?.use { output ->
                        input.copyTo(output)
                    }
                } ?: throw IllegalStateException("Unable to read status file")

                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                context.contentResolver.update(destUri, values, null, null)
                "Saved to Gallery ($relativePath)"
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "MediaVault_Statuses"
                ).apply { mkdirs() }
                val dest = File(dir, fileName)
                context.contentResolver.openInputStream(item.uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Unable to read status file")
                "Saved to ${dest.absolutePath}"
            }
        }
    }
}
