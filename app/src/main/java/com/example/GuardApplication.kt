package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import com.example.data.GuardDatabase
import com.example.data.GuardPreferences
import com.example.data.SecurityReportRepository

class GuardApplication : Application() {

    lateinit var database: GuardDatabase
        private set

    lateinit var repository: SecurityReportRepository
        private set

    lateinit var preferences: GuardPreferences
        private set

    override fun onCreate() {
        super.onCreate()
        database = GuardDatabase.getInstance(this)
        repository = SecurityReportRepository(this, database.securityReportDao())
        preferences = GuardPreferences(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return

        val guardChannel = NotificationChannel(
            CHANNEL_GUARD_SERVICE,
            getString(R.string.notif_channel_guard),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_guard_desc)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }

        val alertChannel = NotificationChannel(
            CHANNEL_SECURITY_ALERTS,
            getString(R.string.notif_channel_alerts),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.notif_channel_alerts_desc)
            enableVibration(true)
            setSound(
                null,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }

        manager.createNotificationChannel(guardChannel)
        manager.createNotificationChannel(alertChannel)
    }

    companion object {
        const val CHANNEL_GUARD_SERVICE = "guard_wtmp_service_channel"
        const val CHANNEL_SECURITY_ALERTS = "guard_wtmp_alerts_channel"
    }
}
