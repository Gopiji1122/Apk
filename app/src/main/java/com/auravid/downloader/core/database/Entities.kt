package com.auravid.downloader.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.auravid.downloader.domain.model.DownloadStatus
import com.auravid.downloader.domain.model.MediaCategory

@Entity(tableName = "download_tasks")
data class DownloadTaskEntity(
    @PrimaryKey val id: String,
    val sourceUrl: String,
    val destinationUri: String? = null,
    val tempFilePath: String? = null,
    val title: String,
    val mimeType: String,
    val category: MediaCategory = MediaCategory.VIDEO,
    val artist: String? = null,
    val writer: String? = null,
    val album: String? = null,
    val artworkUrl: String? = null,
    val expectedSizeBytes: Long? = null,
    val bytesReceived: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val retryCount: Int = 0,
    val eTag: String? = null,
    val lastModified: String? = null,
    val supportsByteRanges: Boolean = false,
    val errorMessage: String? = null,
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "browsing_history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "saved_playlists")
data class SavedPlaylistEntity(
    @PrimaryKey val id: String,
    val title: String,
    val sourceUrl: String,
    val itemCount: Int,
    val isMetadataOnly: Boolean,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "quick_sites")
data class QuickSiteEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val note: String,
    val isOfficialMetadataOnly: Boolean = false,
    val sortOrder: Int = 0
)
