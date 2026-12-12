package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.guardDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "guard_wtmp_prefs"
)

class GuardPreferences(private val context: Context) {

    private object Keys {
        val WTMP_ENABLED = booleanPreferencesKey("wtmp_enabled")
        val PICKUP_ENABLED = booleanPreferencesKey("pickup_enabled")
        val CHARGER_ENABLED = booleanPreferencesKey("charger_enabled")
        val POCKET_ENABLED = booleanPreferencesKey("pocket_enabled")

        val PIN_ATTEMPT_THRESHOLD = intPreferencesKey("pin_attempt_threshold")
        val FINGERPRINT_ATTEMPT_THRESHOLD = intPreferencesKey("fingerprint_attempt_threshold")
        val WTMP_CAPTURE_ON_UNLOCK = booleanPreferencesKey("wtmp_capture_on_unlock")
        val CAPTURE_EVERY_NTH_UNLOCK = intPreferencesKey("capture_every_nth_unlock")

        val ARMING_COUNTDOWN_SECONDS = intPreferencesKey("arming_countdown_seconds")
        val PICKUP_SENSITIVITY = stringPreferencesKey("pickup_sensitivity")
        val GRACE_PERIOD_SECONDS = intPreferencesKey("grace_period_seconds")
        val SELFIE_ON_ALARM = booleanPreferencesKey("selfie_on_alarm")
        val TORCH_FLASH_ON_ALARM = booleanPreferencesKey("torch_flash_on_alarm")

        val BIOMETRIC_LOCK_ENABLED = booleanPreferencesKey("biometric_lock_enabled")
        val AUTO_CLEANUP_LIMIT = intPreferencesKey("auto_cleanup_limit")
        val DISCREET_NOTIFICATION = booleanPreferencesKey("discreet_notification")

        // Separate attempt counters & unlock cadence counter
        val FAILED_PIN_COUNT = intPreferencesKey("failed_pin_count")
        val FAILED_FINGERPRINT_COUNT = intPreferencesKey("failed_fingerprint_count")
        val SUCCESSFUL_UNLOCK_COUNT = intPreferencesKey("successful_unlock_count")
    }

