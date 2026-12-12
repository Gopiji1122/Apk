package com.example.security

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.os.UserHandle
import android.util.Log
import com.example.GuardApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Monitors failed and successful lock-screen PIN / Pattern / Password unlock attempts locally.
 * Uses an independent failedPinCount counter compared strictly against pinAttemptThreshold.
 * Resets failed counters on onPasswordSucceeded().
 */
class GuardDeviceAdminReceiver : DeviceAdminReceiver() {

    private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onPasswordFailed(context: Context, intent: Intent, user: UserHandle) {
        super.onPasswordFailed(context, intent, user)
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                val app = context.applicationContext as? GuardApplication ?: return@launch
                val settings = app.preferences.getSettingsSnapshot()
                if (!settings.wtmpEnabled) return@launch

                val failedPinCount = app.preferences.incrementFailedPinAttempts()
                GuardRuntimeState.update {
                    it.copy(failedPinCount = failedPinCount)
                }

                Log.i(TAG, "Failed PIN attempt ($failedPinCount / ${settings.pinAttemptThreshold})")

                if (failedPinCount >= settings.pinAttemptThreshold) {
                    val triggerIntent = Intent(context, SecurityGuardService::class.java).apply {
                        action = SecurityGuardService.ACTION_CAPTURE_FAILED_PIN
                        putExtra(SecurityGuardService.EXTRA_FAILED_ATTEMPTS, failedPinCount)
                    }
                    runCatching {
                        context.startForegroundService(triggerIntent)
                    }.onFailure {
                        Log.e(TAG, "Could not start foreground service for failed PIN", it)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling onPasswordFailed", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onPasswordSucceeded(context: Context, intent: Intent, user: UserHandle) {
        super.onPasswordSucceeded(context, intent, user)
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                val app = context.applicationContext as? GuardApplication ?: return@launch
                app.preferences.resetAllFailedAttempts()
                GuardRuntimeState.update {
                    it.copy(failedPinCount = 0, failedFingerprintCount = 0)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling onPasswordSucceeded", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "GuardDeviceAdmin"
    }
}
