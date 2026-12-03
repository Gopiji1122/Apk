package com.auravid.downloader

import android.app.Application
import com.auravid.downloader.core.database.AuraDatabase
import com.auravid.downloader.core.network.NetworkModule
import com.auravid.downloader.core.security.PreferencesStore
import com.auravid.downloader.data.repository.AuraRepositoryImpl
import com.auravid.downloader.download.engine.DirectDownloadEngine
import com.auravid.downloader.download.queue.DownloadQueueManager
import com.auravid.downloader.provider.dash.SupportedDashProvider
import com.auravid.downloader.provider.direct.DirectFileProvider
import com.auravid.downloader.provider.hls.SupportedHlsProvider
import com.auravid.downloader.provider.local.LocalMediaProvider
import com.auravid.downloader.provider.status_import.UserSelectedStatusProvider
import android.util.Log
import com.auravid.downloader.provider.ytdlp.YtDlpMediaProvider
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AuraApplication : Application() {

    lateinit var database: AuraDatabase
        private set
    lateinit var preferencesStore: PreferencesStore
        private set
    lateinit var repository: AuraRepositoryImpl
        private set
    lateinit var downloadQueueManager: DownloadQueueManager
        private set
    lateinit var statusProvider: UserSelectedStatusProvider
        private set
    lateinit var localMediaProvider: LocalMediaProvider
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _engineReady = MutableStateFlow(false)

    suspend fun awaitEngineReady(timeoutMs: Long = 20_000L): Boolean {
        if (_engineReady.value) return true
        return withTimeoutOrNull(timeoutMs) { _engineReady.first { it } } == true
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        database = AuraDatabase.getInstance(this)
        preferencesStore = PreferencesStore(this)

        val okHttp = NetworkModule.okHttpClient
        val providers = listOf(
            YtDlpMediaProvider(this),
            SupportedHlsProvider(okHttp),
            SupportedDashProvider(okHttp),
            DirectFileProvider(okHttp)
        )
        repository = AuraRepositoryImpl(database, providers)

        val engine = DirectDownloadEngine(this, okHttp, database.downloadTaskDao())
        downloadQueueManager = DownloadQueueManager(this, database.downloadTaskDao(), engine, preferencesStore)
        statusProvider = UserSelectedStatusProvider(this)
        localMediaProvider = LocalMediaProvider(this)

        appScope.launch {
            repository.seedDefaultQuickSitesIfEmpty()
            try {
                YoutubeDL.getInstance().init(this@AuraApplication)
                FFmpeg.getInstance().init(this@AuraApplication)
                _engineReady.value = true
                autoUpdateYtDlpIfNeeded()
            } catch (e: Exception) {
                Log.e("AuraApplication", "Engine init failed", e)
            }
            downloadQueueManager.reconcileAfterProcessDeath()
        }
    }

    private fun autoUpdateYtDlpIfNeeded() {
        val prefs = getSharedPreferences("aura_engine", MODE_PRIVATE)
        val last = prefs.getLong("last_ytdlp_update", 0L)
        val now = System.currentTimeMillis()
        if (now - last < 24L * 60L * 60L * 1000L) return
        runCatching {
            YoutubeDL.getInstance().updateYoutubeDL(this, YoutubeDL.UpdateChannel.NIGHTLY)
            prefs.edit().putLong("last_ytdlp_update", now).apply()
        }
    }

    companion object {
        @Volatile
        lateinit var instance: AuraApplication
            private set
    }
}