    val settingsFlow: Flow<GuardSettings> = context.guardDataStore.data.map { prefs ->
        GuardSettings(
            wtmpEnabled = prefs[Keys.WTMP_ENABLED] ?: false,
            pickupEnabled = prefs[Keys.PICKUP_ENABLED] ?: false,
            chargerEnabled = prefs[Keys.CHARGER_ENABLED] ?: false,
            pocketEnabled = prefs[Keys.POCKET_ENABLED] ?: false,
            pinAttemptThreshold = (prefs[Keys.PIN_ATTEMPT_THRESHOLD] ?: 2).coerceIn(1, 5),
            fingerprintAttemptThreshold = (prefs[Keys.FINGERPRINT_ATTEMPT_THRESHOLD] ?: 3).coerceIn(1, 5),
            wtmpCaptureOnUnlock = prefs[Keys.WTMP_CAPTURE_ON_UNLOCK] ?: false,
            captureEveryNthUnlock = (prefs[Keys.CAPTURE_EVERY_NTH_UNLOCK] ?: 1).coerceAtLeast(1),
            armingCountdownSeconds = prefs[Keys.ARMING_COUNTDOWN_SECONDS] ?: 5,
            pickupSensitivity = PickupSensitivity.fromCode(
                prefs[Keys.PICKUP_SENSITIVITY] ?: PickupSensitivity.MEDIUM.code
            ),
            gracePeriodSeconds = prefs[Keys.GRACE_PERIOD_SECONDS] ?: 2,
            selfieOnAlarm = prefs[Keys.SELFIE_ON_ALARM] ?: true,
            torchFlashOnAlarm = prefs[Keys.TORCH_FLASH_ON_ALARM] ?: true,
            biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK_ENABLED] ?: false,
            autoCleanupLimit = prefs[Keys.AUTO_CLEANUP_LIMIT] ?: 50,
            discreetNotification = prefs[Keys.DISCREET_NOTIFICATION] ?: false
        )
    }

    suspend fun getSettingsSnapshot(): GuardSettings = settingsFlow.first()

    suspend fun setWtmpEnabled(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.WTMP_ENABLED] = enabled }
    }

    suspend fun setPickupEnabled(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.PICKUP_ENABLED] = enabled }
    }

    suspend fun setChargerEnabled(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.CHARGER_ENABLED] = enabled }
    }

    suspend fun setPocketEnabled(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.POCKET_ENABLED] = enabled }
    }

    suspend fun setPinAttemptThreshold(threshold: Int) {
        context.guardDataStore.edit { it[Keys.PIN_ATTEMPT_THRESHOLD] = threshold.coerceIn(1, 5) }
    }

    suspend fun setFingerprintAttemptThreshold(threshold: Int) {
        context.guardDataStore.edit {
            it[Keys.FINGERPRINT_ATTEMPT_THRESHOLD] = threshold.coerceIn(1, 5)
        }
    }

    suspend fun setWtmpCaptureOnUnlock(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.WTMP_CAPTURE_ON_UNLOCK] = enabled }
    }

    suspend fun setCaptureEveryNthUnlock(nth: Int) {
        context.guardDataStore.edit { it[Keys.CAPTURE_EVERY_NTH_UNLOCK] = nth.coerceAtLeast(1) }
    }

    suspend fun setArmingCountdownSeconds(seconds: Int) {
        context.guardDataStore.edit { it[Keys.ARMING_COUNTDOWN_SECONDS] = seconds }
    }

    suspend fun setPickupSensitivity(sensitivity: PickupSensitivity) {
        context.guardDataStore.edit { it[Keys.PICKUP_SENSITIVITY] = sensitivity.code }
    }

    suspend fun setGracePeriodSeconds(seconds: Int) {
        context.guardDataStore.edit { it[Keys.GRACE_PERIOD_SECONDS] = seconds }
    }

    suspend fun setSelfieOnAlarm(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.SELFIE_ON_ALARM] = enabled }
    }

    suspend fun setTorchFlashOnAlarm(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.TORCH_FLASH_ON_ALARM] = enabled }
    }

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.BIOMETRIC_LOCK_ENABLED] = enabled }
    }

    suspend fun setAutoCleanupLimit(limit: Int) {
        context.guardDataStore.edit { it[Keys.AUTO_CLEANUP_LIMIT] = limit }
    }

    suspend fun setDiscreetNotification(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.DISCREET_NOTIFICATION] = enabled }
    }

    // ---- Independent PIN & Fingerprint Attempt Counters ----

    suspend fun incrementFailedPinAttempts(): Int {
        var newCount = 0
        context.guardDataStore.edit { prefs ->
            newCount = (prefs[Keys.FAILED_PIN_COUNT] ?: 0) + 1
            prefs[Keys.FAILED_PIN_COUNT] = newCount
        }
        return newCount
    }

    suspend fun resetFailedPinAttempts() {
        context.guardDataStore.edit { it[Keys.FAILED_PIN_COUNT] = 0 }
    }

    suspend fun incrementFailedFingerprintAttempts(): Int {
        var newCount = 0
        context.guardDataStore.edit { prefs ->
            newCount = (prefs[Keys.FAILED_FINGERPRINT_COUNT] ?: 0) + 1
            prefs[Keys.FAILED_FINGERPRINT_COUNT] = newCount
        }
        return newCount
    }

    suspend fun resetFailedFingerprintAttempts() {
        context.guardDataStore.edit { it[Keys.FAILED_FINGERPRINT_COUNT] = 0 }
    }

    suspend fun resetAllFailedAttempts() {
        context.guardDataStore.edit { prefs ->
            prefs[Keys.FAILED_PIN_COUNT] = 0
            prefs[Keys.FAILED_FINGERPRINT_COUNT] = 0
        }
    }

    /**
     * Increments the successful unlock counter and returns the new count.
     */
    suspend fun incrementSuccessfulUnlockCount(): Int {
        var count = 0
        context.guardDataStore.edit { prefs ->
            count = (prefs[Keys.SUCCESSFUL_UNLOCK_COUNT] ?: 0) + 1
            prefs[Keys.SUCCESSFUL_UNLOCK_COUNT] = count
        }
        return count
    }
}
