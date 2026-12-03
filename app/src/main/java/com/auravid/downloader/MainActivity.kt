package com.auravid.downloader

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.auravid.downloader.core.security.UserSettings
import com.auravid.downloader.design.AuraVidTheme
import com.auravid.downloader.navigation.AuraMainScaffold

class MainActivity : ComponentActivity() {
    private val sharedUrlState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        extractSharedUrl(intent)
        val app = application as AuraApplication

        setContent {
            val settings by app.preferencesStore.settingsFlow.collectAsState(initial = UserSettings())
            AuraVidTheme(darkTheme = settings.darkTheme) {
                AuraMainScaffold(
                    app = app,
                    sharedUrl = sharedUrlState.value,
                    onSharedUrlConsumed = { sharedUrlState.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        extractSharedUrl(intent)
    }

    private fun extractSharedUrl(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val raw = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!raw.isNullOrBlank()) {
                val urlMatch = Regex("""https?://\S+""").find(raw)?.value ?: raw
                sharedUrlState.value = urlMatch
            }
        }
    }
}
