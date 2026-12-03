package com.auravid.downloader.provider

import com.auravid.downloader.domain.model.InspectResult
import com.auravid.downloader.domain.model.MediaInput

interface MediaProvider {
    fun canHandle(input: MediaInput): Boolean
    suspend fun inspect(input: MediaInput): InspectResult
}
