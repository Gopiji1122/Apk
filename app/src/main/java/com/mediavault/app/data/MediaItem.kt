package com.mediavault.app.data

import android.net.Uri

data class LocalMediaItem(
    val id: String,
    val name: String,
    val uri: Uri,
    val filePath: String?,
    val isVideo: Boolean,
    val sizeBytes: Long,
    val dateModifiedSeconds: Long
)
