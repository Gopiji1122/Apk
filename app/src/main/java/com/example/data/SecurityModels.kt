package com.example.data

enum class SecurityEventType(val code: String, val badgeLabel: String) {
    FAILED_PIN("FAILED_PIN", "Failed PIN"),
    UNLOCKED("UNLOCKED", "Unlocked"),
    PICKUP("PICKUP", "Pickup"),
    CHARGER("CHARGER", "Charger"),
    POCKET("POCKET", "Pocket");

    companion object {
        fun fromCode(code: String): SecurityEventType =
            entries.firstOrNull { it.code == code } ?: FAILED_PIN
    }
}

enum class PickupSensitivity(
    val code: String,
    val label: String,
    val tiltThresholdDegrees: Float,
    val linearAccelThresholdMps2: Float
) {
    LOW(
        code = "LOW",
        label = "Low",
        tiltThresholdDegrees = 25f,
        linearAccelThresholdMps2 = 3.2f
    ),
    MEDIUM(
        code = "MEDIUM",
        label = "Med",
        tiltThresholdDegrees = 15f,
        linearAccelThresholdMps2 = 2.1f
    ),
    HIGH(
        code = "HIGH",
        label = "High",
        tiltThresholdDegrees = 8f,
        linearAccelThresholdMps2 = 1.4f
    );

    companion object {
        fun fromCode(code: String): PickupSensitivity =
            entries.firstOrNull { it.code == code } ?: MEDIUM
    }
}

data class GuardSettings(
    // 4 independent security module toggles
    val wtmpEnabled: Boolean = false,
    val pickupEnabled: Boolean = false,
    val chargerEnabled: Boolean = false,
    val pocketEnabled: Boolean = false,

    // WTMP options
    val wtmpCaptureOnUnlock: Boolean = false,
    val wrongAttemptThreshold: Int = 1,

    // Alarm & sensor options
    val armingCountdownSeconds: Int = 5,
    val pickupSensitivity: PickupSensitivity = PickupSensitivity.MEDIUM,
    val gracePeriodSeconds: Int = 2,
    val selfieOnAlarm: Boolean = true,
    val torchFlashOnAlarm: Boolean = true,

    // Privacy & vault options
    val biometricLockEnabled: Boolean = false,
    val autoCleanupLimit: Int = 50
) {
    val activeModuleCount: Int
        get() = listOf(wtmpEnabled, pickupEnabled, chargerEnabled, pocketEnabled).count { it }

    val anyModuleEnabled: Boolean
        get() = wtmpEnabled || pickupEnabled || chargerEnabled || pocketEnabled

    val requiresWakeLock: Boolean
        get() = pickupEnabled || pocketEnabled
}
