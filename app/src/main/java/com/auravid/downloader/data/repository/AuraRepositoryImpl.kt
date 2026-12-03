package com.auravid.downloader.data.repository

import com.auravid.downloader.core.database.AuraDatabase
import com.auravid.downloader.core.database.QuickSiteEntity
import com.auravid.downloader.core.network.UrlValidationResult
import com.auravid.downloader.core.network.UrlValidator
import com.auravid.downloader.domain.model.AvailabilityStatus
import com.auravid.downloader.domain.model.InspectResult
import com.auravid.downloader.domain.model.MediaCategory
import com.auravid.downloader.domain.model.MediaInput
import com.auravid.downloader.provider.MediaProvider

class AuraRepositoryImpl(
    private val database: AuraDatabase,
    private val providers: List<MediaProvider>
) {
    suspend fun seedDefaultQuickSitesIfEmpty() {
        val dao = database.quickSiteDao()
        if (dao.count() > 0) return
        val defaults = listOf(
            QuickSiteEntity("yt", "YouTube", "https://m.youtube.com", "Immersive YouTube & official metadata", true, 0),
            QuickSiteEntity("whatsapp", "WhatsApp Status", "aura://status_saver", "Save user-selected WhatsApp statuses", false, 1),
            QuickSiteEntity("google", "Google", "https://www.google.com", "Open in-app browser via Google", false, 2),
            QuickSiteEntity("ytm", "YouTube Music", "https://music.youtube.com", "Official playback & rich metadata", true, 3),
            QuickSiteEntity("instagram", "Instagram", "https://www.instagram.com", "Authorized media detection", false, 4),
            QuickSiteEntity("reddit", "Reddit", "https://www.reddit.com", "Authorized media detection", false, 5),
            QuickSiteEntity("vimeo", "Vimeo", "https://vimeo.com", "Authorized media detection", false, 6),
            QuickSiteEntity("archive", "Internet Archive", "https://archive.org", "Open-license direct downloads", false, 7)
        )
        dao.insertAll(defaults)
    }

    suspend fun inspectUrl(rawUrl: String, allowHttp: Boolean = false, pageTitle: String? = null): InspectResult {
        return when (val validation = UrlValidator.validate(rawUrl)) {
            is UrlValidationResult.Invalid -> InspectResult(
                title = "Invalid URL",
                sourceUrl = rawUrl,
                sourceDomain = "",
                category = MediaCategory.OTHER,
                availability = AvailabilityStatus.UNSUPPORTED_OR_PROTECTED,
                explanation = validation.reason
            )
            is UrlValidationResult.ValidHttpRequiresWarning -> {
                if (!allowHttp) {
                    InspectResult(
                        title = validation.host,
                        sourceUrl = validation.normalizedUrl,
                        sourceDomain = validation.host,
                        category = MediaCategory.OTHER,
                        availability = AvailabilityStatus.REQUIRES_HTTP_CONFIRMATION,
                        explanation = "This URL uses unencrypted HTTP. Confirm before proceeding."
                    )
                } else {
                    dispatchToProviders(MediaInput(validation.normalizedUrl, pageTitle, allowHttp = true))
                }
            }
            is UrlValidationResult.ValidHttps -> {
                dispatchToProviders(MediaInput(validation.normalizedUrl, pageTitle, allowHttp = allowHttp))
            }
        }
    }

    private suspend fun dispatchToProviders(input: MediaInput): InspectResult {
        val provider = providers.firstOrNull { it.canHandle(input) }
        return provider?.inspect(input) ?: InspectResult(
            title = input.pageTitle ?: "Unsupported",
            sourceUrl = input.url,
            sourceDomain = "",
            category = MediaCategory.OTHER,
            availability = AvailabilityStatus.UNSUPPORTED_OR_PROTECTED,
            explanation = "No matching provider found for this URL."
        )
    }
}
