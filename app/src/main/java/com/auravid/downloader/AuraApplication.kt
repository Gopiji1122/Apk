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
import com.auravid.downloader.provider.youtube_metadata.YouTubeMetadataProvider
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

    override fun onCreate() {
        super.onCreate()
        database = AuraDatabase.getInstance(this)
        preferencesStore = PreferencesStore(this)

        val okHttp = NetworkModule.okHttpClient
        val providers = listOf(
            YouTubeMetadataProvider(okHttp) { preferencesStore.settingsFlow.first().youtubeDataApiKey },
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
            downloadQueueManager.reconcileAfterProcessDeath()
        }
    }
}
