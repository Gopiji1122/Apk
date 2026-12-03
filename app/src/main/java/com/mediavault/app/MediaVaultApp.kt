package com.mediavault.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.mediavault.app.data.AppDatabase
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch

class MediaVaultApp : Application(), ImageLoaderFactory {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: AppDatabase
        private set

    private val _engineReady = MutableStateFlow(false)
    val engineReady: StateFlow<Boolean> = _engineReady.asStateFlow()

    private val _engineError = MutableStateFlow<String?>(null)
    val engineError: StateFlow<String?> = _engineError.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        instance = this
        database = AppDatabase.getInstance(this)
        createNotificationChannels()
        appScope.launch {
            runCatching { database.downloadDao().failInterrupted() }
            runCatching { java.io.File(cacheDir, "cookies").deleteRecursively() }
        }
        initEngines()
    }


    suspend fun awaitEngineReady(timeoutMs: Long = 20_000L): Boolean {
        if (_engineReady.value) return true
        return withTimeoutOrNull(timeoutMs) {
            _engineReady.first { it }
        } == true
    }

    private fun initEngines() {
        appScope.launch {
            try {
                YoutubeDL.getInstance().init(this@MediaVaultApp)
                FFmpeg.getInstance().init(this@MediaVaultApp)
                Aria2c.getInstance().init(this@MediaVaultApp)
                _engineReady.value = true
                _engineError.value = null
                Log.i(TAG, "MediaVault engines initialized (yt-dlp + FFmpeg + aria2c)")
                autoUpdateYtDlpIfNeeded()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize download engines", e)
                _engineError.value = e.localizedMessage ?: "Engine initialization failed"
            }
        }
    }


    private fun autoUpdateYtDlpIfNeeded() {
        val prefs = getSharedPreferences("mediavault_engine", MODE_PRIVATE)
        val lastUpdate = prefs.getLong("last_ytdlp_update", 0L)
        val now = System.currentTimeMillis()
        if (now - lastUpdate < 24L * 60L * 60L * 1000L) return
        try {
            YoutubeDL.getInstance().updateYoutubeDL(
                this@MediaVaultApp,
                YoutubeDL.UpdateChannel.NIGHTLY
            )
            prefs.edit().putLong("last_ytdlp_update", now).apply()
            Log.i(TAG, "yt-dlp auto-updated to latest nightly")
        } catch (e: Exception) {
            Log.w(TAG, "Background yt-dlp update skipped: ${e.localizedMessage}")
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val downloadChannel = NotificationChannel(
                CHANNEL_DOWNLOADS,
                "Active Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Live download progress and completion alerts"
                setShowBadge(false)
            }
            val completeChannel = NotificationChannel(
                CHANNEL_COMPLETE,
                "Completed Downloads",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications when media finishes downloading"
            }
            manager?.createNotificationChannel(downloadChannel)
            manager?.createNotificationChannel(completeChannel)
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .components {
                add(VideoFrameDecoder.Factory())
            }
            .crossfade(true)
            .build()
    }

    companion object {
        private const val TAG = "MediaVaultApp"
        const val CHANNEL_DOWNLOADS = "mediavault_downloads"
        const val CHANNEL_COMPLETE = "mediavault_complete"

        @Volatile
        lateinit var instance: MediaVaultApp
            private set
    }
}
