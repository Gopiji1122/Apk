package com.example.data

enum class SecurityEventType(val code: String, val badgeLabel: String) {
    FAILED_PIN("FAILED_PIN", "Wrong PIN"),
    FAILED_FINGERPRINT("FAILED_FINGERPRINT", "Fingerprint"),
    UNLOCKED("UNLOCKED", "Unlocked"),
    PICKUP("PICKUP", "Pickup"),
    CHARGER("CHARGER", "Charger"),
    POCKET("POCKET", "Pocket");

    val isAlarmEvent: Boolean
        get() = this == PICKUP || this == CHARGER || this == POCKET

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

    // Intruder Selfie (WTMP) independent attempt thresholds & unlock options
    val pinAttemptThreshold: Int = 2,
    val fingerprintAttemptThreshold: Int = 3,
    val wtmpCaptureOnUnlock: Boolean = false,
    val captureEveryNthUnlock: Int = 1,

    // Alarm & sensor options
    val armingCountdownSeconds: Int = 5,
    val pickupSensitivity: PickupSensitivity = PickupSensitivity.MEDIUM,
    val gracePeriodSeconds: Int = 2,
    val selfieOnAlarm: Boolean = true,
    val torchFlashOnAlarm: Boolean = true,

    // General app settings
    val biometricLockEnabled: Boolean = false,
    val autoCleanupLimit: Int = 50,
    val discreetNotification: Boolean = false
) {
    val activeModuleCount: Int
        get() = listOf(wtmpEnabled, pickupEnabled, chargerEnabled, pocketEnabled).count { it }

    val activeAlarmCount: Int
        get() = listOf(pickupEnabled, chargerEnabled, pocketEnabled).count { it }

    val anyModuleEnabled: Boolean
        get() = wtmpEnabled || pickupEnabled || chargerEnabled || pocketEnabled

    val requiresWakeLock: Boolean
        get() = pickupEnabled || pocketEnabled
}
