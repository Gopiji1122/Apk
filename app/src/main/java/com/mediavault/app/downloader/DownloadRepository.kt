package com.mediavault.app.downloader

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.mediavault.app.MediaVaultApp
import com.mediavault.app.data.DownloadEntity
import com.mediavault.app.data.DownloadStatus
import com.mediavault.app.storage.FileStore
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID

object DownloadRepository {

    private val dao get() = MediaVaultApp.instance.database.downloadDao()

    fun observeAll(): Flow<List<DownloadEntity>> = dao.observeAll()
    fun observeActive(): Flow<List<DownloadEntity>> = dao.observeActive()
    fun observeCompleted(): Flow<List<DownloadEntity>> = dao.observeCompleted()

    suspend fun enqueueDownload(
        context: Context,
        info: ExtractedMediaInfo,
        format: SelectableFormat
    ): Int {
        if (info.isPlaylist && info.playlistEntries.isNotEmpty()) {
            info.playlistEntries.forEach { entry ->
                val downloadId = UUID.randomUUID().toString()
                val entity = DownloadEntity(
                    id = downloadId,
                    title = entry.title,
                    sourceUrl = entry.url,
                    thumbnailUrl = entry.thumbnailUrl,
                    formatId = format.formatSelector,
                    formatLabel = format.label,
                    isAudioOnly = format.isAudioOnly,
                    audioBitrateKbps = format.audioBitrateKbps,
                    fileExtension = format.extension,
                    expectedSizeBytes = format.estimatedSizeBytes,
                    status = DownloadStatus.QUEUED,
                    cookiesFilePath = info.cookiesFilePath
                )
                dao.upsert(entity)
                startServiceFor(context, downloadId)
            }
            return info.playlistEntries.size
        }

        val downloadId = UUID.randomUUID().toString()
        val entity = DownloadEntity(
            id = downloadId,
            title = info.title,
            sourceUrl = info.sourceUrl,
            thumbnailUrl = info.thumbnailUrl,
            formatId = format.formatSelector,
            formatLabel = format.label,
            isAudioOnly = format.isAudioOnly,
            audioBitrateKbps = format.audioBitrateKbps,
            fileExtension = format.extension,
            expectedSizeBytes = format.estimatedSizeBytes,
            status = DownloadStatus.QUEUED,
            cookiesFilePath = info.cookiesFilePath
        )
        dao.upsert(entity)
        startServiceFor(context, downloadId)
        return 1
    }

    suspend fun retryDownload(context: Context, item: DownloadEntity) {
        dao.upsert(
            item.copy(
                status = DownloadStatus.QUEUED,
                progress = 0f,
                speedText = "",
                etaSeconds = -1L,
                errorMessage = null
            )
        )
        startServiceFor(context, item.id)
    }

    suspend fun cancelDownload(downloadId: String) = withContext(Dispatchers.IO) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(downloadId) }
        dao.markFailed(downloadId, DownloadStatus.CANCELED, "Canceled by user")
    }

    suspend fun deleteDownload(item: DownloadEntity, deleteLocalFile: Boolean = false) = withContext(Dispatchers.IO) {
        if (deleteLocalFile && !item.filePath.isNullOrBlank()) {
            FileStore.delete(MediaVaultApp.instance, item.filePath)
        }
        dao.deleteById(item.id)
    }

    suspend fun clearFinished() = withContext(Dispatchers.IO) {
        dao.clearFinished()
    }

    private fun startServiceFor(context: Context, downloadId: String) {
        val intent = Intent(context, DownloadForegroundService::class.java).apply {
            action = DownloadForegroundService.ACTION_START
            putExtra(DownloadForegroundService.EXTRA_DOWNLOAD_ID, downloadId)
        }
        ContextCompat.startForegroundService(context, intent)
    }
}
