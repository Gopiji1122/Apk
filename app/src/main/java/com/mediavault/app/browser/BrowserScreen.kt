package com.mediavault.app.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.compose.AsyncImage
import com.mediavault.app.ui.theme.CrimsonGlow
import com.mediavault.app.ui.theme.CrimsonRed
import com.mediavault.app.ui.theme.ElectricBlue
import com.mediavault.app.ui.theme.ElectricViolet
import com.mediavault.app.ui.theme.EmeraldGreen

private data class SiteShortcut(
    val name: String,
    val domain: String,
    val url: String,
    val fallbackBg: Color
) {
    val iconUrl: String
        get() = "https://www.google.com/s2/favicons?sz=128&domain=$domain"
}

private data class SiteCategory(
    val title: String,
    val accent: Color,
    val sites: List<SiteShortcut>
)

private val homeSiteCategories = listOf(
    SiteCategory(
        title = "Video & Streaming",
        accent = CrimsonRed,
        sites = listOf(
            SiteShortcut("YouTube", "youtube.com", "https://m.youtube.com", Color(0xFFFF0033)),
            SiteShortcut("Vimeo", "vimeo.com", "https://vimeo.com", Color(0xFF00ADEF)),
            SiteShortcut("Dailymotion", "dailymotion.com", "https://www.dailymotion.com", Color(0xFF0066DC)),
            SiteShortcut("Twitch", "twitch.tv", "https://m.twitch.tv", Color(0xFF9146FF)),
            SiteShortcut("Rumble", "rumble.com", "https://rumble.com", Color(0xFF85C742))
        )
    ),
    SiteCategory(
        title = "Social Media",
        accent = Color(0xFFDD2A7B),
        sites = listOf(
            SiteShortcut("Instagram", "instagram.com", "https://www.instagram.com", Color(0xFFDD2A7B)),
            SiteShortcut("Facebook", "facebook.com", "https://m.facebook.com", Color(0xFF1877F2)),
            SiteShortcut("X / Twitter", "x.com", "https://x.com", Color(0xFF1F2937)),
            SiteShortcut("Reddit", "reddit.com", "https://www.reddit.com", Color(0xFFFF4500)),
            SiteShortcut("Pinterest", "pinterest.com", "https://www.pinterest.com", Color(0xFFE60023)),
            SiteShortcut("Threads", "threads.net", "https://www.threads.net", Color(0xFF111111))
        )
    ),
    SiteCategory(
        title = "Music & Audio",
        accent = EmeraldGreen,
        sites = listOf(
            SiteShortcut("YT Music", "music.youtube.com", "https://music.youtube.com", Color(0xFFFF0033)),
            SiteShortcut("SoundCloud", "soundcloud.com", "https://m.soundcloud.com", Color(0xFFFF5500)),
            SiteShortcut("Mixcloud", "mixcloud.com", "https://www.mixcloud.com", Color(0xFF5000FF)),
            SiteShortcut("Bandcamp", "bandcamp.com", "https://bandcamp.com", Color(0xFF1DA0C3)),
            SiteShortcut("JioSaavn", "jiosaavn.com", "https://www.jiosaavn.com", Color(0xFF2BC5B4))
        )
    ),
    SiteCategory(
        title = "Search & Tools",
        accent = ElectricBlue,
        sites = listOf(
            SiteShortcut("Google", "google.com", "https://www.google.com", Color(0xFF4285F4)),
            SiteShortcut("DuckDuckGo", "duckduckgo.com", "https://duckduckgo.com", Color(0xFFDE5833)),
            SiteShortcut("Wikipedia", "wikipedia.org", "https://en.m.wikipedia.org", Color(0xFF334155)),
            SiteShortcut("Archive", "archive.org", "https://archive.org", Color(0xFF475569))
        )
    )
)

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    onRequestDownload: (url: String, fallbackStreams: List<SniffedMedia>, forcePlaylist: Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onBrowserModeChanged: (Boolean) -> Unit,
    active: Boolean = true
) {
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isHomeView by remember { mutableStateOf(true) }
    var urlInput by remember { mutableStateOf("") }
    var currentUrl by remember { mutableStateOf("") }
    var pageProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var desktopMode by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    // Clipboard link detection: only show Paste Link when clipboard has an actual URL
    var clipboardUrl by remember { mutableStateOf<String?>(null) }

    fun refreshClipboardUrl() {
        val text = clipboardManager.getText()?.text.orEmpty().trim()
        clipboardUrl = MediaSniffer.extractFirstUrl(text)
    }

    LaunchedEffect(Unit) {
        refreshClipboardUrl()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshClipboardUrl()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Inform parent scaffold so bottom nav bar fades out in browser mode
    LaunchedEffect(isHomeView) {
        onBrowserModeChanged(!isHomeView)
        if (isHomeView) refreshClipboardUrl()
    }

    val sniffedStreams = remember { mutableStateListOf<SniffedMedia>() }
    val isDownloadable = !isHomeView && (MediaSniffer.isKnownMediaPage(currentUrl) || sniffedStreams.isNotEmpty())
    val isPlaylistPage = !isHomeView && MediaSniffer.isYouTubePlaylistUrl(currentUrl)

    var miniVideoId by remember { mutableStateOf<String?>(null) }
    var miniVideoUrl by remember { mutableStateOf<String?>(null) }

    // The browser stays alive while other tabs are open: pause it (and stop its audio) when hidden
    LaunchedEffect(active, webViewRef) {
        if (active) webViewRef?.onResume() else webViewRef?.onPause()
    }
    DisposableEffect(Unit) { onDispose { webViewRef?.destroy() } }

    BackHandler(enabled = active && !isHomeView) {
        val ytId = MediaSniffer.extractYouTubeVideoId(currentUrl)
        if (ytId != null) {
            miniVideoId = ytId
            miniVideoUrl = currentUrl
            webViewRef?.onPause()
            webViewRef?.loadUrl("about:blank")
            isHomeView = true
            sniffedStreams.clear()
        } else {
            val wv = webViewRef
            if (wv != null && wv.canGoBack()) {
                wv.goBack()
            } else {
                isHomeView = true
                sniffedStreams.clear()
            }
        }
    }

    fun navigateTo(raw: String) {
        val target = MediaSniffer.normalizeUserInputToUrl(raw)
        urlInput = target
        currentUrl = target
        sniffedStreams.clear()
        isHomeView = false
        focusManager.clearFocus()
        miniVideoId = null
        webViewRef?.onResume()
        webViewRef?.loadUrl(target)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Single Unified Real-Browser Top Bar (Combines previous 2 bars into 1 sleek toolbar)
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Home button (or Back when browsing)
                        IconButton(
                            onClick = {
                                if (!isHomeView) {
                                    isHomeView = true
                                    sniffedStreams.clear()
                                }
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = "Home",
                                tint = if (isHomeView) CrimsonRed else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        // Compact Chrome-style Address / Search Pill
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (!isHomeView && currentUrl.startsWith("https://")) {
                                        Icons.Rounded.Lock
                                    } else {
                                        Icons.Rounded.Search
                                    },
                                    contentDescription = null,
                                    tint = if (!isHomeView && currentUrl.startsWith("https://")) {
                                        EmeraldGreen
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (urlInput.isEmpty()) {
                                        Text(
                                            text = "Search or enter website URL",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = urlInput,
                                        onValueChange = { urlInput = it },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 13.sp
                                        ),
                                        cursorBrush = SolidColor(CrimsonRed),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                        keyboardActions = KeyboardActions(
                                            onGo = {
                                                if (urlInput.isNotBlank()) navigateTo(urlInput)
                                            }
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                // Inside-bar trailing action: Reload/Stop in browser mode, or Clear when typing
                                if (!isHomeView) {
                                    IconButton(
                                        onClick = {
                                            if (isLoading) webViewRef?.stopLoading() else webViewRef?.reload()
                                        },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                                            contentDescription = "Reload",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else if (urlInput.isNotBlank()) {
                                    IconButton(
                                        onClick = { urlInput = "" },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Clear",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Compact Overflow Menu (Back, Forward, Desktop Mode, Settings) — keeps top bar to 1 row
                        Box {
                            IconButton(
                                onClick = {
                                    if (isHomeView) {
                                        onOpenSettings()
                                    } else {
                                        showOverflowMenu = true
                                    }
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (isHomeView) Icons.Rounded.Settings else Icons.Rounded.MoreVert,
                                    contentDescription = "Menu",
                                    modifier = Modifier.size(21.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Back") },
                                    leadingIcon = { Icon(Icons.Rounded.ArrowBack, contentDescription = null) },
                                    enabled = canGoBack,
                                    onClick = {
                                        showOverflowMenu = false
                                        webViewRef?.goBack()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Forward") },
                                    leadingIcon = { Icon(Icons.Rounded.ArrowForward, contentDescription = null) },
                                    enabled = canGoForward,
                                    onClick = {
                                        showOverflowMenu = false
                                        webViewRef?.goForward()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (desktopMode) "Mobile Site" else "Desktop Site") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (desktopMode) Icons.Rounded.PhoneAndroid else Icons.Rounded.DesktopWindows,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        desktopMode = !desktopMode
                                        webViewRef?.let { wv ->
                                            wv.settings.userAgentString = if (desktopMode) {
                                                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
                                            } else {
                                                WebSettings.getDefaultUserAgent(wv.context)
                                            }
                                            wv.settings.useWideViewPort = true
                                            wv.settings.loadWithOverviewMode = true
                                            wv.reload()
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Settings") },
                                    leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenSettings()
                                    }
                                )
                            }
                        }
                    }

                    if (isLoading && pageProgress in 1..99) {
                        LinearProgressIndicator(
                            progress = { pageProgress / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp),
                            color = CrimsonRed,
                            trackColor = Color.Transparent
                        )
                    }
                }
            }

            // Main Content: Categorized Home Dashboard or Full-Screen WebView
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

                            val cookieManager = CookieManager.getInstance()
                            cookieManager.setAcceptCookie(true)
                            cookieManager.setAcceptThirdPartyCookies(this, true)

                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    isLoading = true
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                        urlInput = url
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    isLoading = false
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                        urlInput = url
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                    CookieManager.getInstance().flush()
                                }

                                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                    super.doUpdateVisitedHistory(view, url, isReload)
                                    if (!url.isNullOrBlank() && url != currentUrl) {
                                        currentUrl = url
                                        urlInput = url
                                        sniffedStreams.clear()
                                    }
                                    canGoBack = view?.canGoBack() == true
                                    canGoForward = view?.canGoForward() == true
                                }

                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val reqUrl = request?.url?.toString()
                                    val sniffed = MediaSniffer.inspectNetworkRequest(reqUrl)
                                    if (sniffed != null) {
                                        view?.post {
                                            if (sniffedStreams.none { it.url == sniffed.url }) {
                                                sniffedStreams.add(0, sniffed)
                                                if (sniffedStreams.size > 10) {
                                                    sniffedStreams.removeAt(sniffedStreams.lastIndex)
                                                }
                                            }
                                        }
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }
                            }

                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    pageProgress = newProgress
                                }
                            }

                            webViewRef = this
                        }
                    }
                )

                if (isHomeView) {
                    HomeDashboard(
                        clipboardUrl = clipboardUrl,
                        onSiteClick = { navigateTo(it.url) },
                        onPasteLinkDownload = { copied ->
                            onRequestDownload(copied, emptyList(), false)
                        }
                    )
                }
            }
        }

        // Floating Crimson Red Download Button
        val infiniteTransition = rememberInfiniteTransition(label = "fab_pulse")
        val pulseScale by infiniteTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse_scale"
        )

        AnimatedVisibility(
            visible = isDownloadable,
            enter = scaleIn(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow
                )
            ) + fadeIn(),
            exit = scaleOut() + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 22.dp)
        ) {
            FloatingActionButton(
                onClick = {
                    val target = if (MediaSniffer.isKnownMediaPage(currentUrl)) {
                        currentUrl
                    } else {
                        sniffedStreams.firstOrNull()?.url ?: currentUrl
                    }
                    onRequestDownload(target, sniffedStreams.toList(), false)
                },
                shape = CircleShape,
                containerColor = CrimsonRed,
                contentColor = Color.White,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 10.dp,
                    pressedElevation = 14.dp
                ),
                modifier = Modifier
                    .size(62.dp)
                    .scale(pulseScale)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = "Download Media",
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        // Dedicated "Download Playlist" Floating Pill when on a YouTube Playlist
        AnimatedVisibility(
            visible = isPlaylistPage,
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 18.dp, bottom = 26.dp)
        ) {
            Surface(
                onClick = { onRequestDownload(currentUrl, emptyList(), true) },
                shape = RoundedCornerShape(24.dp),
                color = ElectricViolet,
                shadowElevation = 10.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlaylistPlay,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Download Playlist",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // Floating Mini Video Screen when pressing Back on a YouTube video
        val activeMiniId = miniVideoId
        if (activeMiniId != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Black,
                shadowElevation = 14.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = 14.dp)
                    .width(210.dp)
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(118.dp)
                            .background(Color.Black)
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.mediaPlaybackRequiresUserGesture = false
                                    webViewClient = WebViewClient()
                                    webChromeClient = WebChromeClient()
                                    loadUrl("https://www.youtube.com/embed/$activeMiniId?autoplay=1&playsinline=1")
                                }
                            }
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                val targetUrl = miniVideoUrl ?: "https://m.youtube.com/watch?v=$activeMiniId"
                                navigateTo(targetUrl)
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInFull,
                                contentDescription = "Expand Video",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                val targetUrl = miniVideoUrl ?: "https://m.youtube.com/watch?v=$activeMiniId"
                                onRequestDownload(targetUrl, emptyList(), false)
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Download Video",
                                tint = CrimsonRed,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                miniVideoId = null
                                miniVideoUrl = null
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close Mini Player",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeDashboard(
    clipboardUrl: String?,
    onSiteClick: (SiteShortcut) -> Unit,
    onPasteLinkDownload: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Brand Logo Header
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(CrimsonRed, CrimsonGlow, ElectricViolet)
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                Column {
                    Text(
                        text = "MediaVault",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Browse any website and tap the red button to download.",
                        color = Color.White.copy(alpha = 0.90f),
                        fontSize = 12.sp
                    )
                }
            }
        }

        // Smart Clipboard Banner: ONLY shown when user actually has a link copied in clipboard
        item {
            AnimatedVisibility(
                visible = !clipboardUrl.isNullOrBlank(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                val link = clipboardUrl.orEmpty()
                Surface(
                    onClick = { onPasteLinkDownload(link) },
                    shape = RoundedCornerShape(16.dp),
                    color = CrimsonRed.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(CrimsonRed)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Copied Link Detected — Tap to Download",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = CrimsonRed
                            )
                            Text(
                                text = link,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Categorized Website Directory with Real Website Logo Icons
        items(homeSiteCategories, key = { it.title }) { category ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(width = 4.dp, height = 16.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(category.accent)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = category.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(category.sites, key = { it.url }) { site ->
                        SiteLogoTile(site = site, onClick = { onSiteClick(site) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SiteLogoTile(
    site: SiteShortcut,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.width(78.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(site.fallbackBg.copy(alpha = 0.14f))
            ) {
                // Real website logo icon loaded via Coil
                AsyncImage(
                    model = site.iconUrl,
                    contentDescription = site.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            }
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = site.name,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
