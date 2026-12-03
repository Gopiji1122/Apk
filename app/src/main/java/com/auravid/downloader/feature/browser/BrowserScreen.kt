package com.auravid.downloader.feature.browser

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.auravid.downloader.AuraApplication
import com.auravid.downloader.core.database.BookmarkEntity
import com.auravid.downloader.core.database.HistoryEntity
import com.auravid.downloader.core.network.UrlValidationResult
import com.auravid.downloader.core.network.UrlValidator
import com.auravid.downloader.domain.model.DetectedBrowserMedia
import com.auravid.downloader.domain.model.InspectResult
import com.auravid.downloader.domain.model.MediaCategory
import com.auravid.downloader.provider.browser.BrowserMediaDetector
import com.auravid.downloader.provider.youtube_metadata.YouTubeMetadataProvider
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    app: AuraApplication,
    initialUrl: String,
    onBackHome: () -> Unit,
    onNavigateDownloads: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var addressInput by remember(initialUrl) { mutableStateOf(initialUrl.ifBlank { "https://www.google.com" }) }
    var pageTitle by remember { mutableStateOf("Browser") }
    var progress by remember { mutableIntStateOf(0) }
    var desktopMode by remember { mutableStateOf(false) }
    var privateMode by remember { mutableStateOf(false) }
    var showOverlayBar by remember { mutableStateOf(false) }
    var showMediaSheet by remember { mutableStateOf(false) }
    var autoPlaylistPopup by remember { mutableStateOf<InspectResult?>(null) }
    var lastAutoPlaylistId by remember { mutableStateOf<String?>(null) }

    val detectedMedia = remember { mutableStateListOf<DetectedBrowserMedia>() }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var filePathCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        filePathCallback?.onReceiveValue(uris.toTypedArray())
        filePathCallback = null
    }

    fun loadValidatedUrl(raw: String) {
        when (val result = UrlValidator.validate(raw)) {
            is UrlValidationResult.ValidHttps -> {
                detectedMedia.clear()
                addressInput = result.normalizedUrl
                webViewRef?.loadUrl(result.normalizedUrl)
            }
            is UrlValidationResult.ValidHttpRequiresWarning -> {
                detectedMedia.clear()
                addressInput = result.normalizedUrl
                webViewRef?.loadUrl(result.normalizedUrl)
            }
            is UrlValidationResult.Invalid -> {
                val searchUrl = "https://www.google.com/search?q=${Uri.encode(raw)}"
                addressInput = searchUrl
                webViewRef?.loadUrl(searchUrl)
            }
        }
        showOverlayBar = false
    }

    // Full-screen edge-to-edge browser canvas (header hidden by default for maximum viewing area)
    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    @Suppress("DEPRECATION")
                    settings.allowUniversalAccessFromFileURLs = false
                    @Suppress("DEPRECATION")
                    settings.allowFileAccessFromFileURLs = false
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE)) {
                        WebSettingsCompat.setSafeBrowsingEnabled(settings, true)
                    }

                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val uri = request?.url ?: return false
                            val scheme = uri.scheme?.lowercase() ?: return true
                            return scheme != "https" && scheme != "http"
                        }

                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            val reqUrl = request?.url?.toString() ?: return null
                            val detected = BrowserMediaDetector.detectFromRequestUrl(reqUrl, pageTitle)
                            if (detected != null) {
                                post {
                                    if (detectedMedia.none { it.url == detected.url }) {
                                        detectedMedia.add(detected)
                                    }
                                }
                            }
                            return null
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            val loaded = url ?: return
                            addressInput = loaded
                            pageTitle = view?.title ?: loaded

                            val playlistId = YouTubeMetadataProvider.extractPlaylistId(loaded)
                            if (playlistId != null && playlistId != lastAutoPlaylistId) {
                                lastAutoPlaylistId = playlistId
                                scope.launch {
                                    autoPlaylistPopup = app.repository.inspectUrl(loaded, pageTitle = pageTitle)
                                }
                            }

                            if (!privateMode) {
                                scope.launch {
                                    app.database.browserDao().insertHistory(HistoryEntity(title = pageTitle, url = loaded))
                                }
                            }
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                        }
                        override fun onPermissionRequest(request: PermissionRequest?) {
                            request?.deny()
                        }
                        override fun onShowFileChooser(
                            webView: WebView?,
                            callback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?
                        ): Boolean {
                            filePathCallback?.onReceiveValue(null)
                            filePathCallback = callback
                            filePickerLauncher.launch(arrayOf("*/*"))
                            return true
                        }
                    }

                    webViewRef = this
                    loadUrl(addressInput)
                }
            }
        )

        // Slim 2dp top loading bar (zero wasted vertical space when idle)
        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)
            )
        }

        // On-demand collapsible overlay toolbar (hidden by default so full screen is available)
        AnimatedVisibility(
            visible = showOverlayBar,
            modifier = Modifier.align(Alignment.TopCenter).padding(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = addressInput,
                            onValueChange = { addressInput = it },
                            singleLine = true,
                            placeholder = { Text("URL or Google search") },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { loadValidatedUrl(addressInput) }) {
                            Icon(Icons.Default.Refresh, contentDescription = "Go / Reload")
                        }
                        IconButton(onClick = { showOverlayBar = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Hide bar")
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        IconButton(onClick = {
                            desktopMode = !desktopMode
                            webViewRef?.settings?.userAgentString = if (desktopMode) {
                                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
                            } else {
                                WebSettings.getDefaultUserAgent(context)
                            }
                            webViewRef?.reload()
                            showOverlayBar = false
                        }) {
                            Icon(
                                Icons.Default.Computer,
                                contentDescription = "Desktop Mode",
                                tint = if (desktopMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            privateMode = !privateMode
                            CookieManager.getInstance().setAcceptCookie(!privateMode)
                        }) {
                            Icon(
                                Icons.Default.Security,
                                contentDescription = "Private Mode",
                                tint = if (privateMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = {
                            scope.launch {
                                app.database.browserDao().insertBookmark(BookmarkEntity(title = pageTitle, url = addressInput))
                            }
                            showOverlayBar = false
                        }) {
                            Icon(Icons.Default.BookmarkBorder, contentDescription = "Bookmark")
                        }
                        IconButton(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(addressInput))) }
                            showOverlayBar = false
                        }) {
                            Icon(Icons.Default.OpenInBrowser, contentDescription = "Open external")
                        }
                    }
                }
            }
        }

        // Minimal floating corner pill (Back / Home / Toggle URL bar) keeping maximum browser area free
        if (!showOverlayBar) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (webViewRef?.canGoBack() == true) webViewRef?.goBack() else onBackHome()
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = onBackHome,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.Default.Home, contentDescription = "Home", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { showOverlayBar = true },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Browser menu", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Floating download button when supported non-DRM media is detected
        if (detectedMedia.isNotEmpty()) {
            FloatingActionButton(
                onClick = { showMediaSheet = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(14.dp),
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                BadgedBox(badge = { Badge { Text("${detectedMedia.size}") } }) {
                    Icon(Icons.Default.Download, contentDescription = "Detected media")
                }
            }
        }
    }

    // Auto-detected Playlist Pop-up
    autoPlaylistPopup?.let { res ->
        AlertDialog(
            onDismissRequest = { autoPlaylistPopup = null },
            title = { Text("Playlist Detected") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(res.title, fontWeight = FontWeight.SemiBold)
                    res.explanation?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (res.playlistItems.isNotEmpty()) {
                        Text("${res.playlistItems.size} item(s) found via official metadata API.")
                    }
                }
            },
            confirmButton = {
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(res.sourceUrl))) }
                    autoPlaylistPopup = null
                }) { Text("Open in YouTube Offline") }
            },
            dismissButton = {
                TextButton(onClick = { autoPlaylistPopup = null }) { Text("Close") }
            }
        )
    }

    if (showMediaSheet) {
        ModalBottomSheet(onDismissRequest = { showMediaSheet = false }) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Detected Downloadable Media", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(detectedMedia, key = { it.url }) { media ->
                        Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(12.dp).fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(media.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(media.mimeType, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.width(8.dp))
                                Button(onClick = {
                                    scope.launch {
                                        val category = when {
                                            media.mimeType.contains("mpegurl") -> MediaCategory.STREAM_HLS
                                            media.mimeType.contains("dash") -> MediaCategory.STREAM_DASH
                                            media.mimeType.startsWith("audio/") -> MediaCategory.AUDIO
                                            else -> MediaCategory.VIDEO
                                        }
                                        app.downloadQueueManager.enqueue(
                                            url = media.url,
                                            title = media.title,
                                            mimeType = media.mimeType,
                                            category = category
                                        )
                                        showMediaSheet = false
                                        onNavigateDownloads()
                                    }
                                }) { Text("Download") }
                            }
                        }
                    }
                }
            }
        }
    }
}
