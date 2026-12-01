package com.mediavault.app.status

import android.net.Uri

data class StatusItem(
    val uri: Uri,
    val name: String,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val lastModified: Long
)
