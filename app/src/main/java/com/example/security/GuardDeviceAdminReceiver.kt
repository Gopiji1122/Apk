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
 * Monitors failed and successful device lock-screen authentication attempts locally.
 * Increments consecutive failure count on onPasswordFailed and resets on onPasswordSucceeded.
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

                val consecutiveCount = app.preferences.incrementFailedAttempts()
                GuardRuntimeState.update {
                    it.copy(consecutiveFailedAttempts = consecutiveCount)
                }

                Log.i(TAG, "Failed unlock detected ($consecutiveCount / ${settings.wrongAttemptThreshold})")

                if (consecutiveCount >= settings.wrongAttemptThreshold) {
                    val triggerIntent = Intent(context, SecurityGuardService::class.java).apply {
                        action = SecurityGuardService.ACTION_CAPTURE_FAILED_UNLOCK
                        putExtra(SecurityGuardService.EXTRA_FAILED_ATTEMPTS, consecutiveCount)
                    }
                    context.startForegroundService(triggerIntent)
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
                app.preferences.resetFailedAttempts()
                GuardRuntimeState.update { it.copy(consecutiveFailedAttempts = 0) }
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
