package com.oneshot.camera.phase2.storage

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.oneshot.camera.phase2.model.SensorRawMetadata
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Phase2Storage {

    fun saveDngFile(context: Context, fileName: String, writer: (OutputStream) -> Unit): String {
        return saveBinary(context, "OneShotCamera/Phase2/RAW", fileName, "image/x-adobe-dng", writer)
    }

    fun saveProcessedJpeg(
        context: Context,
        fileName: String,
        bitmap: Bitmap,
        quality: Int = 97,
        meta: SensorRawMetadata? = null
    ): String {
        // Write JPEG to temp file first so ExifInterface can embed full camera metadata cleanly
        val tempFile = File(context.cacheDir, fileName)
        FileOutputStream(tempFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, fos)
        }
        if (meta != null) {
            runCatching {
                val exif = ExifInterface(tempFile.absolutePath)
                exif.setAttribute(ExifInterface.TAG_MAKE, Build.MANUFACTURER)
                exif.setAttribute(ExifInterface.TAG_MODEL, Build.MODEL)
                exif.setAttribute(ExifInterface.TAG_SOFTWARE, "OneShot Camera Phase 2 RAW Engine")
                val stamp = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date())
                exif.setAttribute(ExifInterface.TAG_DATETIME, stamp)
                exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, stamp)
                if (meta.exposureTimeNs > 0L) {
                    exif.setAttribute(ExifInterface.TAG_EXPOSURE_TIME, (meta.exposureTimeNs / 1e9).toString())
                }
                if (meta.isoSensitivity > 0) {
                    exif.setAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, meta.isoSensitivity.toString())
                }
                if (meta.focalLengthMm > 0f) {
                    exif.setAttribute(ExifInterface.TAG_FOCAL_LENGTH, "${(meta.focalLengthMm * 100).toInt()}/100")
                }
                if (meta.aperture > 0f) {
                    exif.setAttribute(ExifInterface.TAG_F_NUMBER, meta.aperture.toString())
                }
                exif.saveAttributes()
            }
        }
        val bytes = tempFile.readBytes()
        tempFile.delete()
        return saveBinary(context, "OneShotCamera/Phase2/Processed", fileName, "image/jpeg") { out ->
            out.write(bytes)
        }
    }

    fun saveReportFile(context: Context, fileName: String, mimeType: String, content: String): String {
        return saveBinary(context, "OneShotCamera/Phase2/Reports", fileName, mimeType) { out ->
            out.write(content.toByteArray(Charsets.UTF_8))
        }
    }

    private fun saveBinary(
        context: Context,
        subFolder: String,
        fileName: String,
        mimeType: String,
        writer: (OutputStream) -> Unit
    ): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/$subFolder")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("MediaStore insert failed for $fileName")
            context.contentResolver.openOutputStream(uri)?.use(writer)
                ?: throw IllegalStateException("OpenOutputStream failed for $fileName")
            "Downloads/$subFolder/$fileName"
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), subFolder).apply { mkdirs() }
            val file = File(dir, fileName)
            FileOutputStream(file).use(writer)
            file.absolutePath
        }
    }
}
