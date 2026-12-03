package com.auravid.downloader

import com.auravid.downloader.core.network.UrlValidationResult
import com.auravid.downloader.core.network.UrlValidator
import com.auravid.downloader.core.storage.FileSanitizer
import com.auravid.downloader.provider.browser.BrowserMediaDetector
import com.auravid.downloader.provider.youtube_metadata.YouTubeMetadataProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreSecurityTests {

    @Test
    fun blocksDangerousUrlSchemes() {
        assertTrue(UrlValidator.validate("file:///etc/passwd") is UrlValidationResult.Invalid)
        assertTrue(UrlValidator.validate("javascript:alert(1)") is UrlValidationResult.Invalid)
        assertTrue(UrlValidator.validate("content://com.whatsapp/db") is UrlValidationResult.Invalid)
        assertTrue(UrlValidator.validate("https://127.0.0.1/test.mp4") is UrlValidationResult.Invalid)
    }

    @Test
    fun acceptsValidHttpsAndWarnsOnHttp() {
        assertTrue(UrlValidator.validate("https://example.com/video.mp4") is UrlValidationResult.ValidHttps)
        assertTrue(UrlValidator.validate("http://example.com/video.mp4") is UrlValidationResult.ValidHttpRequiresWarning)
    }

    @Test
    fun sanitizesPathTraversalFilenames() {
        val safe = FileSanitizer.sanitizeFilename("../../secret/evil:name?.mp4", "mp4")
        assertTrue(!safe.contains(".."))
        assertTrue(!safe.contains("/"))
        assertTrue(safe.endsWith(".mp4"))
    }

    @Test
    fun parsesYouTubeVideoAndPlaylistIds() {
        assertEquals("dQw4w9WgXcQ", YouTubeMetadataProvider.extractVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YouTubeMetadataProvider.extractVideoId("https://youtu.be/dQw4w9WgXcQ?t=10"))
        assertEquals("PL12345", YouTubeMetadataProvider.extractPlaylistId("https://www.youtube.com/playlist?list=PL12345"))
    }

    @Test
    fun browserDetectorSkipsYouTubeAndDetectsDirectMp4() {
        assertNull(BrowserMediaDetector.detectFromRequestUrl("https://www.youtube.com/watch?v=abc", "YT"))
        val detected = BrowserMediaDetector.detectFromRequestUrl("https://cdn.example.org/sample.mp4?token=1", "Sample")
        assertEquals("video/mp4", detected?.mimeType)
    }
}
