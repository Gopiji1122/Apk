package com.auravid.downloader.navigation

import android.net.Uri
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.auravid.downloader.AuraApplication
import com.auravid.downloader.feature.browser.BrowserScreen
import com.auravid.downloader.feature.downloads.DownloadsScreen
import com.auravid.downloader.feature.home.HomeScreen
import com.auravid.downloader.feature.library.LibraryScreen
import com.auravid.downloader.feature.player.PlayerScreen
import com.auravid.downloader.feature.settings.SettingsScreen
import com.auravid.downloader.feature.status.StatusSaverScreen

private data class BottomTab(val route: String, val label: String, val icon: ImageVector)

@Composable
fun AuraMainScaffold(
    app: AuraApplication,
    sharedUrl: String?,
    onSharedUrlConsumed: () -> Unit
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: "home"

    // 4-tab footer: Browser opens automatically from Home links or Google icon
    val tabs = listOf(
        BottomTab("home", "Home", Icons.Default.Home),
        BottomTab("downloads", "Downloads", Icons.Default.Download),
        BottomTab("library", "Library", Icons.Default.VideoLibrary),
        BottomTab("settings", "Settings", Icons.Default.Settings)
    )

    val showBottomBar = !currentRoute.startsWith("player") && !currentRoute.startsWith("browser")

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        val selected = currentRoute.substringBefore('?') == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    launchSingleTop = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(padding)
        ) {
            composable("home") {
                HomeScreen(
                    app = app,
                    initialSharedUrl = sharedUrl,
                    onSharedUrlConsumed = onSharedUrlConsumed,
                    onOpenBrowser = { url -> navController.navigate("browser?url=${Uri.encode(url)}") },
                    onOpenDownloads = { navController.navigate("downloads") },
                    onOpenStatusSaver = { navController.navigate("status") },
                    onOpenSettings = { navController.navigate("settings") }
                )
            }
            composable(
                route = "browser?url={url}",
                arguments = listOf(navArgument("url") { type = NavType.StringType; defaultValue = "" })
            ) { entry ->
                BrowserScreen(
                    app = app,
                    initialUrl = entry.arguments?.getString("url").orEmpty(),
                    onBackHome = { navController.popBackStack() },
                    onNavigateDownloads = { navController.navigate("downloads") }
                )
            }
            composable("downloads") {
                DownloadsScreen(
                    app = app,
                    onPlayUri = { uri, title ->
                        navController.navigate("player?uri=${Uri.encode(uri)}&title=${Uri.encode(title)}")
                    }
                )
            }
            composable("library") {
                LibraryScreen(
                    app = app,
                    onPlayUri = { uri, title ->
                        navController.navigate("player?uri=${Uri.encode(uri)}&title=${Uri.encode(title)}")
                    }
                )
            }
            composable("status") {
                StatusSaverScreen(
                    app = app,
                    onPlayUri = { uri, title ->
                        navController.navigate("player?uri=${Uri.encode(uri)}&title=${Uri.encode(title)}")
                    }
                )
            }
            composable(
                route = "player?uri={uri}&title={title}",
                arguments = listOf(
                    navArgument("uri") { type = NavType.StringType; defaultValue = "" },
                    navArgument("title") { type = NavType.StringType; defaultValue = "Media Player" }
                )
            ) { entry ->
                PlayerScreen(
                    mediaUri = entry.arguments?.getString("uri").orEmpty(),
                    title = entry.arguments?.getString("title").orEmpty(),
                    onBack = { navController.popBackStack() }
                )
            }
            composable("settings") {
                SettingsScreen(app = app)
            }
        }
    }
}
