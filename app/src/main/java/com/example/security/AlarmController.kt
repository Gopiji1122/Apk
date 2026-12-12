package com.example.security

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.data.GuardSettings
import com.example.data.SecurityEventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

/**
 * Shared Alarm & Anti-Tamper Engine.
 * - Synthesizes a loud offline dual-tone emergency siren WAV (fallback: RingtoneManager.TYPE_ALARM)
 * - Plays via MediaPlayer with AudioAttributes.USAGE_ALARM (bypasses Silent/Vibrate mode)
 * - Volume Lock: forces STREAM_ALARM to max and re-asserts every 500ms while ringing
 * - Supports 0-3s grace period, rear torch strobe, haptic vibration, and silent intruder selfie
 * - Instant disarm on owner unlock (ACTION_USER_PRESENT) or manual Disarm tap
 */
class AlarmController(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private var mediaPlayer: MediaPlayer? = null
    private var graceJob: Job? = null
    private var volumeLockJob: Job? = null
    private var torchJob: Job? = null
    private var activeTorchCameraId: String? = null
    private var originalAlarmVolume: Int? = null

    val isActiveOrPending: Boolean
        get() = GuardRuntimeState.state.value.alarmState != AlarmState.IDLE

    fun triggerAlarm(
        eventType: SecurityEventType,
        settings: GuardSettings,
        onSelfieRequested: suspend () -> Unit,
        onAlarmSounding: (SecurityEventType) -> Unit
    ) {
        // Ignore duplicate trigger if already sounding or in grace period
        if (isActiveOrPending) return

        val graceSeconds = settings.gracePeriodSeconds.coerceIn(0, 3)

        if (graceSeconds > 0) {
            GuardRuntimeState.update {
                it.copy(
                    alarmState = AlarmState.GRACE_PERIOD,
                    alarmTriggerType = eventType,
                    graceSecondsRemaining = graceSeconds
                )
            }
            graceJob?.cancel()
            graceJob = scope.launch(Dispatchers.Default) {
                for (remaining in graceSeconds downTo 1) {
                    GuardRuntimeState.update { it.copy(graceSecondsRemaining = remaining) }
                    playShortWarningTick()
                    delay(1_000L)
                }
                startSirenNow(eventType, settings, onSelfieRequested, onAlarmSounding)
            }
        } else {
            scope.launch(Dispatchers.Default) {
                startSirenNow(eventType, settings, onSelfieRequested, onAlarmSounding)
            }
        }
    }

    private suspend fun startSirenNow(
        eventType: SecurityEventType,
        settings: GuardSettings,
        onSelfieRequested: suspend () -> Unit,
        onAlarmSounding: (SecurityEventType) -> Unit
    ) {
        GuardRuntimeState.update {
            it.copy(
                alarmState = AlarmState.RINGING,
                alarmTriggerType = eventType,
                graceSecondsRemaining = 0
            )
        }
        onAlarmSounding(eventType)

        // Capture intruder selfie first or concurrently if requested
        if (settings.selfieOnAlarm) {
            scope.launch(Dispatchers.IO) {
                onSelfieRequested()
            }
        }

        // Engage Volume Lock before playback
        startVolumeLockLoop()

        // Start MediaPlayer with USAGE_ALARM
        startSirenAudio()

        // Start haptic vibration pulse
        startAlarmVibration()

        // Optional rear camera torch strobe
        if (settings.torchFlashOnAlarm) {
            startTorchStrobe()
        }
    }

    fun disarm() {
        graceJob?.cancel()
        graceJob = null

        volumeLockJob?.cancel()
        volumeLockJob = null

        torchJob?.cancel()
        torchJob = null
        setTorchSafe(false)

        stopSirenAudio()
        stopVibration()
        restoreVolumeIfNeeded()

        GuardRuntimeState.update {
            it.copy(
                alarmState = AlarmState.IDLE,
                alarmTriggerType = null,
                graceSecondsRemaining = 0
            )
        }
    }

    fun playArmingConfirmationBeep() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_ALARM, 75)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 220)
            scope.launch(Dispatchers.Default) {
                delay(300L)
                runCatching { tone.release() }
            }
        }
        runCatching {
            vibrator?.vibrate(
                VibrationEffect.createOneShot(180L, VibrationEffect.DEFAULT_AMPLITUDE)
            )
        }
    }

    private fun playShortWarningTick() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_ALARM, 55)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
            scope.launch(Dispatchers.Default) {
                delay(150L)
                runCatching { tone.release() }
            }
        }
        runCatching {
            vibrator?.vibrate(VibrationEffect.createOneShot(65L, 120))
        }
    }

    private fun startVolumeLockLoop() {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        if (originalAlarmVolume == null) {
            originalAlarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        }
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)
        }
        volumeLockJob?.cancel()
        volumeLockJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                runCatching {
                    val current = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
                    if (current < maxVol) {
                        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)
                    }
                }
                delay(VOLUME_LOCK_INTERVAL_MS)
            }
        }
    }

    private fun restoreVolumeIfNeeded() {
        val previous = originalAlarmVolume ?: return
        originalAlarmVolume = null
        runCatching {
            audioManager.setStreamVolume(AudioManager.STREAM_ALARM, previous, 0)
        }
    }

    private fun startSirenAudio() {
        stopSirenAudio()
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val sirenFile = ensureSirenWavFile()
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(attributes)
            if (sirenFile != null && sirenFile.exists()) {
                player.setDataSource(sirenFile.absolutePath)
            } else {
                val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                player.setDataSource(context, alarmUri)
            }
            player.isLooping = true
            player.setVolume(1.0f, 1.0f)
            player.prepare()
            player.start()
            mediaPlayer = player
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start siren MediaPlayer", e)
            runCatching { player.release() }
        }
    }

    private fun stopSirenAudio() {
        mediaPlayer?.let { player ->
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
            }
            runCatching { player.release() }
        }
        mediaPlayer = null
    }

    private fun startAlarmVibration() {
        runCatching {
            val pattern = longArrayOf(0L, 400L, 200L, 400L, 200L)
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
        }
    }

    private fun stopVibration() {
        runCatching { vibrator?.cancel() }
    }

    private fun startTorchStrobe() {
        activeTorchCameraId = findRearFlashCameraId() ?: return
        torchJob?.cancel()
        torchJob = scope.launch(Dispatchers.IO) {
            var torchOn = false
            try {
                while (isActive) {
                    torchOn = !torchOn
                    setTorchSafe(torchOn)
                    delay(TORCH_STROBE_INTERVAL_MS)
                }
            } finally {
                setTorchSafe(false)
            }
        }
    }

    private fun findRearFlashCameraId(): String? {
        return runCatching {
            cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                facing == CameraCharacteristics.LENS_FACING_BACK && hasFlash
            }
        }.getOrNull()
    }

    private fun setTorchSafe(enabled: Boolean) {
        val camId = activeTorchCameraId ?: return
        runCatching {
            cameraManager.setTorchMode(camId, enabled)
        }
    }

    /**
     * Synthesizes a loud, piercing 1.6-second sweeping security siren WAV file locally in cacheDir
     * so GuardWTMP never relies on missing system ringtones or external assets.
     */
    private fun ensureSirenWavFile(): File? {
        return runCatching {
            val wavFile = File(context.cacheDir, "guard_wtmp_siren_v1.wav")
            if (wavFile.exists() && wavFile.length() > 1024) {
                return@runCatching wavFile
            }
            val sampleRate = 22050
            val durationSeconds = 1.6
            val numSamples = (sampleRate * durationSeconds).toInt()
            val pcmData = ByteArray(numSamples * 2)
            var phase = 0.0

            for (i in 0 until numSamples) {
                val t = i.toDouble() / sampleRate
                // Fast dual-sweep tactical siren between 880 Hz and 1680 Hz
                val cycle = (t % 0.8) / 0.8
                val sweep = if (cycle < 0.5) cycle * 2.0 else (1.0 - cycle) * 2.0
                val freq = 880.0 + sweep * 800.0
                phase += 2.0 * PI * freq / sampleRate
                // Mix fundamental + subtle odd harmonic for maximum audibility on phone speakers
                val sampleDouble = (0.78 * sin(phase) + 0.22 * sin(3.0 * phase)).coerceIn(-1.0, 1.0)
                val pcmSample = (sampleDouble * Short.MAX_VALUE).toInt().toShort()
                pcmData[i * 2] = (pcmSample.toInt() and 0xFF).toByte()
                pcmData[i * 2 + 1] = ((pcmSample.toInt() shr 8) and 0xFF).toByte()
            }

            FileOutputStream(wavFile).use { fos ->
                fos.write(buildWavHeader(pcmData.size, sampleRate, 1, 16))
                fos.write(pcmData)
                fos.flush()
            }
            wavFile
        }.onFailure {
            Log.e(TAG, "Failed generating siren WAV", it)
        }.getOrNull()
    }

    private fun buildWavHeader(
        pcmDataSize: Int,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val totalDataLen = pcmDataSize + 36

        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmDataSize)
        }.array()
    }

    companion object {
        private const val TAG = "AlarmController"
        private const val VOLUME_LOCK_INTERVAL_MS = 500L
        private const val TORCH_STROBE_INTERVAL_MS = 350L
    }
}
