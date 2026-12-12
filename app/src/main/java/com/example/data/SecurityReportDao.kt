package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SecurityReportDao {

    @Query("SELECT * FROM security_reports ORDER BY timestamp DESC")
    fun observeAllReports(): Flow<List<SecurityReportEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReport(report: SecurityReportEntity): Long

    @Query("UPDATE security_reports SET openedAppsDelimited = :openedApps, detailSummary = :detailSummary WHERE id = :id")
    suspend fun updateSessionApps(id: Long, openedApps: String, detailSummary: String)

    @Query("SELECT photoPath FROM security_reports WHERE id = :id")
    suspend fun getPhotoPathById(id: Long): String?

    @Query("DELETE FROM security_reports WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT photoPath FROM security_reports WHERE photoPath IS NOT NULL")
    suspend fun getAllPhotoPaths(): List<String>

    @Query("DELETE FROM security_reports")
    suspend fun deleteAll()

    @Query(
        """
        SELECT photoPath FROM security_reports
        WHERE photoPath IS NOT NULL AND id NOT IN (
            SELECT id FROM security_reports ORDER BY timestamp DESC LIMIT :keepLimit
        )
        """
    )
    suspend fun getOverflowPhotoPaths(keepLimit: Int): List<String>

    @Query(
        """
        DELETE FROM security_reports
        WHERE id NOT IN (
            SELECT id FROM security_reports ORDER BY timestamp DESC LIMIT :keepLimit
        )
        """
    )
    suspend fun deleteOverflowReports(keepLimit: Int)
}
