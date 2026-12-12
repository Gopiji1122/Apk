package com.example.security

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent

/**
 * Optional, 100% offline AccessibilityService scoped exclusively to com.android.systemui.
 * Active only while the device lock screen (Keyguard) is locked. Detects standard Android
 * lock-screen biometric failure announcements/text so failed fingerprint attempts are counted
 * independently from PIN/password attempts without violating Android 13/14+ background rules.
 */
class FingerprintAccessibilityService : AccessibilityService() {

    private var lastReportedElapsedMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        // Only inspect SystemUI status events while device is locked
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return
        if (!keyguard.isKeyguardLocked) return

        val combinedText = buildString {
            event.text?.forEach { append(it).append(' ') }
            event.contentDescription?.let { append(it) }
        }.trim().lowercase()

        if (combinedText.isEmpty()) return

        val isBiometricFailure = BIOMETRIC_FAILURE_MARKERS.any { marker ->
            combinedText.contains(marker)
        }
        if (!isBiometricFailure) return

        // Debounce repeated accessibility tree updates for the same rejected scan
        val nowElapsed = SystemClock.elapsedRealtime()
        if (nowElapsed - lastReportedElapsedMs < FAILURE_DEBOUNCE_MS) return
        lastReportedElapsedMs = nowElapsed

        Log.i(TAG, "Lock-screen biometric failure detected via SystemUI notice")

        // Dispatch safely to SecurityGuardService (already running in foreground when Intruder Guard is armed)
        runCatching {
            val intent = Intent(this, SecurityGuardService::class.java).apply {
                action = SecurityGuardService.ACTION_RECORD_FINGERPRINT_FAILURE
                putExtra(SecurityGuardService.EXTRA_FAILURE_SOURCE, "Lock screen biometric")
            }
            if (GuardRuntimeState.state.value.isServiceRunning) {
                startService(intent)
            } else {
                startForegroundService(intent)
            }
        }.onFailure {
            Log.w(TAG, "Unable to forward lock-screen biometric failure to service", it)
        }
    }

    override fun onInterrupt() = Unit

    companion object {
        private const val TAG = "FingerprintAccService"
        private const val FAILURE_DEBOUNCE_MS = 950L

        private val BIOMETRIC_FAILURE_MARKERS = listOf(
            "fingerprint not recognized",
            "not recognized",
            "didn't recognize",
            "couldn't verify",
            "no match",
            "biometric not recognized",
            "face not recognized",
            "try again",
            "too many attempts"
        )
    }
}
