package com.example.security

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.GuardApplication
import com.example.MainActivity
import com.example.R
import com.example.data.GuardSettings
import com.example.data.SecurityEventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.acos
import kotlin.math.sqrt

/**
 * Unified Foreground Service (foregroundServiceType="camera") dynamically managing
 * only the listeners, sensors, receivers, and WakeLock needed for currently enabled modules.
 * Supports independent PIN and Fingerprint attempt thresholds, immediate biometric lockout capture,
 * Nth-unlock capture cadence, discreet notifications, and immediate stopSelf() when all 4 modules are OFF.
 */
class SecurityGuardService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private lateinit var app: GuardApplication
    private lateinit var sensorManager: SensorManager
    private lateinit var powerManager: PowerManager
    private lateinit var alarmController: AlarmController

    private var currentSettings: GuardSettings = GuardSettings()
    private var wakeLock: PowerManager.WakeLock? = null

    // Module 1: WTMP state
    private var wtmpReceiverRegistered = false
    private var unlockSessionStartMs: Long? = null
    private var unlockSessionReportId: Long? = null

    // Always-registered unlock receiver while any module is armed (for instant disarm + counter reset)
    private var disarmReceiverRegistered = false

    // Module 2: Stationary Pickup state
    private var pickupCountdownJob: Job? = null
    private var pickupSensorsRegistered = false
    private var pickupCalibrationSamples = mutableListOf<FloatArray>()
    private var pickupCalibrationStartMs = 0L
    private var baselineGravityUnit: FloatArray? = null
    private var linearAccelExceedStartMs: Long = 0L

    // Module 3: Charger Unplug state
    private var chargerReceiverRegistered = false

    // Module 4: Pocket Removal state
    private var pocketCountdownJob: Job? = null
    private var pocketSensorRegistered = false
    private var pocketSensorMaxRange = 5f
    private var hasEnteredPocket = false

    private val userPresentDisarmReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) {
                handleOwnerUnlocked()
            }
        }
    }

    private val wtmpScreenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_USER_PRESENT -> handleWtmpSessionStart()
                Intent.ACTION_SCREEN_OFF -> handleWtmpSessionEnd()
            }
        }
    }

    private val chargerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    GuardRuntimeState.update { it.copy(isPowerConnected = true) }
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    GuardRuntimeState.update { it.copy(isPowerConnected = false) }
                    if (currentSettings.chargerEnabled) {
                        onSecurityModuleTriggered(
                            eventType = SecurityEventType.CHARGER,
                            detail = "Charger cable disconnected while armed"
                        )
                    }
                }
            }
        }
    }

    private val pickupSensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (!currentSettings.pickupEnabled) return
            val phase = GuardRuntimeState.state.value.pickupPhase
            if (phase != ModulePhase.CALIBRATING && phase != ModulePhase.ARMED) return

            when (event.sensor.type) {
                Sensor.TYPE_ACCELEROMETER -> handleAccelerometerEvent(event.values)
                Sensor.TYPE_LINEAR_ACCELERATION -> handleLinearAccelerationEvent(event.values)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val pocketSensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (!currentSettings.pocketEnabled) return
            if (event.sensor.type != Sensor.TYPE_PROXIMITY) return

            val distance = event.values.firstOrNull() ?: return
            val nearThreshold = minOf(pocketSensorMaxRange, 5f)
            val isNear = distance < nearThreshold

            if (!hasEnteredPocket) {
                if (isNear) {
                    hasEnteredPocket = true
                    GuardRuntimeState.update { it.copy(pocketPhase = ModulePhase.ARMED) }
                    updateForegroundNotification()
                }
            } else {
                if (!isNear) {
                    onSecurityModuleTriggered(
                        eventType = SecurityEventType.POCKET,
                        detail = "Device removed from pocket"
                    )
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    override fun onCreate() {
        super.onCreate()
        app = applicationContext as GuardApplication
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        alarmController = AlarmController(this, serviceScope)

        startForegroundCompat(buildGuardNotification(currentSettings))
        GuardRuntimeState.update {
            it.copy(
                isServiceRunning = true,
                isPowerConnected = queryIsChargingNow()
            )
        }
        registerDisarmReceiverIfNeeded()

        serviceScope.launch {
            app.preferences.settingsFlow.collectLatest { settings ->
                reconcileModules(settings)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat(buildGuardNotification(currentSettings))

        when (intent?.action) {
            ACTION_DISARM_ALARM -> {
                alarmController.disarm()
                resetTriggeredPhasesAfterDisarm()
                updateForegroundNotification()
            }

            ACTION_CAPTURE_FAILED_PIN -> {
                val attempts = intent.getIntExtra(EXTRA_FAILED_ATTEMPTS, 1)
                serviceScope.launch(Dispatchers.IO) {
                    val settings = app.preferences.getSettingsSnapshot()
                    if (settings.wtmpEnabled) {
                        val photoPath = HeadlessCameraCapture.captureFrontSelfie(this@SecurityGuardService)
                        app.repository.insertReport(
                            eventType = SecurityEventType.FAILED_PIN,
                            photoPath = photoPath,
                            detailSummary = "Wrong PIN attempt #$attempts (threshold ${settings.pinAttemptThreshold})",
                            keepLimit = settings.autoCleanupLimit
                        )
                        postSecurityAlertNotification(
                            title = if (settings.discreetNotification) "Security Event Logged" else "Wrong PIN Attempt #$attempts",
                            body = if (photoPath != null) "Private front photo captured locally." else "Failed PIN attempt recorded."
                        )
                    }
                }
            }

            ACTION_FINGERPRINT_FAILED -> {
                val source = intent.getStringExtra(EXTRA_FAILURE_SOURCE) ?: "Biometric"
                val matchedPhrase = intent.getStringExtra(EXTRA_MATCHED_PHRASE).orEmpty()
                serviceScope.launch(Dispatchers.IO) {
                    val settings = app.preferences.getSettingsSnapshot()
                    if (!settings.wtmpEnabled) return@launch

                    val failedFpCount = app.preferences.incrementFailedFingerprintAttempts()
                    GuardRuntimeState.update { it.copy(failedFingerprintCount = failedFpCount) }

                    Log.i(
                        TAG,
                        "ACTION_FINGERPRINT_FAILED ($failedFpCount/${settings.fingerprintAttemptThreshold}) source=$source phrase='$matchedPhrase'"
                    )

                    if (failedFpCount >= settings.fingerprintAttemptThreshold) {
                        val photoPath = HeadlessCameraCapture.captureFrontSelfie(this@SecurityGuardService)
                        val detail = buildString {
                            append("$source mismatch #$failedFpCount (threshold ${settings.fingerprintAttemptThreshold})")
                            if (matchedPhrase.isNotBlank()) append(" • \"$matchedPhrase\"")
                        }
                        app.repository.insertReport(
                            eventType = SecurityEventType.FAILED_FINGERPRINT,
                            photoPath = photoPath,
                            detailSummary = detail,
                            keepLimit = settings.autoCleanupLimit
                        )
                        postSecurityAlertNotification(
                            title = if (settings.discreetNotification) "Security Event Logged" else "Wrong Fingerprint #$failedFpCount",
                            body = if (photoPath != null) "Private front photo captured locally." else "Failed biometric attempt recorded."
                        )
                    }
                }
            }

            ACTION_FINGERPRINT_LOCKOUT -> {
                val source = intent.getStringExtra(EXTRA_FAILURE_SOURCE) ?: "Lock screen biometric"
                val matchedPhrase = intent.getStringExtra(EXTRA_MATCHED_PHRASE).orEmpty()
                serviceScope.launch(Dispatchers.IO) {
                    val settings = app.preferences.getSettingsSnapshot()
                    if (!settings.wtmpEnabled) return@launch

                    val failedFpCount = app.preferences.incrementFailedFingerprintAttempts()
                    GuardRuntimeState.update { it.copy(failedFingerprintCount = failedFpCount) }

                    Log.i(
                        TAG,
                        "ACTION_FINGERPRINT_LOCKOUT immediate capture triggered (count=$failedFpCount) source=$source phrase='$matchedPhrase'"
                    )

                    val photoPath = HeadlessCameraCapture.captureFrontSelfie(this@SecurityGuardService)
                    val detail = if (matchedPhrase.isNotBlank()) {
                        "Biometric lockout ($source • \"$matchedPhrase\")"
                    } else {
                        "Biometric lockout detected ($source)"
                    }
                    app.repository.insertReport(
                        eventType = SecurityEventType.FAILED_FINGERPRINT,
                        photoPath = photoPath,
                        detailSummary = detail,
                        keepLimit = settings.autoCleanupLimit
                    )
                    postSecurityAlertNotification(
                        title = if (settings.discreetNotification) "Security Event Logged" else "Biometric Lockout Detected",
                        body = if (photoPath != null) "Private front photo captured immediately." else "Biometric lockout event recorded."
                    )
                }
            }

            ACTION_SYNC_MODULES -> {
                serviceScope.launch {
                    val snapshot = app.preferences.getSettingsSnapshot()
                    reconcileModules(snapshot)
                }
            }
        }

        return START_STICKY
    }

    private fun reconcileModules(newSettings: GuardSettings) {
        val previous = currentSettings
        currentSettings = newSettings

        // Immediate full teardown when all 4 modules are OFF
        if (!newSettings.anyModuleEnabled) {
            shutdownServiceCompletely()
            return
        }

        // 1. Intruder Selfie & Tracker (WTMP)
        if (newSettings.wtmpEnabled) {
            registerWtmpReceiverIfNeeded()
            GuardRuntimeState.update { it.copy(wtmpPhase = ModulePhase.ARMED) }
        } else {
            unregisterWtmpReceiver()
            GuardRuntimeState.update { it.copy(wtmpPhase = ModulePhase.OFF) }
        }

        // 2. Stationary Pickup Alarm
        if (newSettings.pickupEnabled && (!previous.pickupEnabled || (!pickupSensorsRegistered && pickupCountdownJob == null))) {
            armPickupModule(newSettings.armingCountdownSeconds)
        } else if (!newSettings.pickupEnabled) {
            disarmPickupModule()
        }

        // 3. Charger Unplug Alarm (never holds WakeLock)
        if (newSettings.chargerEnabled) {
            registerChargerReceiverIfNeeded()
            GuardRuntimeState.update {
                it.copy(
                    chargerPhase = ModulePhase.ARMED,
                    isPowerConnected = queryIsChargingNow()
                )
            }
        } else {
            unregisterChargerReceiver()
            GuardRuntimeState.update { it.copy(chargerPhase = ModulePhase.OFF) }
        }

        // 4. Pocket Removal Alarm
        if (newSettings.pocketEnabled && (!previous.pocketEnabled || (!pocketSensorRegistered && pocketCountdownJob == null))) {
            armPocketModule(newSettings.armingCountdownSeconds)
        } else if (!newSettings.pocketEnabled) {
            disarmPocketModule()
        }

        // WakeLock ONLY while Pickup or Pocket is armed
        updateWakeLock(shouldHold = newSettings.requiresWakeLock)
        updateForegroundNotification()
    }

    // ---- Module 1: WTMP Handlers ----

    private fun handleOwnerUnlocked() {
        if (alarmController.isActiveOrPending) {
            alarmController.disarm()
            resetTriggeredPhasesAfterDisarm()
            updateForegroundNotification()
        }
        serviceScope.launch(Dispatchers.IO) {
            app.preferences.resetAllFailedAttempts()
            GuardRuntimeState.update {
                it.copy(failedPinCount = 0, failedFingerprintCount = 0)
            }
        }
    }

    private fun handleWtmpSessionStart() {
        if (!currentSettings.wtmpEnabled) return
        val now = System.currentTimeMillis()
        unlockSessionStartMs = now
        unlockSessionReportId = null

        if (currentSettings.wtmpCaptureOnUnlock) {
            val nth = currentSettings.captureEveryNthUnlock.coerceAtLeast(1)
            val keepLimit = currentSettings.autoCleanupLimit
            serviceScope.launch(Dispatchers.IO) {
                val unlockCount = app.preferences.incrementSuccessfulUnlockCount()
                if (unlockCount % nth == 0) {
                    val photoPath = HeadlessCameraCapture.captureFrontSelfie(this@SecurityGuardService)
                    val cadenceNote = if (nth == 1) "Device unlocked" else "Device unlocked (every ${nth}th unlock)"
                    val reportId = app.repository.insertReport(
                        eventType = SecurityEventType.UNLOCKED,
                        photoPath = photoPath,
                        detailSummary = cadenceNote,
                        keepLimit = keepLimit
                    )
                    unlockSessionReportId = reportId
                }
            }
        }
    }

    private fun handleWtmpSessionEnd() {
        if (!currentSettings.wtmpEnabled) return
        val startMs = unlockSessionStartMs ?: return
        val endMs = System.currentTimeMillis()
        val existingReportId = unlockSessionReportId
        unlockSessionStartMs = null
        unlockSessionReportId = null

        serviceScope.launch(Dispatchers.IO) {
            val openedApps = AppUsageTracker.queryOpenedApps(
                context = this@SecurityGuardService,
                startTimeMs = startMs,
                endTimeMs = endMs
            )
            val durationSec = ((endMs - startMs) / 1000L).coerceAtLeast(1L)
            val summary = if (openedApps.isEmpty()) {
                "Unlocked for ${durationSec}s"
            } else {
                "Unlocked for ${durationSec}s • ${openedApps.size} app(s) opened"
            }

            if (existingReportId != null) {
                app.repository.updateSessionApps(
                    reportId = existingReportId,
                    openedApps = openedApps,
                    detailSummary = summary
                )
            } else if (openedApps.isNotEmpty()) {
                app.repository.insertReport(
                    eventType = SecurityEventType.UNLOCKED,
                    photoPath = null,
                    openedApps = openedApps,
                    detailSummary = summary,
                    keepLimit = currentSettings.autoCleanupLimit
                )
            }
        }
    }

    // ---- Module 2: Stationary Pickup Engine ----

    private fun armPickupModule(countdownSeconds: Int) {
        disarmPickupModule()
        val safeCountdown = countdownSeconds.coerceIn(5, 10)
        pickupCountdownJob = serviceScope.launch {
            GuardRuntimeState.update {
                it.copy(
                    pickupPhase = ModulePhase.COUNTDOWN,
                    pickupCountdownSeconds = safeCountdown
                )
            }
            for (remaining in safeCountdown downTo 1) {
                GuardRuntimeState.update { it.copy(pickupCountdownSeconds = remaining) }
                delay(1_000L)
            }
            if (!currentSettings.pickupEnabled) return@launch

            alarmController.playArmingConfirmationBeep()
            pickupCalibrationSamples.clear()
            baselineGravityUnit = null
            linearAccelExceedStartMs = 0L
            pickupCalibrationStartMs = System.currentTimeMillis()

            GuardRuntimeState.update {
                it.copy(
                    pickupPhase = ModulePhase.CALIBRATING,
                    pickupCountdownSeconds = 0
                )
            }
            registerPickupSensors()
            updateForegroundNotification()
        }
    }

    private fun registerPickupSensors() {
        if (pickupSensorsRegistered) return
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val linearAccel = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        if (accel != null) {
            sensorManager.registerListener(pickupSensorListener, accel, SensorManager.SENSOR_DELAY_NORMAL)
        }
        if (linearAccel != null) {
            sensorManager.registerListener(pickupSensorListener, linearAccel, SensorManager.SENSOR_DELAY_NORMAL)
        }
        pickupSensorsRegistered = true
    }

    private fun disarmPickupModule() {
        pickupCountdownJob?.cancel()
        pickupCountdownJob = null
        if (pickupSensorsRegistered) {
            sensorManager.unregisterListener(pickupSensorListener)
            pickupSensorsRegistered = false
        }
        pickupCalibrationSamples.clear()
        baselineGravityUnit = null
        linearAccelExceedStartMs = 0L
        GuardRuntimeState.update {
            it.copy(
                pickupPhase = ModulePhase.OFF,
                pickupCountdownSeconds = 0
            )
        }
    }

    private fun handleAccelerometerEvent(values: FloatArray) {
        val x = values[0]
        val y = values[1]
        val z = values[2]
        val mag = sqrt((x * x + y * y + z * z).toDouble()).toFloat()
        if (mag < 0.5f) return

        val phase = GuardRuntimeState.state.value.pickupPhase
        if (phase == ModulePhase.CALIBRATING) {
            pickupCalibrationSamples.add(floatArrayOf(x, y, z))
            val elapsed = System.currentTimeMillis() - pickupCalibrationStartMs
            if (elapsed >= PICKUP_CALIBRATION_MS && pickupCalibrationSamples.size >= 4) {
                var sx = 0f
                var sy = 0f
                var sz = 0f
                for (sample in pickupCalibrationSamples) {
                    sx += sample[0]
                    sy += sample[1]
                    sz += sample[2]
                }
                val count = pickupCalibrationSamples.size.toFloat()
                val avgX = sx / count
                val avgY = sy / count
                val avgZ = sz / count
                val avgMag = sqrt((avgX * avgX + avgY * avgY + avgZ * avgZ).toDouble()).toFloat()
                if (avgMag > 0.5f) {
                    baselineGravityUnit = floatArrayOf(avgX / avgMag, avgY / avgMag, avgZ / avgMag)
                    GuardRuntimeState.update { it.copy(pickupPhase = ModulePhase.ARMED) }
                    updateForegroundNotification()
                }
            }
            return
        }

        val baseline = baselineGravityUnit ?: return
        val unitX = x / mag
        val unitY = y / mag
        val unitZ = z / mag
        val dot = (baseline[0] * unitX + baseline[1] * unitY + baseline[2] * unitZ).coerceIn(-1f, 1f)
        val tiltDegrees = Math.toDegrees(acos(dot.toDouble())).toFloat()

        if (tiltDegrees >= currentSettings.pickupSensitivity.tiltThresholdDegrees) {
            onSecurityModuleTriggered(
                eventType = SecurityEventType.PICKUP,
                detail = "Tilt detected (${tiltDegrees.toInt()}° ≥ ${currentSettings.pickupSensitivity.tiltThresholdDegrees.toInt()}°)"
            )
        }
    }

    private fun handleLinearAccelerationEvent(values: FloatArray) {
        if (GuardRuntimeState.state.value.pickupPhase != ModulePhase.ARMED) return
        val x = values[0]
        val y = values[1]
        val z = values[2]
        val linearMag = sqrt((x * x + y * y + z * z).toDouble()).toFloat()
        val threshold = currentSettings.pickupSensitivity.linearAccelThresholdMps2
        val now = System.currentTimeMillis()

        if (linearMag >= threshold) {
            if (linearAccelExceedStartMs == 0L) {
                linearAccelExceedStartMs = now
            } else if (now - linearAccelExceedStartMs > SUSTAINED_MOTION_MS) {
                onSecurityModuleTriggered(
                    eventType = SecurityEventType.PICKUP,
                    detail = "Sustained pickup motion detected (>250ms)"
                )
                linearAccelExceedStartMs = 0L
            }
        } else {
            linearAccelExceedStartMs = 0L
        }
    }

    // ---- Module 4: Pocket Removal Engine ----

    private fun armPocketModule(countdownSeconds: Int) {
        disarmPocketModule()
        val safeCountdown = countdownSeconds.coerceIn(5, 10)
        pocketCountdownJob = serviceScope.launch {
            GuardRuntimeState.update {
                it.copy(
                    pocketPhase = ModulePhase.COUNTDOWN,
                    pocketCountdownSeconds = safeCountdown
                )
            }
            for (remaining in safeCountdown downTo 1) {
                GuardRuntimeState.update { it.copy(pocketCountdownSeconds = remaining) }
                delay(1_000L)
            }
            if (!currentSettings.pocketEnabled) return@launch

            alarmController.playArmingConfirmationBeep()
            hasEnteredPocket = false
            GuardRuntimeState.update {
                it.copy(
                    pocketPhase = ModulePhase.WAITING_FOR_POCKET,
                    pocketCountdownSeconds = 0
                )
            }
            registerPocketSensor()
            updateForegroundNotification()
        }
    }

    private fun registerPocketSensor() {
        if (pocketSensorRegistered) return
        val proximity = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (proximity != null) {
            pocketSensorMaxRange = proximity.maximumRange
            sensorManager.registerListener(pocketSensorListener, proximity, SensorManager.SENSOR_DELAY_NORMAL)
            pocketSensorRegistered = true
        } else {
            Log.w(TAG, "No proximity sensor available on device.")
        }
    }

    private fun disarmPocketModule() {
        pocketCountdownJob?.cancel()
        pocketCountdownJob = null
        if (pocketSensorRegistered) {
            sensorManager.unregisterListener(pocketSensorListener)
            pocketSensorRegistered = false
        }
        hasEnteredPocket = false
        GuardRuntimeState.update {
            it.copy(
                pocketPhase = ModulePhase.OFF,
                pocketCountdownSeconds = 0
            )
        }
    }

    // ---- Shared Alarm Trigger Pipeline ----

    private fun onSecurityModuleTriggered(eventType: SecurityEventType, detail: String) {
        if (alarmController.isActiveOrPending) return

        GuardRuntimeState.update { state ->
            when (eventType) {
                SecurityEventType.PICKUP -> state.copy(pickupPhase = ModulePhase.TRIGGERED)
                SecurityEventType.CHARGER -> state.copy(chargerPhase = ModulePhase.TRIGGERED)
                SecurityEventType.POCKET -> state.copy(pocketPhase = ModulePhase.TRIGGERED)
                else -> state
            }
        }

        val settingsSnapshot = currentSettings
        var photoCapturedAndSaved = false

        alarmController.triggerAlarm(
            eventType = eventType,
            settings = settingsSnapshot,
            onSelfieRequested = {
                val photoPath = HeadlessCameraCapture.captureFrontSelfie(this@SecurityGuardService)
                photoCapturedAndSaved = true
                app.repository.insertReport(
                    eventType = eventType,
                    photoPath = photoPath,
                    detailSummary = detail,
                    keepLimit = settingsSnapshot.autoCleanupLimit
                )
            },
            onAlarmSounding = { triggeredType ->
                updateForegroundNotification()
                postSecurityAlertNotification(
                    title = "${triggeredType.badgeLabel} Alarm Triggered",
                    body = detail
                )
                if (!settingsSnapshot.selfieOnAlarm && !photoCapturedAndSaved) {
                    serviceScope.launch(Dispatchers.IO) {
                        app.repository.insertReport(
                            eventType = triggeredType,
                            photoPath = null,
                            detailSummary = detail,
                            keepLimit = settingsSnapshot.autoCleanupLimit
                        )
                    }
                }
            }
        )
        updateForegroundNotification()
    }

    private fun resetTriggeredPhasesAfterDisarm() {
        GuardRuntimeState.update { state ->
            state.copy(
                pickupPhase = if (currentSettings.pickupEnabled && baselineGravityUnit != null) {
                    ModulePhase.ARMED
                } else if (currentSettings.pickupEnabled) {
                    ModulePhase.CALIBRATING
                } else {
                    ModulePhase.OFF
                },
                chargerPhase = if (currentSettings.chargerEnabled) ModulePhase.ARMED else ModulePhase.OFF,
                pocketPhase = if (currentSettings.pocketEnabled) {
                    if (hasEnteredPocket) ModulePhase.ARMED else ModulePhase.WAITING_FOR_POCKET
                } else {
                    ModulePhase.OFF
                }
            )
        }
    }

    // ---- Receiver & WakeLock Lifecycle ----

    private fun registerDisarmReceiverIfNeeded() {
        if (disarmReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
        ContextCompat.registerReceiver(this, userPresentDisarmReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        disarmReceiverRegistered = true
    }

    private fun unregisterDisarmReceiver() {
        if (!disarmReceiverRegistered) return
        runCatching { unregisterReceiver(userPresentDisarmReceiver) }
        disarmReceiverRegistered = false
    }

    private fun registerWtmpReceiverIfNeeded() {
        if (wtmpReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(this, wtmpScreenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        wtmpReceiverRegistered = true
    }

    private fun unregisterWtmpReceiver() {
        if (!wtmpReceiverRegistered) return
        runCatching { unregisterReceiver(wtmpScreenReceiver) }
        wtmpReceiverRegistered = false
    }

    private fun registerChargerReceiverIfNeeded() {
        if (chargerReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_POWER_CONNECTED)
        }
        ContextCompat.registerReceiver(this, chargerReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        chargerReceiverRegistered = true
    }

    private fun unregisterChargerReceiver() {
        if (!chargerReceiverRegistered) return
        runCatching { unregisterReceiver(chargerReceiver) }
        chargerReceiverRegistered = false
    }

    private fun updateWakeLock(shouldHold: Boolean) {
        if (shouldHold) {
            if (wakeLock == null) {
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "GuardWTMP::SensorWakeLock"
                ).apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(12 * 60 * 60 * 1000L)
            }
            GuardRuntimeState.update { it.copy(wakeLockHeld = true) }
        } else {
            releaseWakeLock()
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { lock ->
            if (lock.isHeld) {
                runCatching { lock.release() }
            }
        }
        wakeLock = null
        GuardRuntimeState.update { it.copy(wakeLockHeld = false) }
    }

    private fun queryIsChargingNow(): Boolean {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        return plugged != 0
    }

    private fun shutdownServiceCompletely() {
        alarmController.disarm()
        disarmPickupModule()
        disarmPocketModule()
        unregisterWtmpReceiver()
        unregisterChargerReceiver()
        unregisterDisarmReceiver()
        releaseWakeLock()
        GuardRuntimeState.resetAll()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---- Notifications ----

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID_GUARD,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            )
        } else {
            startForeground(NOTIFICATION_ID_GUARD, notification)
        }
    }

    private fun updateForegroundNotification() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID_GUARD, buildGuardNotification(currentSettings))
    }

    private fun buildGuardNotification(settings: GuardSettings): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val runtime = GuardRuntimeState.state.value
        val activeLabels = buildList {
            if (settings.wtmpEnabled) add("Intruder")
            if (settings.pickupEnabled) add("Pickup")
            if (settings.chargerEnabled) add("Charger")
            if (settings.pocketEnabled) add("Pocket")
        }

        val title = when (runtime.alarmState) {
            AlarmState.RINGING -> getString(R.string.notif_alarm_title)
            AlarmState.GRACE_PERIOD -> "Grace Period (${runtime.graceSecondsRemaining}s)"
            AlarmState.IDLE -> if (settings.discreetNotification) {
                getString(R.string.notif_discreet_title)
            } else {
                getString(R.string.notif_guard_title)
            }
        }

        val contentText = when (runtime.alarmState) {
            AlarmState.RINGING -> "Unlock device or tap Disarm to silence siren."
            AlarmState.GRACE_PERIOD -> "Unlock now to cancel alarm."
            AlarmState.IDLE -> if (settings.discreetNotification) {
                getString(R.string.notif_discreet_body)
            } else if (activeLabels.isEmpty()) {
                "Initializing security monitors"
            } else {
                "Armed: ${activeLabels.joinToString(" • ")}"
            }
        }

        val builder = NotificationCompat.Builder(this, GuardApplication.CHANNEL_GUARD_SERVICE)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(
                if (settings.discreetNotification) NotificationCompat.VISIBILITY_SECRET
                else NotificationCompat.VISIBILITY_PUBLIC
            )

        if (runtime.alarmState != AlarmState.IDLE) {
            val disarmPendingIntent = PendingIntent.getService(
                this,
                1,
                Intent(this, SecurityGuardService::class.java).apply {
                    action = ACTION_DISARM_ALARM
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                android.R.drawable.ic_media_pause,
                getString(R.string.action_disarm_now),
                disarmPendingIntent
            )
        }

        return builder.build()
    }

    private fun postSecurityAlertNotification(title: String, body: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val openAppIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, GuardApplication.CHANNEL_SECURITY_ALERTS)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent)
            .build()
        manager.notify(NOTIFICATION_ID_ALERT, notification)
    }

    override fun onDestroy() {
        alarmController.disarm()
        disarmPickupModule()
        disarmPocketModule()
        unregisterWtmpReceiver()
        unregisterChargerReceiver()
        unregisterDisarmReceiver()
        releaseWakeLock()
        GuardRuntimeState.update { it.copy(isServiceRunning = false, wakeLockHeld = false) }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "SecurityGuardService"
        private const val NOTIFICATION_ID_GUARD = 1001
        private const val NOTIFICATION_ID_ALERT = 1002
        private const val PICKUP_CALIBRATION_MS = 1_000L
        private const val SUSTAINED_MOTION_MS = 250L

        const val ACTION_SYNC_MODULES = "com.example.security.ACTION_SYNC_MODULES"
        const val ACTION_DISARM_ALARM = "com.example.security.ACTION_DISARM_ALARM"
        const val ACTION_CAPTURE_FAILED_PIN = "com.example.security.ACTION_CAPTURE_FAILED_PIN"
        const val ACTION_FINGERPRINT_FAILED = "com.example.security.ACTION_FINGERPRINT_FAILED"
        const val ACTION_FINGERPRINT_LOCKOUT = "com.example.security.ACTION_FINGERPRINT_LOCKOUT"
        const val EXTRA_FAILED_ATTEMPTS = "extra_failed_attempts"
        const val EXTRA_FAILURE_SOURCE = "extra_failure_source"
        const val EXTRA_MATCHED_PHRASE = "extra_matched_phrase"

        fun syncWithService(context: Context, anyModuleEnabled: Boolean) {
            val intent = Intent(context, SecurityGuardService::class.java).apply {
                action = ACTION_SYNC_MODULES
            }
            if (anyModuleEnabled) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.stopService(intent)
            }
        }

        fun sendDisarm(context: Context) {
            if (!GuardRuntimeState.state.value.isServiceRunning) return
            val intent = Intent(context, SecurityGuardService::class.java).apply {
                action = ACTION_DISARM_ALARM
            }
            runCatching { context.startService(intent) }
        }

        fun recordFingerprintFailure(context: Context, source: String) {
            val intent = Intent(context, SecurityGuardService::class.java).apply {
                action = ACTION_FINGERPRINT_FAILED
                putExtra(EXTRA_FAILURE_SOURCE, source)
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }
    }
}
