package com.bluelink.voice.proximity

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.bluelink.voice.common.Constants

data class ProximityAlertSettings(
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val alertIntervalSeconds: Int = 10,
    val approachThresholdMeters: Float = 50f
)

/**
 * Independent proximity alert engine with hysteresis and accuracy gating.
 * - Beep on Bluetooth connection established.
 * - Beep when friend approaches within threshold (only when both GPS fixes are fresh & accurate).
 * - Distinct tone when connection is lost.
 */
class ProximityAlertManager(private val context: Context) {

    private val TAG = "ProximityAlertManager"

    @Volatile
    var settings: ProximityAlertSettings = ProximityAlertSettings()

    private var lastApproachAlertMs: Long = 0L
    private var isWithinApproachZone: Boolean = false
    private var toneGenerator: ToneGenerator? = null

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun playConnectedAlert() {
        if (settings.soundEnabled) {
            playTone(ToneGenerator.TONE_PROP_BEEP, 180)
        }
        if (settings.vibrationEnabled) {
            vibratePattern(longArrayOf(0, 80, 60, 80))
        }
    }

    fun playDisconnectedAlert() {
        isWithinApproachZone = false
        if (settings.soundEnabled) {
            playTone(ToneGenerator.TONE_PROP_NACK, 320)
        }
        if (settings.vibrationEnabled) {
            vibratePattern(longArrayOf(0, 220, 80, 140))
        }
    }

    /**
     * Loud finder beacon tone + pattern when a mutually verified & trusted friend
     * sends a Ping / Ring Device alert to help locate a nearby or misplaced device.
     */
    fun playRingBeaconAlert() {
        if (settings.soundEnabled) {
            playTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 900)
        }
        if (settings.vibrationEnabled) {
            vibratePattern(longArrayOf(0, 250, 100, 250, 100, 350))
        }
    }

    /**
     * Evaluates whether an approach alert should trigger using hysteresis and GPS accuracy gating.
     * Returns true if an alert fired.
     */
    fun evaluateProximityAndAlert(
        distanceMeters: Double?,
        localAccuracyMeters: Float?,
        remoteAccuracyMeters: Float?,
        isLocalStale: Boolean,
        isRemoteStale: Boolean,
        signalAnalysis: SignalAnalysis,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val threshold = settings.approachThresholdMeters.toDouble()
        val rearmExitThreshold = threshold * HYSTERESIS_EXIT_MULTIPLIER

        val canUseGps = distanceMeters != null &&
            distanceMeters.isFinite() &&
            !isLocalStale &&
            !isRemoteStale &&
            localAccuracyMeters != null &&
            remoteAccuracyMeters != null &&
            localAccuracyMeters <= Constants.LOCATION_POOR_ACCURACY_METERS &&
            remoteAccuracyMeters <= Constants.LOCATION_POOR_ACCURACY_METERS

        if (!canUseGps) {
            // Do NOT repeatedly beep when GPS accuracy is poor or stale.
            // Use strong approaching BLE RSSI only for an initial entry cue if previously outside.
            val bleStrongApproach = signalAnalysis.trend == SignalTrend.APPROACHING &&
                (signalAnalysis.smoothedRssiDbm ?: -120f) >= -62f
            if (!bleStrongApproach) {
                return false
            }
        } else {
            if (distanceMeters!! > rearmExitThreshold) {
                isWithinApproachZone = false
                return false
            }
            if (distanceMeters > threshold) {
                return false
            }
        }

        val intervalMs = settings.alertIntervalSeconds.coerceAtLeast(3) * 1000L
        val cooldownElapsed = (nowMs - lastApproachAlertMs) >= intervalMs

        // Trigger on initial entry into threshold zone, or at configured interval while inside zone
        if (!isWithinApproachZone || cooldownElapsed) {
            isWithinApproachZone = true
            lastApproachAlertMs = nowMs
            playApproachAlert()
            return true
        }
        return false
    }

    fun reset() {
        isWithinApproachZone = false
        lastApproachAlertMs = 0L
    }

    fun release() {
        try {
            toneGenerator?.release()
        } catch (_: Exception) {}
        toneGenerator = null
    }

    private fun playApproachAlert() {
        if (settings.soundEnabled) {
            playTone(ToneGenerator.TONE_PROP_BEEP2, 220)
        }
        if (settings.vibrationEnabled) {
            vibratePattern(longArrayOf(0, 120))
        }
    }

    private fun playTone(toneType: Int, durationMs: Int) {
        try {
            val tg = toneGenerator ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80).also {
                toneGenerator = it
            }
            tg.startTone(toneType, durationMs)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to play proximity tone: ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun vibratePattern(timings: LongArray) {
        try {
            val vib = vibrator ?: return
            if (!vib.hasVibrator()) return
            vib.vibrate(VibrationEffect.createWaveform(timings, -1))
        } catch (e: Exception) {
            Log.w(TAG, "Unable to vibrate for proximity alert: ${e.message}")
        }
    }

    companion object {
        private const val HYSTERESIS_EXIT_MULTIPLIER = 1.25
    }
}
