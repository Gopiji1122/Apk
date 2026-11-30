package com.gopiji.aurastudio.data

import android.app.ActivityManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.gopiji.aurastudio.theme.StudioThemeMode
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

enum class ModelCategory(val folder: String, val label: String) {
    BG_REMOVER("bg_remover", "BG Remover"),
    UPSCALER("upscaler", "HD Upscaler"),
    VOICE_TTS("tts", "Voice TTS"),
    SUBTITLE_STT("stt", "Whisper STT"),
    DENOISER("denoiser", "Audio Denoiser")
}

data class CatalogModel(
    val id: String,
    val name: String,
    val category: ModelCategory,
    val sizeLabel: String,
    val description: String,
    val fileName: String,
    val downloadUrl: String
)

data class RamSnapshot(
    val usedMb: Long,
    val totalMb: Long,
    val availableMb: Long
)

class StudioStorage(private val context: Context) {
    private val prefs = context.getSharedPreferences("aura_studio_prefs", Context.MODE_PRIVATE)

    var themeMode: StudioThemeMode
        get() = StudioThemeMode.fromId(prefs.getString("theme_mode", StudioThemeMode.AMOLED.id))
        set(value) = prefs.edit().putString("theme_mode", value.id).apply()

    var threadCount: Int
        get() = prefs.getInt("cpu_threads", 4).coerceIn(2, 6)
        set(value) = prefs.edit().putInt("cpu_threads", value.coerceIn(2, 6)).apply()

    fun modelDir(cat: ModelCategory): File {
        val dir = File(context.filesDir, "models/${cat.folder}")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun exportDir(): File {
        val dir = File(context.filesDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun listModels(cat: ModelCategory): List<File> {
        return modelDir(cat)
            .listFiles { f -> f.isFile && f.name.endsWith(".onnx", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    fun listRecentExports(): List<File> {
        return exportDir()
            .listFiles { f -> f.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.take(25)
            ?: emptyList()
    }

    fun totalModelStorageMb(): Long {
        val root = File(context.filesDir, "models")
        if (!root.exists()) return 0L
        var bytes = 0L
        root.walkTopDown().forEach { if (it.isFile) bytes += it.length() }
        return bytes / (1024L * 1024L)
    }

    fun getRamSnapshot(): RamSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val total = mi.totalMem / (1024L * 1024L)
        val avail = mi.availMem / (1024L * 1024L)
        return RamSnapshot(usedMb = (total - avail).coerceAtLeast(0L), totalMb = total, availableMb = avail)
    }

    fun getDisplayName(uri: Uri): String {
        var name = "model_${System.currentTimeMillis()}.onnx"
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: name
        }
        return name
    }

    fun importOnnxModel(uri: Uri, cat: ModelCategory): File {
        val raw = getDisplayName(uri)
        val safe = if (raw.endsWith(".onnx", ignoreCase = true)) raw else "$raw.onnx"
        val dest = File(modelDir(cat), safe)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("Unable to read selected file.")
        return dest
    }

    /**
     * Saves PNG directly into Android Gallery (Pictures/AuraStudio) via MediaStore
     * AND keeps an internal copy for recent exports & quick sharing.
     */
    fun saveImageToGallery(bmp: Bitmap, prefix: String): Pair<File, String> {
        val fileName = "${prefix}_${System.currentTimeMillis() % 100000}.png"
        val internalFile = File(exportDir(), fileName)
        FileOutputStream(internalFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/AuraStudio")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                return internalFile to "Saved to Gallery → Pictures/AuraStudio/$fileName"
            }
        }
        return internalFile to "Saved internal copy: $fileName"
    }

    /**
     * Saves WAV / SRT / VTT directly into Downloads/AuraStudio via MediaStore (Android 10+).
     */
    fun saveFileToDownloads(sourceFile: File, mimeType: String): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, sourceFile.name)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/AuraStudio")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    sourceFile.inputStream().use { inp -> inp.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                context.contentResolver.update(uri, values, null, null)
                return "Saved to Downloads/AuraStudio/${sourceFile.name}"
            }
        }
        return "Saved: ${sourceFile.name}"
    }

