package com.mediavault.app.downloader

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.mediavault.app.MainActivity
import com.mediavault.app.MediaVaultApp
import com.mediavault.app.data.DownloadEntity
import com.mediavault.app.data.DownloadStatus
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class DownloadForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val concurrencyLimiter = Semaphore(permits = 2)
    private val activeJobCount = AtomicInteger(0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val downloadId = intent?.getStringExtra(EXTRA_DOWNLOAD_ID)
        if (downloadId.isNullOrBlank()) {
            stopSelfIfIdle()
            return START_NOT_STICKY
        }

        startAsForeground("Preparing download...", 0)

        activeJobCount.incrementAndGet()
        serviceScope.launch {
            try {
                concurrencyLimiter.withPermit {
                    executeDownload(downloadId)
                }
            } finally {
                activeJobCount.decrementAndGet()
                stopSelfIfIdle()
            }
        }

        return START_NOT_STICKY
    }

    private suspend fun executeDownload(downloadId: String) {
        MediaVaultApp.instance.awaitEngineReady()
        val dao = MediaVaultApp.instance.database.downloadDao()
        val item = dao.getById(downloadId) ?: return

        val outputDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "MediaVault"
        ).apply { mkdirs() }

        val safeTitle = sanitizeFileName(item.title)
        val outputTemplate = File(outputDir, "${safeTitle}_%(id)s.%(ext)s").absolutePath

        dao.updateProgress(downloadId, 0f, -1L, "Starting...", DownloadStatus.DOWNLOADING)
        updateNotification("Downloading: ${item.title}", 0)

        try {
            val request = buildRequest(item, outputTemplate)
            var lastNotificationUpdate = 0L

            YoutubeDL.getInstance().execute(request, downloadId) { progress, etaInSeconds, line ->
                val clamped = progress.coerceIn(0f, 100f)
                val speed = extractSpeed(line)
                val status = if (line.contains("[Merger]", ignoreCase = true) ||
                    line.contains("[ExtractAudio]", ignoreCase = true)
                ) {
                    DownloadStatus.MERGING
                } else {
                    DownloadStatus.DOWNLOADING
                }

                serviceScope.launch {
                    dao.updateProgress(downloadId, clamped, etaInSeconds, speed, status)
                }

                val now = System.currentTimeMillis()
                if (now - lastNotificationUpdate > 650L) {
                    lastNotificationUpdate = now
                    val pct = clamped.toInt()
                    val sub = if (status == DownloadStatus.MERGING) "Merging audio & video..." else "$pct% ${if (speed.isNotBlank()) "• $speed" else ""}"
                    updateNotification("${item.title} ($sub)", pct)
                }
            }

            // Locate the newly written file in Downloads/MediaVault
            val savedFile = findLatestSavedFile(outputDir, safeTitle, item.fileExtension)
            if (savedFile != null) {
                MediaScannerConnection.scanFile(
                    this,
                    arrayOf(savedFile.absolutePath),
                    null,
                    null
                )
            }

            dao.markCompleted(downloadId, DownloadStatus.COMPLETED, savedFile?.absolutePath)
            showCompletionNotification(item.title)
        } catch (e: Exception) {
            Log.e(TAG, "Download failed for $downloadId", e)
            val current = dao.getById(downloadId)
            if (current?.status != DownloadStatus.CANCELED) {
                dao.markFailed(
                    downloadId,
                    DownloadStatus.FAILED,
                    e.localizedMessage ?: "Download failed"
                )
            }
        }
    }

    private fun buildRequest(item: DownloadEntity, outputTemplate: String): YoutubeDLRequest {
        return YoutubeDLRequest(item.sourceUrl).apply {
            addOption("--no-mtime")
            addOption("--no-playlist")
            addOption("--no-check-certificates")
            addOption("--retries", "5")
            addOption("--fragment-retries", "5")

            // Fast native multi-threaded fragment & chunk downloader (reliable on YT, IG, FB)
            addOption("--concurrent-fragments", "8")
            addOption("--http-chunk-size", "10M")
            addOption("--geo-bypass")
            if (item.sourceUrl.contains("youtube.com", ignoreCase = true) ||
                item.sourceUrl.contains("youtu.be", ignoreCase = true)
            ) {
                addOption("--extractor-args", "youtube:player_client=android_vr,android,web")
            }

            if (!item.cookiesFilePath.isNullOrBlank() && File(item.cookiesFilePath).exists()) {
                addOption("--cookies", item.cookiesFilePath)
            }

            if (item.isAudioOnly) {
                addOption("-f", item.formatId)
                addOption("-x")
                addOption("--audio-format", item.fileExtension)
                addOption("--audio-quality", "${item.audioBitrateKbps}K")
            } else {
                addOption("-f", item.formatId)
                addOption("--merge-output-format", "mp4")
            }

            addOption("-o", outputTemplate)
        }
    }

    private fun findLatestSavedFile(dir: File, safeTitle: String, ext: String): File? {
        val candidates = dir.listFiles()?.filter { it.isFile } ?: return null
        val prefixMatch = candidates
            .filter { it.name.startsWith(safeTitle.take(20), ignoreCase = true) }
            .maxByOrNull { it.lastModified() }
        if (prefixMatch != null) return prefixMatch
        return candidates
            .filter { it.extension.equals(ext, ignoreCase = true) }
            .maxByOrNull { it.lastModified() }
            ?: candidates.maxByOrNull { it.lastModified() }
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
            .trim()
            .take(55)
            .ifBlank { "MediaVault_File" }
    }

    private fun extractSpeed(line: String): String {
        val match = Regex("""(\d+(?:\.\d+)?\s*[KMG]i?B/s)""", RegexOption.IGNORE_CASE).find(line)
        return match?.groupValues?.getOrNull(1) ?: ""
    }

    private fun startAsForeground(contentText: String, progress: Int) {
        val notification = buildProgressNotification(contentText, progress)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID_PROGRESS,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID_PROGRESS, notification)
        }
    }

    private fun updateNotification(contentText: String, progress: Int) {
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify(NOTIFICATION_ID_PROGRESS, buildProgressNotification(contentText, progress))
    }

    private fun buildProgressNotification(contentText: String, progress: Int): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, MediaVaultApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("MediaVault")
            .setContentText(contentText)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress.coerceIn(0, 100), progress <= 0)
            .build()
    }

    private fun showCompletionNotification(title: String) {
        val openIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, MediaVaultApp.CHANNEL_COMPLETE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Download Complete")
            .setContentText(title)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        val manager = getSystemService(NotificationManager::class.java)
        manager?.notify((System.currentTimeMillis() % 10000).toInt() + 2000, notification)
    }

    private fun stopSelfIfIdle() {
        if (activeJobCount.get() <= 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "DownloadService"
        const val ACTION_START = "com.mediavault.app.ACTION_START_DOWNLOAD"
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"
        private const val NOTIFICATION_ID_PROGRESS = 1001
    }
}
