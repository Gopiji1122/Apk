package com.gopiji.aurastudio.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

class StudioJobService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "Aura Studio"
        val body = intent?.getStringExtra(EXTRA_BODY) ?: "Processing offline AI task..."
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, -1) ?: -1

        ensureChannel()
        val notif = buildNotification(title, body, progress)
        startForeground(NOTIF_ID, notif)
        return START_NOT_STICKY
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Aura Studio Processing",
                    NotificationManager.IMPORTANCE_LOW
                )
                mgr.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(title: String, body: String, progress: Int): Notification {
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (progress in 0..100) {
            b.setProgress(100, progress, false)
        } else {
            b.setProgress(0, 0, true)
        }
        return b.build()
    }

    companion object {
        private const val CHANNEL_ID = "aura_studio_jobs"
        private const val NOTIF_ID = 2048
        private const val ACTION_START = "com.gopiji.aurastudio.START_JOB"
        private const val ACTION_STOP = "com.gopiji.aurastudio.STOP_JOB"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_BODY = "body"
        private const val EXTRA_PROGRESS = "progress"

        fun update(context: Context, title: String, body: String, progressPercent: Int = -1) {
            try {
                val i = Intent(context, StudioJobService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_BODY, body)
                    putExtra(EXTRA_PROGRESS, progressPercent)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(i)
                } else {
                    context.startService(i)
                }
            } catch (_: Exception) {
                // Safe fallback if notification permission not granted on Android 13+
            }
        }

        fun stop(context: Context) {
            try {
                val i = Intent(context, StudioJobService::class.java).apply { action = ACTION_STOP }
                context.startService(i)
            } catch (_: Exception) {}
        }
    }
}
