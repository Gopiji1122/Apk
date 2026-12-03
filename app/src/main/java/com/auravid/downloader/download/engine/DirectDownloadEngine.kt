package com.auravid.downloader.download.engine

import android.content.Context
import android.net.Uri
import com.auravid.downloader.core.database.DownloadTaskDao
import com.auravid.downloader.core.database.DownloadTaskEntity
import com.auravid.downloader.core.storage.MediaStoreSaver
import com.auravid.downloader.domain.model.DownloadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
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
        customTreeUri: Uri? = null
    ) = withContext(Dispatchers.IO) {
        var task = dao.getById(taskId) ?: return@withContext
        val tempFile = task.tempFilePath?.let { File(it) }
            ?: File(tempDir, "${task.id}.part")

        var existingBytes = if (tempFile.exists() && task.supportsByteRanges) tempFile.length() else 0L
        var attempt = task.retryCount
        val maxAttempts = 4

        while (isActive) {
            try {
                val requestBuilder = Request.Builder().url(task.sourceUrl)
                if (existingBytes > 0L && task.supportsByteRanges) {
                    requestBuilder.header("Range", "bytes=$existingBytes-")
                    val validator = task.eTag ?: task.lastModified
                    if (!validator.isNullOrBlank()) {
                        requestBuilder.header("If-Range", validator)
                    }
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
                        // Server did not honor byte-range or file changed: restart cleanly
                        existingBytes = 0L
                        if (tempFile.exists()) tempFile.delete()
                    }

                    val body = response.body ?: throw IOException("Empty response body")
                    val contentLength = body.contentLength().takeIf { it > 0L }
                    val totalSize = if (isPartial && contentLength != null) {
                        existingBytes + contentLength
                    } else {
                        contentLength ?: task.expectedSizeBytes
                    }

                    val supportsRanges = isPartial ||
                        response.header("Accept-Ranges")?.contains("bytes", true) == true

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
                                    task = task.copy(
                                        bytesReceived = received,
                                        speedBytesPerSec = speed,
                                        updatedAt = now
                                    )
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
}
