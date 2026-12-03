package com.auravid.downloader.download.queue

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import com.auravid.downloader.core.database.DownloadTaskDao
import com.auravid.downloader.core.database.DownloadTaskEntity
import com.auravid.downloader.core.security.PreferencesStore
import com.auravid.downloader.domain.model.DownloadStatus
import com.auravid.downloader.domain.model.MediaCategory
import com.auravid.downloader.download.engine.DirectDownloadEngine
import com.auravid.downloader.download.service.AuraDownloadService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DownloadQueueManager(
    private val context: Context,
    private val dao: DownloadTaskDao,
    private val engine: DirectDownloadEngine,
    private val prefs: PreferencesStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val mutex = Mutex()

    fun reconcileAfterProcessDeath() {
        scope.launch {
            dao.getAllSnapshot().forEach { task ->
                if (task.status == DownloadStatus.RUNNING) {
                    val partialBytes = task.tempFilePath?.let { File(it) }?.takeIf { it.exists() }?.length() ?: 0L
                    dao.update(
                        task.copy(
                            status = DownloadStatus.PAUSED,
                            bytesReceived = partialBytes,
                            speedBytesPerSec = 0L,
                            errorMessage = "Paused after app restart. Tap resume to continue."
                        )
                    )
                }
            }
        }
    }

    suspend fun enqueue(
        url: String,
        title: String,
        mimeType: String,
        category: MediaCategory,
        expectedSize: Long? = null,
        supportsByteRanges: Boolean = false,
        eTag: String? = null,
        lastModified: String? = null,
        artist: String? = null,
        writer: String? = null,
        album: String? = null,
        artworkUrl: String? = null
    ): String {
        val id = UUID.randomUUID().toString()
        val entity = DownloadTaskEntity(
            id = id,
            sourceUrl = url,
            title = title,
            mimeType = mimeType,
            category = category,
            artist = artist,
            writer = writer,
            album = album,
            artworkUrl = artworkUrl,
            expectedSizeBytes = expectedSize,
            supportsByteRanges = supportsByteRanges,
            eTag = eTag,
            lastModified = lastModified,
            status = DownloadStatus.QUEUED
        )
        dao.upsert(entity)
        startServiceIfNeeded()
        scheduleNext()
        return id
    }

    fun pause(taskId: String) {
        scope.launch {
            activeJobs.remove(taskId)?.cancel()
            dao.getById(taskId)?.let { task ->
                if (task.status == DownloadStatus.RUNNING || task.status == DownloadStatus.QUEUED) {
                    dao.update(task.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L))
                }
            }
            scheduleNext()
        }
    }

    fun resume(taskId: String) {
        scope.launch {
            dao.getById(taskId)?.let { task ->
                dao.update(task.copy(status = DownloadStatus.QUEUED, errorMessage = null, retryCount = 0))
            }
            startServiceIfNeeded()
            scheduleNext()
        }
    }

    fun cancel(taskId: String) {
        scope.launch {
            activeJobs.remove(taskId)?.cancel()
            dao.getById(taskId)?.let { task ->
                task.tempFilePath?.let { File(it).delete() }
                dao.update(task.copy(status = DownloadStatus.CANCELLED, speedBytesPerSec = 0L, tempFilePath = null))
            }
            scheduleNext()
        }
    }

    fun deleteRecord(taskId: String) {
        scope.launch {
            activeJobs.remove(taskId)?.cancel()
            dao.getById(taskId)?.tempFilePath?.let { File(it).delete() }
            dao.deleteById(taskId)
        }
    }

    fun pauseAll() {
        scope.launch {
            activeJobs.values.forEach { it.cancel() }
            activeJobs.clear()
            dao.getAllSnapshot().forEach { task ->
                if (task.status == DownloadStatus.RUNNING || task.status == DownloadStatus.QUEUED) {
                    dao.update(task.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L))
                }
            }
        }
    }

    fun resumeAll() {
        scope.launch {
            var resumedAny = false
            dao.getAllSnapshot().forEach { task ->
                if (task.status == DownloadStatus.PAUSED || task.status == DownloadStatus.FAILED) {
                    dao.update(task.copy(status = DownloadStatus.QUEUED, errorMessage = null, retryCount = 0))
                    resumedAny = true
                }
            }
            if (resumedAny) {
                startServiceIfNeeded()
                scheduleNext()
            }
        }
    }

    fun cancelAll() {
        scope.launch {
            activeJobs.values.forEach { it.cancel() }
            activeJobs.clear()
            dao.getAllSnapshot().forEach { task ->
                if (task.status == DownloadStatus.RUNNING || task.status == DownloadStatus.QUEUED || task.status == DownloadStatus.PAUSED) {
                    task.tempFilePath?.let { File(it).delete() }
                    dao.update(task.copy(status = DownloadStatus.CANCELLED, speedBytesPerSec = 0L, tempFilePath = null))
                }
            }
        }
    }

    /**
     * Dynamically scales simultaneous audio downloads based on CPU cores and network speed/unmetered Wi-Fi.
     */
    fun computeAdaptiveAudioLimit(baseLimit: Int): Int {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val isUnmeteredWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val downKbps = caps?.linkDownstreamBandwidthKbps ?: 0

        return when {
            isUnmeteredWifi && cores >= 6 && downKbps >= 25_000 -> 6
            isUnmeteredWifi && cores >= 4 -> 5
            downKbps >= 10_000 -> 4
            else -> baseLimit.coerceAtLeast(2)
        }
    }

    private fun scheduleNext() {
        scope.launch {
            mutex.withLock {
                val settings = prefs.settingsFlow.first()
                if (settings.wifiOnlyDownloads && !isOnWifi()) return@withLock
                if (settings.pauseOnLowBattery && isBatteryLow()) return@withLock

                val pending = dao.getAllSnapshot()
                    .filter { it.status == DownloadStatus.QUEUED && !activeJobs.containsKey(it.id) }
                    .sortedBy { it.createdAt }
                if (pending.isEmpty()) return@withLock

                val allQueuedAreAudio = pending.all { it.category == MediaCategory.AUDIO }
                val effectiveSlots = if (settings.adaptiveAudioBatch && allQueuedAreAudio) {
                    computeAdaptiveAudioLimit(settings.maxConcurrentDownloads)
                } else {
                    settings.maxConcurrentDownloads.coerceIn(1, 4)
                }

                val available = effectiveSlots - activeJobs.size
                if (available <= 0) return@withLock

                val customUri = settings.customDownloadTreeUri?.let { Uri.parse(it) }
                pending.take(available).forEach { task ->
                    val job = scope.launch {
                        try {
                            engine.downloadTask(task.id, customUri, requestedSegments = settings.segmentCount)
                        } finally {
                            activeJobs.remove(task.id)
                            scheduleNext()
                        }
                    }
                    activeJobs[task.id] = job
                }
            }
        }
    }

    private fun startServiceIfNeeded() {
        runCatching {
            val intent = Intent(context, AuraDownloadService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private fun isOnWifi(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun isBatteryLow(): Boolean {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return pct in 1..15
    }
}
