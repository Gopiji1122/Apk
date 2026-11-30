package com.gopiji.aurastudio.data

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.gopiji.aurastudio.theme.StudioThemeMode
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

enum class ModelCategory(val folder: String, val label: String) {
    BG_REMOVER("bg_remover", "BG Remover (.onnx)"),
    UPSCALER("upscaler", "HD Upscaler (.onnx)"),
    VOICE_TTS("tts", "Voice TTS (.onnx)"),
    SUBTITLE_STT("stt", "Whisper STT (.onnx)")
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
                description = "Fast, clean subject cutout for thumbnails & product photos.",
                fileName = "rmbg_1.4_quantized.onnx",
                downloadUrl = "https://huggingface.co/briaai/RMBG-1.4/resolve/main/onnx/model_quantized.onnx"
            ),
            CatalogModel(
                id = "u2net_lite",
                name = "U2-Net Portable (u2netp)",
                category = ModelCategory.BG_REMOVER,
                sizeLabel = "~4.7 MB",
                description = "Ultra-lightweight background remover for instant cuts on any phone.",
                fileName = "u2netp.onnx",
                downloadUrl = "https://huggingface.co/danielgatis/rembg/resolve/main/u2netp.onnx"
            ),
            CatalogModel(
                id = "realesrgan_x4",
                name = "Real-ESRGAN x4 Fast",
                category = ModelCategory.UPSCALER,
                sizeLabel = "~64 MB",
                description = "Tiled 4x HD photo upscaler for blurry photos & thumbnails.",
                fileName = "realesrgan_x4.onnx",
                downloadUrl = "https://huggingface.co/Xenova/swin2SR-classical-sr-x2-64/resolve/main/onnx/model_quantized.onnx"
            ),
            CatalogModel(
                id = "piper_hi_rohan",
                name = "Piper Hindi (Rohan)",
                category = ModelCategory.VOICE_TTS,
                sizeLabel = "~63 MB",
                description = "Natural offline Hindi neural voice model (.onnx).",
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
