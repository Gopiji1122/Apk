package com.auravid.downloader.download.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.auravid.downloader.AuraApplication
import com.auravid.downloader.MainActivity
import com.auravid.downloader.R
import com.auravid.downloader.domain.model.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class AuraDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    companion object {
        const val CHANNEL_ID = "aura_downloads_channel"
        const val NOTIF_ID = 1001
        const val ACTION_PAUSE_ALL = "com.auravid.downloader.ACTION_PAUSE_ALL"
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIF_ID, buildNotification("Aura Vid Downloader ready", 0, 0, true))

        val app = application as AuraApplication
        serviceScope.launch {
            app.database.downloadTaskDao().observeAll().collectLatest { tasks ->
                val running = tasks.filter { it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED }
                if (running.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    val primary = running.first()
                    val progress = primary.expectedSizeBytes?.takeIf { it > 0 }?.let {
                        ((primary.bytesReceived * 100) / it).toInt().coerceIn(0, 100)
                    } ?: 0
                    val notif = buildNotification(
                        title = "${running.size} active • ${primary.title}",
                        progress = progress,
                        max = 100,
                        indeterminate = primary.expectedSizeBytes == null
                    )
                    val nm = getSystemService(NotificationManager::class.java)
                    nm.notify(NOTIF_ID, notif)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_PAUSE_ALL) {
            (application as AuraApplication).downloadQueueManager.pauseAll()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.download_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.download_channel_desc)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, progress: Int, max: Int, indeterminate: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this, 1, Intent(this, AuraDownloadService::class.java).setAction(ACTION_PAUSE_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_aura)
            .setContentTitle("Aura Vid Downloader")
            .setContentText(title)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setProgress(max, progress, indeterminate)
            .addAction(0, "Pause All", pauseIntent)
            .build()
    }
}
