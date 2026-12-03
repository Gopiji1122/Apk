package com.mediavault.app.downloader

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.mediavault.app.MainActivity
import com.mediavault.app.MediaVaultApp
import com.mediavault.app.data.DownloadEntity
import com.mediavault.app.data.DownloadStatus
import com.mediavault.app.storage.FileStore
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
    private val concurrencyLimiter = Semaphore(permits = 3)
    private val activeJobCount = AtomicInteger(0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val downloadId = intent?.getStringExtra(EXTRA_DOWNLOAD_ID)
        startAsForeground("Preparing download...", 0)
        if (downloadId.isNullOrBlank()) {
            stopSelfIfIdle()
            return START_NOT_STICKY
        }

        activeJobCount.incrementAndGet()
        serviceScope.launch {
            try {
                concurrencyLimiter.withPermit { executeDownload(downloadId) }
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected download error", e)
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
        // Canceled while it was still waiting in the queue
        if (item.status == DownloadStatus.CANCELED) return

        // Work in app-private storage (always writable), then publish through MediaStore.
        val workDir = File(getExternalFilesDir(null) ?: cacheDir, "tmp/$downloadId").apply {
            deleteRecursively(); mkdirs()
        }
        val template = File(workDir, "${sanitizeFileName(item.title)}_%(id)s.%(ext)s").absolutePath

        dao.updateProgress(downloadId, 0f, -1L, "Starting...", DownloadStatus.DOWNLOADING)
        updateNotification("Downloading: ${item.title}", 0)

        try {
            val request = buildRequest(item, template)
            var lastDbAt = 0L
            var lastNotifAt = 0L
            var lastStatus = ""

            YoutubeDL.getInstance().execute(request, downloadId) { progress, eta, line ->
                val pct = progress.coerceIn(0f, 100f)
                val speed = extractSpeed(line)
                val status = if (line.contains("[Merger]", true) || line.contains("[ExtractAudio]", true) ||
                    line.contains("[VideoRemuxer]", true) || line.contains("[FixupM4a]", true)
                ) DownloadStatus.MERGING else DownloadStatus.DOWNLOADING

                val now = SystemClock.elapsedRealtime()
                // Throttle DB writes (a line per few ms would flood Room) but never skip a status change
                if (now - lastDbAt >= 400L || status != lastStatus) {
                    lastDbAt = now
                    lastStatus = status
                    serviceScope.launch { dao.updateProgress(downloadId, pct, eta, speed, status) }
                }
                if (now - lastNotifAt >= 700L) {
                    lastNotifAt = now
                    val sub = if (status == DownloadStatus.MERGING) "Merging..." else
                        "${pct.toInt()}%${if (speed.isNotBlank()) " • $speed" else ""}"
                    updateNotification("${item.title} ($sub)", pct.toInt())
                }
            }

            val output = workDir.listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") && !it.name.endsWith(".temp") }
                ?.maxByOrNull { it.length() }
                ?: throw IllegalStateException("Download finished but no file was produced")

            dao.updateProgress(downloadId, 100f, 0L, "Saving...", DownloadStatus.MERGING)
            val savedRef = FileStore.saveToDownloads(this, output)
            dao.markCompleted(downloadId, DownloadStatus.COMPLETED, savedRef)
            showCompletionNotification(item.title)
        } catch (e: Exception) {
            Log.e(TAG, "Download failed for $downloadId", e)
            val current = dao.getById(downloadId)
            if (current?.status != DownloadStatus.CANCELED) {
                val msg = e.localizedMessage?.lineSequence()?.lastOrNull { it.isNotBlank() }?.take(240) ?: "Download failed"
                dao.markFailed(downloadId, DownloadStatus.FAILED, msg)
            }
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun buildRequest(item: DownloadEntity, outputTemplate: String): YoutubeDLRequest {
        return YoutubeDLRequest(item.sourceUrl).apply {
            addOption("--no-mtime")
            addOption("--no-playlist")
            addOption("--retries", "5")
            addOption("--fragment-retries", "5")
            addOption("--concurrent-fragments", "8")
            addOption("--socket-timeout", "15")
            addOption("--http-chunk-size", "10M")
            addOption("--geo-bypass")

            if (!item.cookiesFilePath.isNullOrBlank() && File(item.cookiesFilePath).exists()) {
                addOption("--cookies", item.cookiesFilePath)
            }

            addOption("-f", item.formatId)
            if (item.isAudioOnly) {
                addOption("-x")
                addOption("--audio-format", item.fileExtension)
                addOption("--audio-quality", "${item.audioBitrateKbps}K")
            } else {
                addOption("--merge-output-format", "mp4")
            }
            addOption("-o", outputTemplate)
        }
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[^\\p{L}\\p{N}._\\- ]"), "_").trim().take(55).ifBlank { "MediaVault_File" }

    private fun extractSpeed(line: String): String =
        Regex("""(\d+(?:\.\d+)?\s*[KMG]i?B/s)""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1) ?: ""

    private fun startAsForeground(contentText: String, progress: Int) {
        val notification = buildProgressNotification(contentText, progress)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(this, NOTIFICATION_ID_PROGRESS, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID_PROGRESS, notification)
        }
    }

    private fun updateNotification(contentText: String, progress: Int) {
        val n = activeJobCount.get()
        val text = if (n > 1) "$n downloads • $contentText" else contentText
        getSystemService(NotificationManager::class.java)
            ?.notify(NOTIFICATION_ID_PROGRESS, buildProgressNotification(text, progress))
    }

    private fun buildProgressNotification(contentText: String, progress: Int): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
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
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, MediaVaultApp.CHANNEL_COMPLETE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Download complete")
            .setContentText(title)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
            .build()
        getSystemService(NotificationManager::class.java)
            ?.notify((System.currentTimeMillis() % 10000).toInt() + 2000, notification)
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
