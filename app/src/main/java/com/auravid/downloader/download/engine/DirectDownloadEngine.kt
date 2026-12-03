package com.auravid.downloader.download.engine

import android.content.Context
import android.net.Uri
import com.auravid.downloader.core.database.DownloadTaskDao
import com.auravid.downloader.core.database.DownloadTaskEntity
import com.auravid.downloader.AuraApplication
import com.auravid.downloader.core.storage.MediaStoreSaver
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.auravid.downloader.domain.model.DownloadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min
import kotlin.random.Random

class DirectDownloadEngine(
    private val context: Context,
    private val client: OkHttpClient,
    private val dao: DownloadTaskDao
) {
    private val tempDir: File
        get() = File(context.cacheDir, "downloads").apply { mkdirs() }

    suspend fun downloadTask(
        taskId: String,
        customTreeUri: Uri? = null,
        requestedSegments: Int = 1
    ) = withContext(Dispatchers.IO) {
        val task = dao.getById(taskId) ?: return@withContext
        if (task.sourceUrl.startsWith("ytdlp://")) {
            downloadWithYtDlp(task, customTreeUri)
            return@withContext
        }
        val tempFile = task.tempFilePath?.let { File(it) } ?: File(tempDir, "${task.id}.part")
        val segments = requestedSegments.coerceIn(1, 4)
        val total = task.expectedSizeBytes
        val validator = task.eTag ?: task.lastModified

        // Use parallel multi-segment download for large byte-range-capable files with a validator
        val canParallelSegment = segments > 1 &&
            task.supportsByteRanges &&
            total != null &&
            total >= 4L * 1024L * 1024L &&
            !validator.isNullOrBlank() &&
            !tempFile.exists()

        if (canParallelSegment) {
            val succeeded = runCatching {
                downloadSegmentedParallel(task, tempFile, total!!, segments, validator!!, customTreeUri)
            }.isSuccess
            if (succeeded) return@withContext
            // Clean up and fall back to reliable single-stream download if server rejected parallel ranges
            tempFile.delete()
        }

        downloadSingleStream(taskId, tempFile, customTreeUri)
    }

    private suspend fun downloadSegmentedParallel(
        initialTask: DownloadTaskEntity,
        tempFile: File,
        totalSize: Long,
        segments: Int,
        validator: String,
        customTreeUri: Uri?
    ) = coroutineScope {
        var task = initialTask.copy(
            tempFilePath = tempFile.absolutePath,
            status = DownloadStatus.RUNNING,
            errorMessage = null,
            updatedAt = System.currentTimeMillis()
        )
        dao.update(task)

        RandomAccessFile(tempFile, "rw").use { it.setLength(totalSize) }

        val chunkSize = totalSize / segments
        val totalReceived = AtomicLong(0L)
        val lastEmitMs = AtomicLong(System.currentTimeMillis())
        val bytesSinceEmit = AtomicLong(0L)

        val jobs = (0 until segments).map { idx ->
            val start = idx * chunkSize
            val end = if (idx == segments - 1) totalSize - 1 else (start + chunkSize - 1)
            async(Dispatchers.IO) {
                val req = Request.Builder()
                    .url(task.sourceUrl)
                    .header("Range", "bytes=$start-$end")
                    .header("If-Range", validator)
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (resp.code != 206) throw IOException("Server did not honor segmented Range (${resp.code})")
                    val body = resp.body ?: throw IOException("Empty segment body")
                    val buf = ByteArray(64 * 1024)
                    RandomAccessFile(tempFile, "rw").use { raf ->
                        raf.seek(start)
                        body.byteStream().use { input ->
                            while (isActive) {
                                val read = input.read(buf)
                                if (read == -1) break
                                raf.write(buf, 0, read)
                                val received = totalReceived.addAndGet(read.toLong())
                                val delta = bytesSinceEmit.addAndGet(read.toLong())
                                val now = System.currentTimeMillis()
                                val prev = lastEmitMs.get()
                                if (now - prev >= 220L && lastEmitMs.compareAndSet(prev, now)) {
                                    bytesSinceEmit.set(0L)
                                    val speed = (delta * 1000L) / (now - prev).coerceAtLeast(1L)
                                    dao.update(task.copy(bytesReceived = received, speedBytesPerSec = speed, updatedAt = now))
                                }
                            }
                        }
                    }
                }
            }
        }
        jobs.awaitAll()

        if (totalReceived.get() < totalSize) {
            throw IOException("Incomplete segmented download")
        }

        val savedUri = MediaStoreSaver.saveToSharedStorage(
            context = context,
            sourceFile = tempFile,
            desiredDisplayName = task.title,
            mimeType = task.mimeType,
            customSafTreeUri = customTreeUri
        )
        tempFile.delete()
        dao.update(
            task.copy(
                destinationUri = savedUri.toString(),
                tempFilePath = null,
                bytesReceived = totalSize,
                expectedSizeBytes = totalSize,
                speedBytesPerSec = 0L,
                status = DownloadStatus.COMPLETE,
                errorMessage = null,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private suspend fun downloadSingleStream(
        taskId: String,
        tempFile: File,
        customTreeUri: Uri?
    ) = withContext(Dispatchers.IO) {
        var task = dao.getById(taskId) ?: return@withContext
        var existingBytes = if (tempFile.exists() && task.supportsByteRanges) tempFile.length() else 0L
        var attempt = task.retryCount
        val maxAttempts = 4

        while (isActive) {
            try {
                val requestBuilder = Request.Builder().url(task.sourceUrl)
                if (existingBytes > 0L && task.supportsByteRanges) {
                    requestBuilder.header("Range", "bytes=$existingBytes-")
                    val validator = task.eTag ?: task.lastModified
                    if (!validator.isNullOrBlank()) requestBuilder.header("If-Range", validator)
                }

                client.newCall(requestBuilder.build()).execute().use { response ->
                    if (response.code == 429) {
                        val retryAfterSec = response.header("Retry-After")?.toLongOrNull() ?: (2L shl attempt)
                        if (attempt < maxAttempts) {
                            attempt++
                            delay(min(retryAfterSec, 30L) * 1000L)
                            return@use
                        }
                        throw IOException("Server rate limited (HTTP 429)")
                    }
                    if (!response.isSuccessful && response.code != 206) {
                        throw IOException("HTTP ${response.code}: ${response.message}")
                    }

                    val isPartial = response.code == 206
                    if (!isPartial && existingBytes > 0L) {
                        existingBytes = 0L
                        if (tempFile.exists()) tempFile.delete()
                    }

                    val body = response.body ?: throw IOException("Empty response body")
                    val contentLength = body.contentLength().takeIf { it > 0L }
                    val totalSize = if (isPartial && contentLength != null) existingBytes + contentLength else (contentLength ?: task.expectedSizeBytes)
                    val supportsRanges = isPartial || response.header("Accept-Ranges")?.contains("bytes", true) == true

                    task = task.copy(
                        tempFilePath = tempFile.absolutePath,
                        expectedSizeBytes = totalSize,
                        supportsByteRanges = supportsRanges,
                        eTag = response.header("ETag") ?: task.eTag,
                        lastModified = response.header("Last-Modified") ?: task.lastModified,
                        status = DownloadStatus.RUNNING,
                        errorMessage = null,
                        updatedAt = System.currentTimeMillis()
                    )
                    dao.update(task)

                    val buffer = ByteArray(128 * 1024)
                    var received = existingBytes
                    var lastEmitTime = System.currentTimeMillis()
                    var bytesSinceEmit = 0L

                    FileOutputStream(tempFile, isPartial).use { output ->
                        body.byteStream().use { input ->
                            while (isActive) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                received += read
                                bytesSinceEmit += read

                                val now = System.currentTimeMillis()
                                val elapsed = now - lastEmitTime
                                if (elapsed >= 200L) {
                                    val speed = (bytesSinceEmit * 1000L) / elapsed.coerceAtLeast(1L)
                                    task = task.copy(bytesReceived = received, speedBytesPerSec = speed, updatedAt = now)
                                    dao.update(task)
                                    lastEmitTime = now
                                    bytesSinceEmit = 0L
                                }
                            }
                        }
                        output.flush()
                    }

                    if (totalSize != null && received < totalSize) {
                        throw IOException("Incomplete download ($received / $totalSize bytes)")
                    }

                    val savedUri = MediaStoreSaver.saveToSharedStorage(
                        context = context,
                        sourceFile = tempFile,
                        desiredDisplayName = task.title,
                        mimeType = task.mimeType,
                        customSafTreeUri = customTreeUri
                    )
                    tempFile.delete()

                    dao.update(
                        task.copy(
                            destinationUri = savedUri.toString(),
                            tempFilePath = null,
                            bytesReceived = received,
                            expectedSizeBytes = totalSize ?: received,
                            speedBytesPerSec = 0L,
                            status = DownloadStatus.COMPLETE,
                            errorMessage = null,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    return@withContext
                }
            } catch (ce: CancellationException) {
                val current = dao.getById(taskId)
                if (current != null && current.status == DownloadStatus.RUNNING) {
                    dao.update(current.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L))
                }
                throw ce
            } catch (e: Exception) {
                attempt++
                if (attempt <= maxAttempts && isActive) {
                    val backoffMs = (1000L * (1 shl attempt)) + Random.nextLong(200, 800)
                    dao.update(task.copy(retryCount = attempt, errorMessage = "Retrying: ${e.message}"))
                    delay(backoffMs)
                } else {
                    dao.update(
                        task.copy(
                            status = DownloadStatus.FAILED,
                            speedBytesPerSec = 0L,
                            retryCount = attempt,
                            errorMessage = e.message ?: "Download failed",
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    return@withContext
                }
            }
        }
    }

    private suspend fun downloadWithYtDlp(
        initialTask: DownloadTaskEntity,
        customTreeUri: Uri?
    ) {
        AuraApplication.instance.awaitEngineReady()
        val parsed = Uri.parse(initialTask.sourceUrl)
        val realUrl = parsed.getQueryParameter("url") ?: return
        val fmtSelector = parsed.getQueryParameter("fmt") ?: "best"
        val isAudioOnly = parsed.getQueryParameter("audio") == "true"
        val bitrate = parsed.getQueryParameter("bitrate")?.toIntOrNull() ?: 192
        val ext = parsed.getQueryParameter("ext") ?: if (isAudioOnly) "mp3" else "mp4"
        val cookiesPath = parsed.getQueryParameter("cookies")

        val jobDir = File(tempDir, "ytdlp_${initialTask.id}").apply { mkdirs() }
        val outputTemplate = File(jobDir, "media.%(ext)s").absolutePath

        dao.update(
            initialTask.copy(
                status = DownloadStatus.RUNNING,
                errorMessage = null,
                updatedAt = System.currentTimeMillis()
            )
        )

        try {
            val request = YoutubeDLRequest(realUrl).apply {
                addOption("--no-mtime")
                addOption("--no-playlist")
                addOption("--no-check-certificates")
                addOption("--retries", "5")
                addOption("--fragment-retries", "5")
                addOption("--concurrent-fragments", "12")
                addOption("--buffer-size", "16K")
                addOption("--socket-timeout", "15")
                addOption("--http-chunk-size", "10M")
                addOption("--geo-bypass")
                if (!cookiesPath.isNullOrBlank() && File(cookiesPath).exists()) {
                    addOption("--cookies", cookiesPath)
                }
                if (isAudioOnly) {
                    addOption("-f", fmtSelector)
                    addOption("-x")
                    addOption("--audio-format", ext)
                    addOption("--audio-quality", "${bitrate}K")
                } else {
                    addOption("-f", fmtSelector)
                    addOption("--merge-output-format", "mp4")
                }
                addOption("-o", outputTemplate)
            }

            val expected = initialTask.expectedSizeBytes ?: 100L * 1024L * 1024L
            YoutubeDL.getInstance().execute(request, initialTask.id) { progress, _, _ ->
                val pct = progress.coerceIn(0f, 100f)
                val received = ((pct / 100f) * expected).toLong()
                val current = initialTask.copy(
                    status = DownloadStatus.RUNNING,
                    expectedSizeBytes = expected,
                    bytesReceived = received,
                    updatedAt = System.currentTimeMillis()
                )
                kotlinx.coroutines.runBlocking { dao.update(current) }
            }

            val downloadedFile = jobDir.listFiles()?.firstOrNull { it.isFile && it.length() > 0L }
                ?: throw IOException("Downloaded file not found")

            val savedUri = MediaStoreSaver.saveToPublicStorage(
                context = context,
                sourceFile = downloadedFile,
                title = initialTask.title,
                mimeType = initialTask.mimeType,
                customTreeUri = customTreeUri
            )

            dao.update(
                initialTask.copy(
                    status = DownloadStatus.COMPLETE,
                    destinationUri = savedUri.toString(),
                    expectedSizeBytes = downloadedFile.length(),
                    bytesReceived = downloadedFile.length(),
                    speedBytesPerSec = 0L,
                    errorMessage = null,
                    updatedAt = System.currentTimeMillis()
                )
            )
        } catch (e: CancellationException) {
            runCatching { YoutubeDL.getInstance().destroyProcessById(initialTask.id) }
            throw e
        } catch (e: Exception) {
            dao.update(
                initialTask.copy(
                    status = DownloadStatus.FAILED,
                    speedBytesPerSec = 0L,
                    errorMessage = e.localizedMessage ?: "Download failed",
                    updatedAt = System.currentTimeMillis()
                )
            )
        } finally {
            jobDir.deleteRecursively()
        }
    }
}
