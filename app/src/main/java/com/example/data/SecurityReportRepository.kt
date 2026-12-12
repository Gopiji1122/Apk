package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class SecurityReportRepository(
    private val context: Context,
    private val dao: SecurityReportDao
) {
    val allReports: Flow<List<SecurityReportEntity>> = dao.observeAllReports()

    suspend fun insertReport(
        eventType: SecurityEventType,
        photoPath: String? = null,
        openedApps: List<String> = emptyList(),
        detailSummary: String = "",
        keepLimit: Int = 50
    ): Long = withContext(Dispatchers.IO) {
        val entity = SecurityReportEntity(
            timestamp = System.currentTimeMillis(),
            eventType = eventType.code,
            photoPath = photoPath,
            openedAppsDelimited = openedApps.joinToString("|"),
            detailSummary = detailSummary
        )
        val insertedId = dao.insertReport(entity)
        pruneBeyondLimit(keepLimit)
        insertedId
    }

    suspend fun updateSessionApps(
        reportId: Long,
        openedApps: List<String>,
        detailSummary: String
    ) = withContext(Dispatchers.IO) {
        dao.updateSessionApps(
            id = reportId,
            openedApps = openedApps.joinToString("|"),
            detailSummary = detailSummary
        )
    }

    suspend fun deleteReport(id: Long) = withContext(Dispatchers.IO) {
        val photoPath = dao.getPhotoPathById(id)
        dao.deleteById(id)
        deletePrivatePhotoSafely(photoPath)
    }

    suspend fun clearAllReports() = withContext(Dispatchers.IO) {
        val paths = dao.getAllPhotoPaths()
        dao.deleteAll()
        paths.forEach { deletePrivatePhotoSafely(it) }
        // Sweep any orphan images in private intruders folder
        val intrudersDir = File(context.filesDir, INTRUDERS_DIR_NAME)
        if (intrudersDir.exists() && intrudersDir.isDirectory) {
            intrudersDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name != ".nomedia") {
                    runCatching { file.delete() }
                }
            }
        }
    }

    suspend fun pruneBeyondLimit(keepLimit: Int) = withContext(Dispatchers.IO) {
        val safeLimit = keepLimit.coerceAtLeast(1)
        val overflowPaths = dao.getOverflowPhotoPaths(safeLimit)
        dao.deleteOverflowReports(safeLimit)
        overflowPaths.forEach { deletePrivatePhotoSafely(it) }
    }

    private fun deletePrivatePhotoSafely(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val file = File(path)
            val intrudersDir = File(context.filesDir, INTRUDERS_DIR_NAME).canonicalFile
            if (file.exists() && file.canonicalFile.parentFile == intrudersDir) {
                file.delete()
            }
        }
    }

    companion object {
        const val INTRUDERS_DIR_NAME = "intruders"
    }
}
