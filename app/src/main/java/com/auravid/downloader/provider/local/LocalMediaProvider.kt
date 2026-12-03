package com.auravid.downloader.provider.local

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.auravid.downloader.core.storage.MediaStoreSaver
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class LocalMediaProvider(private val context: Context) {

    @OptIn(UnstableApi::class)
    suspend fun extractAudioFromLocalVideo(
        sourceUri: Uri,
        outputBaseName: String
    ): Uri = suspendCancellableCoroutine { cont ->
        val outFile = File(context.cacheDir, "${outputBaseName}_audio_${System.currentTimeMillis()}.m4a")
        val editedItem = EditedMediaItem.Builder(MediaItem.fromUri(sourceUri))
            .setRemoveVideo(true)
            .build()

        val transformer = Transformer.Builder(context)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    try {
                        val savedUri = MediaStoreSaver.saveToSharedStorage(
                            context = context,
                            sourceFile = outFile,
                            desiredDisplayName = "$outputBaseName.m4a",
                            mimeType = "audio/mp4"
                        )
                        outFile.delete()
                        if (cont.isActive) cont.resume(savedUri)
                    } catch (e: Exception) {
                        outFile.delete()
                        if (cont.isActive) cont.resumeWithException(e)
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    outFile.delete()
                    if (cont.isActive) cont.resumeWithException(exportException)
                }
            })
            .build()

        transformer.start(editedItem, outFile.absolutePath)
        cont.invokeOnCancellation {
            transformer.cancel()
            outFile.delete()
        }
    }
}
