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

        val WTMP_CAPTURE_ON_UNLOCK = booleanPreferencesKey("wtmp_capture_on_unlock")
        val WRONG_ATTEMPT_THRESHOLD = intPreferencesKey("wrong_attempt_threshold")
        val ARMING_COUNTDOWN_SECONDS = intPreferencesKey("arming_countdown_seconds")
        val PICKUP_SENSITIVITY = stringPreferencesKey("pickup_sensitivity")
        val GRACE_PERIOD_SECONDS = intPreferencesKey("grace_period_seconds")
        val SELFIE_ON_ALARM = booleanPreferencesKey("selfie_on_alarm")
        val TORCH_FLASH_ON_ALARM = booleanPreferencesKey("torch_flash_on_alarm")
        val BIOMETRIC_LOCK_ENABLED = booleanPreferencesKey("biometric_lock_enabled")
        val AUTO_CLEANUP_LIMIT = intPreferencesKey("auto_cleanup_limit")
        val CONSECUTIVE_FAILED_ATTEMPTS = intPreferencesKey("consecutive_failed_attempts")
    }

    val settingsFlow: Flow<GuardSettings> = context.guardDataStore.data.map { prefs ->
        GuardSettings(
            wtmpEnabled = prefs[Keys.WTMP_ENABLED] ?: false,
            pickupEnabled = prefs[Keys.PICKUP_ENABLED] ?: false,
            chargerEnabled = prefs[Keys.CHARGER_ENABLED] ?: false,
            pocketEnabled = prefs[Keys.POCKET_ENABLED] ?: false,
            wtmpCaptureOnUnlock = prefs[Keys.WTMP_CAPTURE_ON_UNLOCK] ?: false,
            wrongAttemptThreshold = prefs[Keys.WRONG_ATTEMPT_THRESHOLD] ?: 1,
            armingCountdownSeconds = prefs[Keys.ARMING_COUNTDOWN_SECONDS] ?: 5,
            pickupSensitivity = PickupSensitivity.fromCode(
                prefs[Keys.PICKUP_SENSITIVITY] ?: PickupSensitivity.MEDIUM.code
            ),
            gracePeriodSeconds = prefs[Keys.GRACE_PERIOD_SECONDS] ?: 2,
            selfieOnAlarm = prefs[Keys.SELFIE_ON_ALARM] ?: true,
            torchFlashOnAlarm = prefs[Keys.TORCH_FLASH_ON_ALARM] ?: true,
            biometricLockEnabled = prefs[Keys.BIOMETRIC_LOCK_ENABLED] ?: false,
            autoCleanupLimit = prefs[Keys.AUTO_CLEANUP_LIMIT] ?: 50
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

    suspend fun setWtmpCaptureOnUnlock(enabled: Boolean) {
        context.guardDataStore.edit { it[Keys.WTMP_CAPTURE_ON_UNLOCK] = enabled }
    }

    suspend fun setWrongAttemptThreshold(threshold: Int) {
        context.guardDataStore.edit { it[Keys.WRONG_ATTEMPT_THRESHOLD] = threshold }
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

    suspend fun incrementFailedAttempts(): Int {
        var newCount = 0
        context.guardDataStore.edit { prefs ->
            val current = prefs[Keys.CONSECUTIVE_FAILED_ATTEMPTS] ?: 0
            newCount = current + 1
            prefs[Keys.CONSECUTIVE_FAILED_ATTEMPTS] = newCount
        }
        return newCount
    }

    suspend fun resetFailedAttempts() {
        context.guardDataStore.edit { it[Keys.CONSECUTIVE_FAILED_ATTEMPTS] = 0 }
    }
}