    fun downloadModel(
        model: CatalogModel,
        isCancelled: () -> Boolean,
        onProgress: (Float, String) -> Unit
    ): File {
        val dest = File(modelDir(model.category), model.fileName)
        val part = File(modelDir(model.category), "${model.fileName}.part")
        val existingBytes = if (part.exists()) part.length() else 0L

        val conn = (URL(model.downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 30000
            instanceFollowRedirects = true
            if (existingBytes > 0) setRequestProperty("Range", "bytes=$existingBytes-")
        }
        val code = conn.responseCode
        val append = code == HttpURLConnection.HTTP_PARTIAL
        val contentLen = conn.contentLengthLong
        val totalBytes = if (append && contentLen > 0) existingBytes + contentLen else contentLen

        conn.inputStream.use { input ->
            FileOutputStream(part, append).use { output ->
                val buf = ByteArray(16 * 1024)
                var downloaded = if (append) existingBytes else 0L
                var lastEmit = 0L
                while (true) {
                    if (isCancelled()) throw IllegalStateException("Download cancelled.")
                    val r = input.read(buf)
                    if (r <= 0) break
                    output.write(buf, 0, r)
                    downloaded += r
                    val now = System.currentTimeMillis()
                    if (now - lastEmit > 150) {
                        val pct = if (totalBytes > 0) (downloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
                        val mb = downloaded / (1024f * 1024f)
                        onProgress(pct, String.format("%.1f MB downloaded", mb))
                        lastEmit = now
                    }
                }
            }
        }
        conn.disconnect()
        if (dest.exists()) dest.delete()
        part.renameTo(dest)
        return dest
    }

    fun shareFile(file: File, mime: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
    }

    companion object {
        val curatedCatalog = listOf(
            CatalogModel(
                id = "rmbg_14_q",
                name = "RMBG-1.4 Quantized",
                category = ModelCategory.BG_REMOVER,
                sizeLabel = "~44 MB",
                description = "High-precision subject cutout for thumbnails, portraits & product photos.",
                fileName = "rmbg_1.4_quantized.onnx",
                downloadUrl = "https://huggingface.co/briaai/RMBG-1.4/resolve/main/onnx/model_quantized.onnx"
            ),
            CatalogModel(
                id = "u2net_lite",
                name = "U2-Net Portable (u2netp)",
                category = ModelCategory.BG_REMOVER,
                sizeLabel = "~4.7 MB",
                description = "Ultra-fast lightweight background remover (~1 sec on Snapdragon).",
                fileName = "u2netp.onnx",
                downloadUrl = "https://huggingface.co/danielgatis/rembg/resolve/main/u2netp.onnx"
            ),
            CatalogModel(
                id = "swin2sr_x2",
                name = "Swin2SR 2x HD Upscaler",
                category = ModelCategory.UPSCALER,
                sizeLabel = "~12 MB",
                description = "Seamless 64x64 padded tiled HD upscaler (zero edge crashes).",
                fileName = "swin2sr_x2_quantized.onnx",
                downloadUrl = "https://huggingface.co/Xenova/swin2SR-classical-sr-x2-64/resolve/main/onnx/model_quantized.onnx"
            ),
            CatalogModel(
                id = "piper_hi_rohan",
                name = "Piper Hindi (Rohan)",
                category = ModelCategory.VOICE_TTS,
                sizeLabel = "~63 MB",
                description = "Offline Hindi neural voice pack (.onnx) for Voice Studio.",
                fileName = "hi_IN-rohan-medium.onnx",
                downloadUrl = "https://huggingface.co/rhasspy/piper-voices/resolve/main/hi/hi_IN/rohan/medium/hi_IN-rohan-medium.onnx"
            ),
            CatalogModel(
                id = "whisper_tiny_enc",
                name = "Whisper Tiny Encoder",
                category = ModelCategory.SUBTITLE_STT,
                sizeLabel = "~31 MB",
                description = "Lightweight Whisper ONNX encoder for offline audio analysis.",
                fileName = "whisper_tiny_encoder.onnx",
                downloadUrl = "https://huggingface.co/onnx-community/whisper-tiny/resolve/main/onnx/encoder_model_quantized.onnx"
            )
        )
    }
}
