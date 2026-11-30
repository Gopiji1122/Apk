package com.gopiji.aurastudio

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gopiji.aurastudio.data.StudioStorage
import com.gopiji.aurastudio.engine.OnnxStudioEngine
import com.gopiji.aurastudio.theme.AuraStudioTheme
import com.gopiji.aurastudio.theme.StudioThemeMode
import com.gopiji.aurastudio.ui.ImageStudioScreen
import com.gopiji.aurastudio.ui.ModelHubScreen
import com.gopiji.aurastudio.ui.SubtitleStudioScreen
import com.gopiji.aurastudio.ui.ThumbnailStudioScreen
import com.gopiji.aurastudio.ui.VoiceStudioScreen
import kotlinx.coroutines.launch

enum class StudioTab(val label: String, val icon: ImageVector) {
    IMAGE("Image", Icons.Default.Image),
    VOICE("Voice", Icons.Default.GraphicEq),
    SUBTITLES("Subtitles", Icons.Default.Subtitles),
    THUMBNAIL("Thumbnail", Icons.Default.Layers),
    MODELS("Models", Icons.Default.Download)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AuraStudioRoot() }
    }

    override fun onDestroy() {
        super.onDestroy()
        OnnxStudioEngine.unloadActive()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuraStudioRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val storage = remember { StudioStorage(context) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    var themeMode by remember { mutableStateOf(storage.themeMode) }
    val tabHistory = remember { mutableStateListOf(StudioTab.IMAGE) }
    val currentTab = tabHistory.last()
    var sharedCutout by remember { mutableStateOf<Bitmap?>(null) }

    fun selectTab(tab: StudioTab) {
        if (tabHistory.lastOrNull() != tab) {
            // Free ONNX RAM when switching away from Image Studio
            if (currentTab == StudioTab.IMAGE && tab != StudioTab.IMAGE) {
                OnnxStudioEngine.unloadActive()
            }
            tabHistory.add(tab)
            if (tabHistory.size > 15) tabHistory.removeAt(0)
        }
    }

    BackHandler(enabled = drawerState.isOpen || tabHistory.size > 1) {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else if (tabHistory.size > 1) {
            tabHistory.removeAt(tabHistory.lastIndex)
        }
    }

    AuraStudioTheme(mode = themeMode) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = MaterialTheme.colorScheme.surface,
                    drawerContentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(280.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp)) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Aura Studio", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                Text("Offline ONNX AI Suite", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.height(6.dp))

                        StudioTab.entries.forEach { tab ->
                            DrawerNavItem(
                                icon = tab.icon,
                                label = when (tab) {
                                    StudioTab.IMAGE -> "Image Studio (BG + Upscale)"
                                    StudioTab.VOICE -> "Voiceover Studio (TTS)"
                                    StudioTab.SUBTITLES -> "Subtitle Studio (.SRT)"
                                    StudioTab.THUMBNAIL -> "Thumbnail Maker (HD)"
                                    StudioTab.MODELS -> "ONNX Model Hub & RAM"
                                },
                                selected = currentTab == tab
                            ) {
                                scope.launch { drawerState.close() }
                                selectTab(tab)
                            }
                        }

                        Spacer(Modifier.weight(1f))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.height(6.dp))

                        DrawerNavItem(
                            icon = Icons.Default.DarkMode,
                            label = "Theme: ${themeMode.label}",
                            selected = false
                        ) {
                            val next = when (themeMode) {
                                StudioThemeMode.AMOLED -> StudioThemeMode.DARK
                                StudioThemeMode.DARK -> StudioThemeMode.LIGHT
                                StudioThemeMode.LIGHT -> StudioThemeMode.AMOLED
                            }
                            themeMode = next
                            storage.themeMode = next
                        }
                    }
                }
            }
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background,
                            titleContentColor = MaterialTheme.colorScheme.onBackground
                        ),
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(Icons.Default.Menu, contentDescription = "Menu")
                            }
                        },
                        title = {
                            Column {
                                Text("Aura Studio", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                                Text(currentTab.label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    )
                },
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        StudioTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { selectTab(tab) },
                                icon = { Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(21.dp)) },
                                label = { Text(tab.label, fontSize = 10.sp) }
                            )
                        }
                    }
                }
            ) { padding ->
                Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                    AnimatedContent(
                        targetState = currentTab,
                        transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                        label = "StudioTabNav"
                    ) { tab ->
                        when (tab) {
                            StudioTab.IMAGE -> ImageStudioScreen(
                                storage = storage,
                                onSendCutoutToThumbnail = { bmp ->
                                    sharedCutout = bmp
                                    selectTab(StudioTab.THUMBNAIL)
                                },
                                onOpenModelHub = { selectTab(StudioTab.MODELS) }
                            )
                            StudioTab.VOICE -> VoiceStudioScreen(storage = storage)
                            StudioTab.SUBTITLES -> SubtitleStudioScreen(storage = storage)
                            StudioTab.THUMBNAIL -> ThumbnailStudioScreen(storage = storage, initialCutout = sharedCutout)
                            StudioTab.MODELS -> ModelHubScreen(storage = storage)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerNavItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(label, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
        }
    }
}
