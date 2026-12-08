package com.bluelink.voice.compass

import com.bluelink.voice.location.BearingCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CompassState(
    val deviceHeadingDegrees: Float = 0f,
    val targetBearingDegrees: Double? = null,
    val relativeArrowAngleDegrees: Float = 0f,
    val isTrueNorth: Boolean = false,
    val accuracy: CompassAccuracy = CompassAccuracy.UNAVAILABLE,
    val needsCalibration: Boolean = false,
    val calibrationMessage: String? = null
)

/**
 * Combines smoothed phone compass orientation with target GPS bearing.
 * Intentionally never substitutes GPS course when the user is stationary.
 */
class CompassManager(
    private val orientationProvider: OrientationProvider
) {
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val _compassState = MutableStateFlow(CompassState())
    val compassState: StateFlow<CompassState> = _compassState.asStateFlow()

    @Volatile
    private var latestTargetBearing: Double? = null

    init {
        scope.launch {
            orientationProvider.reading.collect { reading ->
                recomputeState(reading, latestTargetBearing)
            }
        }
    }

    fun start() {
        orientationProvider.start()
    }

    fun stop() {
        orientationProvider.stop()
    }

    fun updateLocalLocation(latitude: Double, longitude: Double, altitudeMeters: Double?) {
        orientationProvider.updateLocationForDeclination(latitude, longitude, altitudeMeters)
    }

    fun updateTargetBearing(targetBearingDegrees: Double?) {
        latestTargetBearing = targetBearingDegrees
        recomputeState(orientationProvider.reading.value, targetBearingDegrees)
    }

    private fun recomputeState(reading: OrientationReading, targetBearing: Double?) {
        val relative = if (targetBearing != null) {
            BearingCalculator.calculateRelativeBearing(
                targetBearingDegrees = targetBearing,
                deviceHeadingDegrees = reading.azimuthDegrees.toDouble()
            ).toFloat()
        } else {
            0f
        }

        val needsCalibration = reading.accuracy == CompassAccuracy.LOW ||
            reading.accuracy == CompassAccuracy.UNRELIABLE ||
            reading.usingFallbackWithoutMagnetometer ||
            !reading.hasCompassSensor

        val warning = when {
            !reading.hasCompassSensor -> "Magnetometer unavailable — compass direction unreliable"
            reading.usingFallbackWithoutMagnetometer -> "No magnetic compass — direction is relative only"
            reading.accuracy == CompassAccuracy.UNRELIABLE -> "Compass unreliable — move phone in a figure-8 to calibrate"
            reading.accuracy == CompassAccuracy.LOW -> "Low compass accuracy — move away from metal/magnets & figure-8"
            else -> null
        }

        _compassState.value = CompassState(
            deviceHeadingDegrees = reading.azimuthDegrees,
            targetBearingDegrees = targetBearing,
            relativeArrowAngleDegrees = relative,
            isTrueNorth = reading.isTrueNorth,
            accuracy = reading.accuracy,
            needsCalibration = needsCalibration,
            calibrationMessage = warning
        )
    }
}
