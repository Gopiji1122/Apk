package com.auravid.downloader.provider.ytdlp

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import java.io.File
import java.util.Locale

object YtDlpCookieHelper {

    private val youtubeAuthCookies = setOf(
        "SAPISID", "__Secure-3PAPISID", "__Secure-1PSID",
        "__Secure-3PSID", "SID", "LOGIN_INFO"
    )

    fun exportCookiesForUrl(context: Context, pageUrl: String): File? {
        return try {
            val raw = CookieManager.getInstance().getCookie(pageUrl) ?: return null
            if (raw.isBlank()) return null

            val uri = Uri.parse(pageUrl)
            val host = uri.host?.lowercase(Locale.ROOT) ?: return null
            val parts = host.split(".")
            val rootDomain = if (parts.size >= 2) "${parts[parts.size - 2]}.${parts[parts.size - 1]}" else host
            val isSecure = uri.scheme.equals("https", ignoreCase = true)

            val pairs = raw.split(";").mapNotNull { pair ->
                val t = pair.trim()
                val idx = t.indexOf('=')
                if (idx > 0) {
                    val k = t.substring(0, idx).trim()
                    val v = t.substring(idx + 1).trim()
                    if (k.isNotBlank() && v.isNotBlank()) k to v else null
                } else null
            }
            if (pairs.isEmpty()) return null

            // Skip anonymous YouTube guest cookies so yt-dlp works without "Please sign in" errors
            if (host.contains("youtube.com") || host.contains("youtu.be")) {
                if (pairs.none { (name, _) -> name in youtubeAuthCookies }) {
                    return null
                }
            }

            val dir = File(context.cacheDir, "cookies").apply { mkdirs() }
            val outFile = File(dir, "cookies_${System.currentTimeMillis()}.txt")
            val expiry = (System.currentTimeMillis() / 1000L) + (365L * 24L * 3600L)
            val domainField = if (rootDomain.startsWith(".")) rootDomain else ".$rootDomain"

            val text = buildString {
                appendLine("# Netscape HTTP Cookie File")
                pairs.forEach { (k, v) ->
                    appendLine("$domainField\tTRUE\t/\t${if (isSecure) "TRUE" else "FALSE"}\t$expiry\t$k\t$v")
                }
            }
            outFile.writeText(text)
            outFile
        } catch (_: Exception) {
            null
        }
    }
}
