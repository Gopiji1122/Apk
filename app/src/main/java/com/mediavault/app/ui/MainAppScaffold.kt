package com.mediavault.app.ui

import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.mediavault.app.browser.BrowserScreen
import com.mediavault.app.browser.SniffedMedia
import com.mediavault.app.downloader.DownloadBottomSheet
import com.mediavault.app.downloader.DownloadRepository
import com.mediavault.app.downloader.DownloadsScreen
import com.mediavault.app.downloader.ExtractionUiState
import com.mediavault.app.downloader.MediaExtractor
import com.mediavault.app.player.MediaLibraryScreen
import com.mediavault.app.player.PlayerScreen
import com.mediavault.app.status.StatusSaverScreen
import com.mediavault.app.ui.theme.CrimsonRed
import com.mediavault.app.ui.theme.ElectricBlue
import com.mediavault.app.ui.theme.ElectricViolet
import com.mediavault.app.ui.theme.EmeraldGreen
import kotlinx.coroutines.launch
import java.io.File

private data class ActivePlayback(
    val uri: Uri,
    val title: String
)

@Composable
fun MainAppScaffold(
    incomingSharedUrl: String?,
    onConsumeSharedUrl: () -> Unit,
    darkTheme: Boolean,
    onToggleDarkTheme: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableIntStateOf(0) }
    var isInBrowserMode by remember { mutableStateOf(false) }
    var extractionState by remember { mutableStateOf<ExtractionUiState>(ExtractionUiState.Idle) }
    var lastFallbackStreams by remember { mutableStateOf<List<SniffedMedia>>(emptyList()) }
    var showSettings by remember { mutableStateOf(false) }
    var activePlayback by remember { mutableStateOf<ActivePlayback?>(null) }

    val activeDownloads by DownloadRepository.observeActive().collectAsState(initial = emptyList())

    fun startExtraction(url: String, fallbacks: List<SniffedMedia>, forcePlaylist: Boolean = false) {
        lastFallbackStreams = fallbacks
        extractionState = ExtractionUiState.Loading(url)
        scope.launch {
            val result = MediaExtractor.extract(context, url, fallbacks, forcePlaylist)
            extractionState = result.fold(
                onSuccess = { ExtractionUiState.Ready(it) },
                onFailure = {
                    ExtractionUiState.Error(
                        url = url,
                        message = it.localizedMessage ?: "Unsupported link or network error."
                    )
                }
            )
        }
    }

    LaunchedEffect(incomingSharedUrl) {
        if (!incomingSharedUrl.isNullOrBlank()) {
            startExtraction(incomingSharedUrl, emptyList())
            onConsumeSharedUrl()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                AnimatedVisibility(
                    visible = !(currentTab == 0 && isInBrowserMode),
                    enter = fadeIn() + slideInVertically(initialOffsetY = { it }),
                    exit = fadeOut() + slideOutVertically(targetOffsetY = { it })
                ) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    NavigationBarItem(
                        selected = currentTab == 0,
                        onClick = { currentTab = 0 },
                        icon = { Icon(Icons.Rounded.Language, contentDescription = "Browser") },
                        label = { Text("Browser") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = CrimsonRed,
                            selectedTextColor = CrimsonRed,
                            indicatorColor = CrimsonRed.copy(alpha = 0.14f)
                        )
                    )
                    NavigationBarItem(
                        selected = currentTab == 1,
                        onClick = { currentTab = 1 },
                        icon = {
                            BadgedBox(
                                badge = {
                                    if (activeDownloads.isNotEmpty()) {
                                        Badge(containerColor = CrimsonRed) {
                                            Text(activeDownloads.size.toString())
                                        }
                                    }
                                }
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = "Downloads")
                            }
                        },
                        label = { Text("Downloads") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = ElectricBlue,
                            selectedTextColor = ElectricBlue,
                            indicatorColor = ElectricBlue.copy(alpha = 0.14f)
                        )
                    )
                    NavigationBarItem(
                        selected = currentTab == 2,
                        onClick = { currentTab = 2 },
                        icon = { Icon(Icons.Rounded.Whatshot, contentDescription = "Status") },
                        label = { Text("Status") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = EmeraldGreen,
                            selectedTextColor = EmeraldGreen,
                            indicatorColor = EmeraldGreen.copy(alpha = 0.14f)
                        )
                    )
                    NavigationBarItem(
                        selected = currentTab == 3,
                        onClick = { currentTab = 3 },
                        icon = { Icon(Icons.Rounded.PlayCircle, contentDescription = "Media") },
                        label = { Text("Media") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = ElectricViolet,
                            selectedTextColor = ElectricViolet,
                            indicatorColor = ElectricViolet.copy(alpha = 0.14f)
                        )
                    )
                }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (currentTab) {
                    0 -> BrowserScreen(
                        onRequestDownload = { url, streams, isPl -> startExtraction(url, streams, isPl) },
                        onOpenSettings = { showSettings = true },
                        onBrowserModeChanged = { inBrowser -> isInBrowserMode = inBrowser }
                    )

                    1 -> DownloadsScreen(
                        onPlayFile = { path, title ->
                            activePlayback = ActivePlayback(Uri.fromFile(File(path)), title)
                        }
                    )

                    2 -> StatusSaverScreen(
                        onPlayStatusUri = { uri, title ->
                            activePlayback = ActivePlayback(uri, title)
                        }
                    )

                    3 -> MediaLibraryScreen(
                        onPlayUri = { uri, title ->
                            activePlayback = ActivePlayback(uri, title)
                        }
                    )
                }
            }
        }

        // VidMate-Style Format & Quality Selection Bottom Sheet
        DownloadBottomSheet(
            state = extractionState,
            onDismiss = { extractionState = ExtractionUiState.Idle },
            onRetry = { retryUrl -> startExtraction(retryUrl, lastFallbackStreams) },
            onStartDownload = { info, format ->
                extractionState = ExtractionUiState.Idle
                scope.launch {
                    val count = DownloadRepository.enqueueDownload(context, info, format)
                    val msg = if (count > 1) "Queued $count playlist videos (${format.badge})" else "Download started (${format.label})"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        )

        if (showSettings) {
            SettingsDialog(
                darkTheme = darkTheme,
                onToggleDarkTheme = onToggleDarkTheme,
                onDismiss = { showSettings = false }
            )
        }

        // Fullscreen Built-in Media3 ExoPlayer Overlay
        activePlayback?.let { playback ->
            PlayerScreen(
                mediaUri = playback.uri,
                title = playback.title,
                onClose = { activePlayback = null }
            )
        }
    }
}
