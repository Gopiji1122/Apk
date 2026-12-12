package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GuardApplication
import com.example.data.GuardSettings
import com.example.data.PickupSensitivity
import com.example.data.SecurityReportEntity
import com.example.security.BiometricDebugLogStore
import com.example.security.GuardRuntimeSnapshot
import com.example.security.GuardRuntimeState
import com.example.security.PermissionChecklistState
import com.example.security.PermissionHelper
import com.example.security.SecurityGuardService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GuardUiState(
    val settings: GuardSettings = GuardSettings(),
    val runtime: GuardRuntimeSnapshot = GuardRuntimeSnapshot(),
    val reports: List<SecurityReportEntity> = emptyList(),
    val permissions: PermissionChecklistState = PermissionChecklistState()
)

class GuardViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as GuardApplication
    private val preferences = app.preferences
    private val repository = app.repository

    private val _permissions = MutableStateFlow(PermissionHelper.checkAll(application))

    val biometricDebugLogs: StateFlow<List<String>> = BiometricDebugLogStore.logsFlow

    init {
        BiometricDebugLogStore.refresh(app)
    }

    val uiState: StateFlow<GuardUiState> = combine(
        preferences.settingsFlow,
        GuardRuntimeState.state,
        repository.allReports,
        _permissions
    ) { settings, runtime, reports, permissions ->
        GuardUiState(
            settings = settings,
            runtime = runtime,
            reports = reports,
            permissions = permissions
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = GuardUiState(permissions = _permissions.value)
    )

    fun refreshPermissions() {
        _permissions.value = PermissionHelper.checkAll(app)
        BiometricDebugLogStore.refresh(app)
    }

    fun refreshBiometricDebugLogs() {
        BiometricDebugLogStore.refresh(app)
    }

    fun clearBiometricDebugLogs() {
        BiometricDebugLogStore.clear(app)
    }

    // ---- 4 Independent Module Toggles ----

    fun toggleWtmp(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setWtmpEnabled(enabled)
            syncServiceAfterToggle()
        }
    }

    fun togglePickup(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setPickupEnabled(enabled)
            syncServiceAfterToggle()
        }
    }

    fun toggleCharger(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setChargerEnabled(enabled)
            syncServiceAfterToggle()
        }
    }

    fun togglePocket(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setPocketEnabled(enabled)
            syncServiceAfterToggle()
        }
    }

    private suspend fun syncServiceAfterToggle() {
        val latest = preferences.getSettingsSnapshot()
        SecurityGuardService.syncWithService(app, latest.anyModuleEnabled)
    }

    fun disarmActiveAlarm() {
        SecurityGuardService.sendDisarm(app)
    }

    // ---- Intruder Capture (WTMP) Triggers ----

    fun setPinAttemptThreshold(threshold: Int) {
        viewModelScope.launch { preferences.setPinAttemptThreshold(threshold) }
    }

    fun setFingerprintAttemptThreshold(threshold: Int) {
        viewModelScope.launch { preferences.setFingerprintAttemptThreshold(threshold) }
    }

    fun setWtmpCaptureOnUnlock(enabled: Boolean) {
        viewModelScope.launch { preferences.setWtmpCaptureOnUnlock(enabled) }
    }

    fun setCaptureEveryNthUnlock(nth: Int) {
        viewModelScope.launch { preferences.setCaptureEveryNthUnlock(nth) }
    }

    // ---- In-App Biometric Gate Tracking ----

    fun onBiometricGateFailure() {
        viewModelScope.launch {
            val settings = preferences.getSettingsSnapshot()
            if (settings.wtmpEnabled) {
                SecurityGuardService.recordFingerprintFailure(app, "App lock biometric")
            }
        }
    }

    fun onBiometricGateSuccess() {
        viewModelScope.launch {
            preferences.resetFailedFingerprintAttempts()
            GuardRuntimeState.update { it.copy(failedFingerprintCount = 0) }
        }
    }

    // ---- Alarm Options ----

    fun setArmingCountdownSeconds(seconds: Int) {
        viewModelScope.launch { preferences.setArmingCountdownSeconds(seconds) }
    }

    fun setPickupSensitivity(sensitivity: PickupSensitivity) {
        viewModelScope.launch { preferences.setPickupSensitivity(sensitivity) }
    }

    fun setSelfieOnAlarm(enabled: Boolean) {
        viewModelScope.launch { preferences.setSelfieOnAlarm(enabled) }
    }

    fun setTorchFlashOnAlarm(enabled: Boolean) {
        viewModelScope.launch { preferences.setTorchFlashOnAlarm(enabled) }
    }

    // ---- General App Settings ----

    fun setGracePeriodSeconds(seconds: Int) {
        viewModelScope.launch { preferences.setGracePeriodSeconds(seconds) }
    }

    fun setBiometricLockEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setBiometricLockEnabled(enabled) }
    }

    fun setDiscreetNotification(enabled: Boolean) {
        viewModelScope.launch { preferences.setDiscreetNotification(enabled) }
    }

    fun setAutoCleanupLimit(limit: Int) {
        viewModelScope.launch {
            preferences.setAutoCleanupLimit(limit)
            repository.pruneBeyondLimit(limit)
        }
    }

    // ---- Reports ----

    fun deleteReport(id: Long) {
        viewModelScope.launch { repository.deleteReport(id) }
    }

    fun clearAllReports() {
        viewModelScope.launch { repository.clearAllReports() }
    }

    fun deactivateDeviceAdminAndUninstall() {
        viewModelScope.launch {
            preferences.setWtmpEnabled(false)
            preferences.setPickupEnabled(false)
            preferences.setChargerEnabled(false)
            preferences.setPocketEnabled(false)
            SecurityGuardService.syncWithService(app, false)
            PermissionHelper.deactivateDeviceAdminAndUninstall(app)
            refreshPermissions()
        }
    }
}
