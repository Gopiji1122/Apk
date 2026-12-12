package com.example.security

import com.example.data.SecurityEventType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class AlarmState {
    IDLE,
    GRACE_PERIOD,
    RINGING
}

enum class ModulePhase(val label: String) {
    OFF("STANDBY"),
    COUNTDOWN("ARMING"),
    CALIBRATING("CALIBRATING"),
    WAITING_FOR_POCKET("PLACE IN POCKET"),
    ARMED("ARMED"),
    TRIGGERED("TRIGGERED")
}

data class GuardRuntimeSnapshot(
    val isServiceRunning: Boolean = false,
    val alarmState: AlarmState = AlarmState.IDLE,
    val alarmTriggerType: SecurityEventType? = null,
    val graceSecondsRemaining: Int = 0,
    val wtmpPhase: ModulePhase = ModulePhase.OFF,
    val pickupPhase: ModulePhase = ModulePhase.OFF,
    val pickupCountdownSeconds: Int = 0,
    val chargerPhase: ModulePhase = ModulePhase.OFF,
    val pocketPhase: ModulePhase = ModulePhase.OFF,
    val pocketCountdownSeconds: Int = 0,
    val isPowerConnected: Boolean = false,
    val wakeLockHeld: Boolean = false,
    val failedPinCount: Int = 0,
    val failedFingerprintCount: Int = 0
)

object GuardRuntimeState {
    private val _state = MutableStateFlow(GuardRuntimeSnapshot())
    val state: StateFlow<GuardRuntimeSnapshot> = _state.asStateFlow()

    fun update(transform: (GuardRuntimeSnapshot) -> GuardRuntimeSnapshot) {
        _state.update(transform)
    }

    fun resetAll() {
        _state.value = GuardRuntimeSnapshot()
    }
}
