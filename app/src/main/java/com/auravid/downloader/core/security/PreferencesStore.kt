package com.auravid.downloader.core.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.auraDataStore: DataStore<Preferences> by preferencesDataStore(name = "aura_vid_prefs")

data class UserSettings(
    val darkTheme: Boolean = true,
    val wifiOnlyDownloads: Boolean = false,
    val pauseOnLowBattery: Boolean = true,
    val maxConcurrentDownloads: Int = 2,
    val adaptiveAudioBatch: Boolean = true,
    val segmentCount: Int = 1,
    val allowHttpWithWarning: Boolean = false,
    val youtubeDataApiKey: String = "",
    val customDownloadTreeUri: String? = null,
    val statusFolderTreeUri: String? = null
)

class PreferencesStore(private val context: Context) {
    private object Keys {
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only_downloads")
        val LOW_BATTERY_PAUSE = booleanPreferencesKey("low_battery_pause")
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent_downloads")
        val ADAPTIVE_AUDIO = booleanPreferencesKey("adaptive_audio_batch")
        val SEGMENT_COUNT = intPreferencesKey("segment_count")
        val ALLOW_HTTP = booleanPreferencesKey("allow_http_warning")
        val YT_API_KEY = stringPreferencesKey("youtube_data_api_key")
        val DOWNLOAD_TREE_URI = stringPreferencesKey("custom_download_tree_uri")
        val STATUS_TREE_URI = stringPreferencesKey("status_folder_tree_uri")
    }

    val settingsFlow: Flow<UserSettings> = context.auraDataStore.data.map { prefs ->
        UserSettings(
            darkTheme = prefs[Keys.DARK_THEME] ?: true,
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY] ?: false,
            pauseOnLowBattery = prefs[Keys.LOW_BATTERY_PAUSE] ?: true,
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT] ?: 2).coerceIn(1, 4),
            adaptiveAudioBatch = prefs[Keys.ADAPTIVE_AUDIO] ?: true,
            segmentCount = (prefs[Keys.SEGMENT_COUNT] ?: 1).coerceIn(1, 4),
            allowHttpWithWarning = prefs[Keys.ALLOW_HTTP] ?: false,
            youtubeDataApiKey = prefs[Keys.YT_API_KEY] ?: "",
            customDownloadTreeUri = prefs[Keys.DOWNLOAD_TREE_URI],
            statusFolderTreeUri = prefs[Keys.STATUS_TREE_URI]
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) { context.auraDataStore.edit { it[Keys.DARK_THEME] = enabled } }
    suspend fun setWifiOnly(enabled: Boolean) { context.auraDataStore.edit { it[Keys.WIFI_ONLY] = enabled } }
    suspend fun setLowBatteryPause(enabled: Boolean) { context.auraDataStore.edit { it[Keys.LOW_BATTERY_PAUSE] = enabled } }
    suspend fun setAdaptiveAudioBatch(enabled: Boolean) { context.auraDataStore.edit { it[Keys.ADAPTIVE_AUDIO] = enabled } }
    suspend fun setMaxConcurrent(count: Int) { context.auraDataStore.edit { it[Keys.MAX_CONCURRENT] = count.coerceIn(1, 4) } }
    suspend fun setSegmentCount(count: Int) { context.auraDataStore.edit { it[Keys.SEGMENT_COUNT] = count.coerceIn(1, 4) } }
    suspend fun setAllowHttp(enabled: Boolean) { context.auraDataStore.edit { it[Keys.ALLOW_HTTP] = enabled } }
    suspend fun setYoutubeApiKey(apiKey: String) { context.auraDataStore.edit { it[Keys.YT_API_KEY] = apiKey.trim() } }
    suspend fun setStatusFolderTreeUri(uri: String?) {
        context.auraDataStore.edit {
            if (uri == null) it.remove(Keys.STATUS_TREE_URI) else it[Keys.STATUS_TREE_URI] = uri
        }
    }
    suspend fun setCustomDownloadTreeUri(uri: String?) {
        context.auraDataStore.edit {
            if (uri == null) it.remove(Keys.DOWNLOAD_TREE_URI) else it[Keys.DOWNLOAD_TREE_URI] = uri
        }
    }
}
