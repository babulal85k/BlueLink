package com.bluelink.voice.compass

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Display
import android.view.Surface
import android.view.WindowManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

enum class CompassAccuracy {
    HIGH,
    MEDIUM,
    LOW,
    UNRELIABLE,
    UNAVAILABLE
}

data class OrientationReading(
    val azimuthDegrees: Float = 0f,
    val isTrueNorth: Boolean = false,
    val accuracy: CompassAccuracy = CompassAccuracy.UNAVAILABLE,
    val hasCompassSensor: Boolean = false,
    val usingFallbackWithoutMagnetometer: Boolean = false
)

/**
 * Provides smoothed phone azimuth using Android rotation-vector sensors
 * (with accelerometer + magnetometer fallback) and display-rotation remapping.
 */
class OrientationProvider(private val context: Context) {

    private val sensorManager: SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private val rotationVectorSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magneticSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val gameRotationSensor: Sensor? =
        if (rotationVectorSensor == null && magneticSensor == null) {
            sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        } else null

    private val _reading = MutableStateFlow(
        OrientationReading(
            hasCompassSensor = rotationVectorSensor != null || (accelSensor != null && magneticSensor != null),
            usingFallbackWithoutMagnetometer = rotationVectorSensor == null && magneticSensor == null && gameRotationSensor != null
        )
    )
    val reading: StateFlow<OrientationReading> = _reading.asStateFlow()

    private val rotationMatrix = FloatArray(9)
    private val remappedMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)
    private val accelValues = FloatArray(3)
    private val magValues = FloatArray(3)
    private var hasAccel = false
    private var hasMag = false

    private var smoothedSin = 0.0
    private var smoothedCos = 1.0
    private var hasSmoothedSample = false

    @Volatile
    private var magneticDeclinationDeg: Float = 0f
    @Volatile
    private var hasDeclination: Boolean = false
    @Volatile
    private var currentAccuracy: CompassAccuracy = CompassAccuracy.MEDIUM
    @Volatile
    private var isStarted = false

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            when (event.sensor.type) {
                Sensor.TYPE_ROTATION_VECTOR,
                Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                    SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                    computeAzimuthFromMatrix(
                        usingFallback = event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR
                    )
                }
                Sensor.TYPE_ACCELEROMETER -> {
                    lowPassVector(event.values, accelValues)
                    hasAccel = true
                    if (hasMag && SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magValues)) {
                        computeAzimuthFromMatrix(usingFallback = false)
                    }
                }
                Sensor.TYPE_MAGNETIC_FIELD -> {
                    lowPassVector(event.values, magValues)
                    hasMag = true
                    if (hasAccel && SensorManager.getRotationMatrix(rotationMatrix, null, accelValues, magValues)) {
                        computeAzimuthFromMatrix(usingFallback = false)
                    }
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
            if (sensor?.type == Sensor.TYPE_ROTATION_VECTOR || sensor?.type == Sensor.TYPE_MAGNETIC_FIELD) {
                currentAccuracy = when (accuracy) {
                    SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> CompassAccuracy.HIGH
                    SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> CompassAccuracy.MEDIUM
                    SensorManager.SENSOR_STATUS_ACCURACY_LOW -> CompassAccuracy.LOW
                    SensorManager.SENSOR_STATUS_UNRELIABLE -> CompassAccuracy.UNRELIABLE
                    else -> CompassAccuracy.UNRELIABLE
                }
                _reading.value = _reading.value.copy(accuracy = currentAccuracy)
            }
        }
    }

    fun updateLocationForDeclination(latitude: Double, longitude: Double, altitudeMeters: Double?) {
        try {
            val field = GeomagneticField(
                latitude.toFloat(),
                longitude.toFloat(),
                (altitudeMeters ?: 0.0).toFloat(),
                System.currentTimeMillis()
            )
            magneticDeclinationDeg = field.declination
            hasDeclination = true
        } catch (_: Exception) {
        }
    }

    fun start() {
        if (isStarted) return
        val sm = sensorManager ?: run {
            _reading.value = OrientationReading(accuracy = CompassAccuracy.UNAVAILABLE, hasCompassSensor = false)
            return
        }

        when {
            rotationVectorSensor != null -> {
                sm.registerListener(sensorListener, rotationVectorSensor, SensorManager.SENSOR_DELAY_UI)
                isStarted = true
            }
            accelSensor != null && magneticSensor != null -> {
                sm.registerListener(sensorListener, accelSensor, SensorManager.SENSOR_DELAY_UI)
                sm.registerListener(sensorListener, magneticSensor, SensorManager.SENSOR_DELAY_UI)
                isStarted = true
            }
            gameRotationSensor != null -> {
                sm.registerListener(sensorListener, gameRotationSensor, SensorManager.SENSOR_DELAY_UI)
                currentAccuracy = CompassAccuracy.LOW
                isStarted = true
            }
            else -> {
                _reading.value = OrientationReading(accuracy = CompassAccuracy.UNAVAILABLE, hasCompassSensor = false)
            }
        }
    }

    fun stop() {
        if (!isStarted) return
        sensorManager?.unregisterListener(sensorListener)
        isStarted = false
        hasSmoothedSample = false
    }

    private fun computeAzimuthFromMatrix(usingFallback: Boolean) {
        val displayRotation = getDisplayRotation()
        val (axisX, axisY) = when (displayRotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }

        SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, remappedMatrix)
        SensorManager.getOrientation(remappedMatrix, orientationAngles)

        val magneticRad = orientationAngles[0].toDouble()
        val rawDeg = ((Math.toDegrees(magneticRad) + 360.0) % 360.0)
        val trueDeg = if (!usingFallback && hasDeclination) {
            ((rawDeg + magneticDeclinationDeg + 360.0) % 360.0)
        } else {
            rawDeg
        }

        val trueRad = Math.toRadians(trueDeg)
        val s = sin(trueRad)
        val c = cos(trueRad)
        if (!hasSmoothedSample) {
            smoothedSin = s
            smoothedCos = c
            hasSmoothedSample = true
        } else {
            val alpha = 0.18
            smoothedSin = smoothedSin * (1.0 - alpha) + s * alpha
            smoothedCos = smoothedCos * (1.0 - alpha) + c * alpha
        }

        val smoothedDeg = (((Math.toDegrees(atan2(smoothedSin, smoothedCos))) + 360.0) % 360.0).toFloat()

        _reading.value = OrientationReading(
            azimuthDegrees = smoothedDeg,
            isTrueNorth = !usingFallback && hasDeclination,
            accuracy = if (usingFallback) CompassAccuracy.LOW else currentAccuracy,
            hasCompassSensor = !usingFallback,
            usingFallbackWithoutMagnetometer = usingFallback
        )
    }

    private fun getDisplayRotation(): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.rotation ?: Surface.ROTATION_0
            } else {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                @Suppress("DEPRECATION")
                wm?.defaultDisplay?.rotation ?: Surface.ROTATION_0
            }
        } catch (_: Exception) {
            Surface.ROTATION_0
        }
    }

    private fun lowPassVector(input: FloatArray, output: FloatArray) {
        val alpha = 0.2f
        for (i in 0 until minOf(input.size, output.size)) {
            output[i] = output[i] + alpha * (input[i] - output[i])
        }
    }
}
