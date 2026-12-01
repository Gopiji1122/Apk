package com.mediavault.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.mediavault.app.browser.MediaSniffer
import com.mediavault.app.ui.MainAppScaffold
import com.mediavault.app.ui.theme.MediaVaultTheme

class MainActivity : ComponentActivity() {

    private var sharedUrlState by mutableStateOf<String?>(null)
    private var darkThemeState by mutableStateOf(true)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* Permissions handled gracefully */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("mediavault_ui", MODE_PRIVATE)
        darkThemeState = prefs.getBoolean("dark_theme", true)

        handleIncomingIntent(intent)
        requestNecessaryPermissions()

        setContent {
            MediaVaultTheme(darkTheme = darkThemeState) {
                MainAppScaffold(
                    incomingSharedUrl = sharedUrlState,
                    onConsumeSharedUrl = { sharedUrlState = null },
                    darkTheme = darkThemeState,
                    onToggleDarkTheme = { enabled ->
                        darkThemeState = enabled
                        prefs.edit().putBoolean("dark_theme", enabled).apply()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            val extracted = MediaSniffer.extractFirstUrl(sharedText)
            if (!extracted.isNullOrBlank()) {
                sharedUrlState = extracted
            }
        }
    }

    private fun requestNecessaryPermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed += Manifest.permission.POST_NOTIFICATIONS
            }
        } else if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                needed += Manifest.permission.WRITE_EXTERNAL_STORAGE
            }
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }
}
