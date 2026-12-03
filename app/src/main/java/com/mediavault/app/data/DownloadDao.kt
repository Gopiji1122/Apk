package com.mediavault.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED', 'DOWNLOADING', 'MERGING') ORDER BY createdAt ASC")
    fun observeActive(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED' ORDER BY createdAt DESC")
    fun observeCompleted(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: DownloadEntity)

    @Query("UPDATE downloads SET progress = :progress, etaSeconds = :eta, speedText = :speed, status = :status WHERE id = :id AND status != 'CANCELED'")
    suspend fun updateProgress(id: String, progress: Float, eta: Long, speed: String, status: String)

    @Query("UPDATE downloads SET status = :status, filePath = :filePath, progress = 100.0, speedText = '', etaSeconds = 0, errorMessage = NULL WHERE id = :id")
    suspend fun markCompleted(id: String, status: String, filePath: String?)

    @Query("UPDATE downloads SET status = :status, errorMessage = :error, speedText = '' WHERE id = :id")
    suspend fun markFailed(id: String, status: String, error: String?)

    @Query("UPDATE downloads SET status = 'FAILED', errorMessage = 'Interrupted - tap retry', speedText = '' WHERE status IN ('QUEUED', 'DOWNLOADING', 'MERGING')")
    suspend fun failInterrupted()

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM downloads WHERE status IN ('COMPLETED', 'FAILED', 'CANCELED')")
    suspend fun clearFinished()
}
