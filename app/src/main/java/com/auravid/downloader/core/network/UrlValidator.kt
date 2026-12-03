package com.auravid.downloader.core.network

import java.net.InetAddress
import java.net.URI
import java.util.Locale

sealed class UrlValidationResult {
    data class ValidHttps(val normalizedUrl: String, val host: String) : UrlValidationResult()
    data class ValidHttpRequiresWarning(val normalizedUrl: String, val host: String) : UrlValidationResult()
    data class Invalid(val reason: String) : UrlValidationResult()
}

object UrlValidator {
    private val BLOCKED_SCHEMES = setOf("file", "content", "javascript", "data", "blob", "intent", "about")

    fun validate(rawInput: String, allowPrivateHosts: Boolean = false): UrlValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return UrlValidationResult.Invalid("URL is empty")

        val withScheme = if (!trimmed.contains("://") && !trimmed.startsWith("javascript:", true)) {
            "https://$trimmed"
        } else {
            trimmed
        }

        val uri = try {
            URI(withScheme)
        } catch (e: Exception) {
            return UrlValidationResult.Invalid("Malformed URL")
        }

        val scheme = uri.scheme?.lowercase(Locale.US)
            ?: return UrlValidationResult.Invalid("Missing URL scheme")

        if (scheme in BLOCKED_SCHEMES) {
            return UrlValidationResult.Invalid("Scheme '$scheme://' is blocked for security")
        }
        if (scheme != "https" && scheme != "http") {
            return UrlValidationResult.Invalid("Only HTTPS and HTTP URLs are supported")
        }

        val host = uri.host?.lowercase(Locale.US)
            ?: return UrlValidationResult.Invalid("Missing host name")

        if (!allowPrivateHosts && isPrivateOrLocalHost(host)) {
            return UrlValidationResult.Invalid("Local or private network addresses are blocked")
        }

        return if (scheme == "https") {
            UrlValidationResult.ValidHttps(uri.toASCIIString(), host)
        } else {
            UrlValidationResult.ValidHttpRequiresWarning(uri.toASCIIString(), host)
        }
    }

    fun isPrivateOrLocalHost(host: String): Boolean {
        if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host.endsWith(".local")) {
            return true
        }
        return try {
            val addr = InetAddress.getByName(host)
            addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress
        } catch (_: Exception) {
            false
        }
    }

    fun redactForLog(url: String): String {
        val qIdx = url.indexOf('?')
        return if (qIdx > 0) "${url.substring(0, qIdx)}?[REDACTED]" else url
    }
}
