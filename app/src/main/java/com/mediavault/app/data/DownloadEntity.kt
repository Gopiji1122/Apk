package com.mediavault.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

object DownloadStatus {
    const val QUEUED = "QUEUED"
    const val DOWNLOADING = "DOWNLOADING"
    const val MERGING = "MERGING"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
    const val CANCELED = "CANCELED"
}

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val title: String,
    val sourceUrl: String,
    val thumbnailUrl: String? = null,
    val formatId: String,
    val formatLabel: String,
    val isAudioOnly: Boolean = false,
    val audioBitrateKbps: Int = 192,
    val fileExtension: String = "mp4",
    val expectedSizeBytes: Long = 0L,
    val progress: Float = 0f,
    val speedText: String = "",
    val etaSeconds: Long = -1L,
    val status: String = DownloadStatus.QUEUED,
    val filePath: String? = null,
    val errorMessage: String? = null,
    val cookiesFilePath: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
