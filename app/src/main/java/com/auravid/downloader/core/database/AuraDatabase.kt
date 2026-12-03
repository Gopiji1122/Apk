package com.auravid.downloader.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.auravid.downloader.domain.model.DownloadStatus
import com.auravid.downloader.domain.model.MediaCategory

class AuraTypeConverters {
    @TypeConverter
    fun fromStatus(status: DownloadStatus): String = status.name

    @TypeConverter
    fun toStatus(value: String): DownloadStatus =
        runCatching { DownloadStatus.valueOf(value) }.getOrDefault(DownloadStatus.FAILED)

    @TypeConverter
    fun fromCategory(category: MediaCategory): String = category.name

    @TypeConverter
    fun toCategory(value: String): MediaCategory =
        runCatching { MediaCategory.valueOf(value) }.getOrDefault(MediaCategory.OTHER)
}

@Database(
    entities = [
        DownloadTaskEntity::class,
        BookmarkEntity::class,
        HistoryEntity::class,
        SavedPlaylistEntity::class,
        QuickSiteEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(AuraTypeConverters::class)
abstract class AuraDatabase : RoomDatabase() {
    abstract fun downloadTaskDao(): DownloadTaskDao
    abstract fun browserDao(): BrowserDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun quickSiteDao(): QuickSiteDao

    companion object {
        @Volatile
        private var INSTANCE: AuraDatabase? = null

        fun getInstance(context: Context): AuraDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AuraDatabase::class.java,
                    "aura_vid_downloader.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
