package com.auravid.downloader.feature.settings

import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.auravid.downloader.AuraApplication
import com.auravid.downloader.core.security.UserSettings
import com.auravid.downloader.design.InfoBanner
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(app: AuraApplication) {
    val scope = rememberCoroutineScope()
    val settings by app.preferencesStore.settingsFlow.collectAsState(initial = UserSettings())
    var apiKeyDraft by remember(settings.youtubeDataApiKey) { mutableStateOf(settings.youtubeDataApiKey) }
    var statusText by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        SettingSwitchRow(
            title = "Dark Theme",
            subtitle = "Use neutral dark palette across Aura Vid Downloader",
            checked = settings.darkTheme,
            onCheckedChange = { scope.launch { app.preferencesStore.setDarkTheme(it) } }
        )

        SettingSwitchRow(
            title = "Adaptive Multi-Audio Concurrency",
            subtitle = "Automatically download up to 6 audio files together based on Wi-Fi speed and CPU cores",
            checked = settings.adaptiveAudioBatch,
            onCheckedChange = { scope.launch { app.preferencesStore.setAdaptiveAudioBatch(it) } }
        )

        SettingSwitchRow(
            title = "Wi-Fi Only Downloads",
            subtitle = "Pause automatic queue scheduling on cellular data",
            checked = settings.wifiOnlyDownloads,
            onCheckedChange = { scope.launch { app.preferencesStore.setWifiOnly(it) } }
        )

        SettingSwitchRow(
            title = "Pause on Low Battery",
            subtitle = "Hold active downloads below 15% battery",
            checked = settings.pauseOnLowBattery,
            onCheckedChange = { scope.launch { app.preferencesStore.setLowBatteryPause(it) } }
        )

        Column {
            Text("Base Simultaneous Video Downloads: ${settings.maxConcurrentDownloads}", fontWeight = FontWeight.Medium)
            Slider(
                value = settings.maxConcurrentDownloads.toFloat(),
                onValueChange = { scope.launch { app.preferencesStore.setMaxConcurrent(it.toInt()) } },
                valueRange = 1f..4f,
                steps = 2
            )
        }

        Column {
            Text("Parallel Download Segments (Fast Mode): ${settings.segmentCount}x", fontWeight = FontWeight.Medium)
            Slider(
                value = settings.segmentCount.toFloat(),
                onValueChange = { scope.launch { app.preferencesStore.setSegmentCount(it.toInt()) } },
                valueRange = 1f..4f,
                steps = 2
            )
        }

        OutlinedTextField(
            value = apiKeyDraft,
            onValueChange = { apiKeyDraft = it },
            label = { Text("YouTube Data API v3 Key (Metadata & Credits)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = {
            scope.launch {
                app.preferencesStore.setYoutubeApiKey(apiKeyDraft)
                statusText = "Saved YouTube Data API key locally."
            }
        }) {
            Text("Save API Key")
        }

        OutlinedButton(
            onClick = {
                scope.launch {
                    app.database.browserDao().clearHistory()
                    CookieManager.getInstance().removeAllCookies(null)
                    WebStorage.getInstance().deleteAllData()
                    statusText = "Cleared browsing history, cookies, and web storage."
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Clear Browsing Data")
        }

        statusText?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }

        InfoBanner(
            title = "Privacy & Storage Guarantee",
            body = "No account, no analytics, no ads, and no cloud uploads. Completed files saved via MediaStore/SAF remain independent of app data."
        )
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
