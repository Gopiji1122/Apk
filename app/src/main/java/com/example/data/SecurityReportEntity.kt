package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "security_reports")
data class SecurityReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
    val eventType: String,
    val photoPath: String? = null,
    val openedAppsDelimited: String = "",
    val detailSummary: String = ""
) {
    fun parsedEventType(): SecurityEventType = SecurityEventType.fromCode(eventType)

    fun openedAppPackages(): List<String> =
        openedAppsDelimited
            .split("|")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
}
