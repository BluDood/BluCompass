package com.bludood.blucompass.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/**
 * Produces a smoothed heading by combining two of the platform's fused sensors:
 *
 *  - TYPE_GAME_ROTATION_VECTOR (gyroscope + accelerometer): smooth and
 *    low-noise but with an arbitrary north. This drives the dial, so motion
 *    tracking never inherits magnetometer noise.
 *  - TYPE_ROTATION_VECTOR (adds the magnetometer): knows where magnetic north
 *    is. It is only used to estimate the gyro frame's north offset through
 *    [NorthAnchor], which corrects aggressively while acquiring north and then
 *    backs off to a tiny drift-correction gain once confident.
 *
 * Devices without a gyroscope fall back to the magnetometer-anchored rotation
 * vector directly. A raw magnetometer listener supplies the calibration
 * quality signal in both modes.
 */
class CompassSensorManager(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val rotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gameRotationSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val magnetometer = sensorManager?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    private val filter = HeadingFilter()
    private val northAnchor = NorthAnchor()
    private val rotationMatrix = FloatArray(9)
    private val screenAdjustedMatrix = FloatArray(9)
    private val verticalMatrix = FloatArray(9)
    private val orientationAngles = FloatArray(3)

    /** Kept up to date by the UI so headings stay correct in landscape. */
    @Volatile
    var displayRotation: Int = Surface.ROTATION_0

    private var verticalMode = false
    private var gameAzimuth: Float? = null
    private var lastGameTimestampNs = 0L
    private var rotationRateDps = 0f

    val hasCompass: Boolean get() = rotationSensor != null
    private val hasGyroFusion: Boolean get() = gameRotationSensor != null

    private val _heading = MutableStateFlow<Float?>(null)

    /** Smoothed heading as a continuous (unwrapped) angle in degrees. */
    val heading: StateFlow<Float?> = _heading

    private val _accuracy = MutableStateFlow(SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM)

    /** Magnetometer calibration quality, one of SensorManager.SENSOR_STATUS_*. */
    val accuracy: StateFlow<Int> = _accuracy

    fun start() {
        val manager = sensorManager ?: return
        rotationSensor?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        if (hasCompass) {
            gameRotationSensor?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        }
        magnetometer?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
        // The gyro frame's reference can change across pauses, so re-acquire
        // north from scratch on resume — lock-on only takes a moment.
        filter.reset()
        northAnchor.reset()
        gameAzimuth = null
        lastGameTimestampNs = 0L
        rotationRateDps = 0f
    }

    /** Lightly smoothed heading rate in degrees/second, from consecutive gyro samples. */
    private fun updateRotationRate(azimuth: Float, timestampNs: Long) {
        val previous = gameAzimuth
        if (previous != null && lastGameTimestampNs != 0L) {
            val dtSeconds = (timestampNs - lastGameTimestampNs) / 1e9f
            if (dtSeconds > 0f) {
                val instantRate = HeadingFilter.shortestDelta(previous, azimuth) / dtSeconds
                rotationRateDps += 0.3f * (instantRate - rotationRateDps)
            }
        }
        lastGameTimestampNs = timestampNs
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR -> {
                val azimuth = azimuthFrom(event)
                updateRotationRate(azimuth, event.timestamp)
                gameAzimuth = azimuth
                if (northAnchor.isInitialized) {
                    _heading.value = filter.update(azimuth + northAnchor.offsetDegrees)
                }
            }
            Sensor.TYPE_ROTATION_VECTOR -> {
                val magneticAzimuth = azimuthFrom(event)
                if (!hasGyroFusion) {
                    _heading.value = filter.update(magneticAzimuth)
                    return
                }
                // During fast rotation the two sensor streams are sampled up
                // to ~20 ms apart, which shows up as a phantom offset error.
                // Skip anchoring until motion calms down; the gyro carries the
                // heading fine on its own in the meantime.
                if (northAnchor.isInitialized && abs(rotationRateDps) > MAX_ANCHOR_UPDATE_RATE_DPS) {
                    return
                }
                val gyroAzimuth = gameAzimuth ?: return
                val measuredOffset = HeadingFilter.shortestDelta(gyroAzimuth, magneticAzimuth)
                northAnchor.update(
                    measuredOffsetDegrees = measuredOffset,
                    magnetometerTrusted =
                        _accuracy.value >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM,
                )
            }
            Sensor.TYPE_MAGNETIC_FIELD -> _accuracy.value = event.accuracy
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
            _accuracy.value = accuracy
        }
    }

    /** Extracts a screen- and tilt-aware azimuth in degrees from a rotation event. */
    private fun azimuthFrom(event: SensorEvent): Float {
        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)

        val (axisX, axisY) = when (displayRotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(rotationMatrix, axisX, axisY, screenAdjustedMatrix)
        SensorManager.getOrientation(screenAdjustedMatrix, orientationAngles)
        val pitchDegrees = Math.toDegrees(orientationAngles[1].toDouble())

        // The flat-azimuth formula degenerates as the device approaches
        // vertical, so switch to projecting the back-camera axis instead
        // (that keeps the compass usable held upright, like iOS). The
        // hysteresis band stops it flapping at the boundary.
        if (verticalMode) {
            if (abs(pitchDegrees) < 55.0) verticalMode = false
        } else {
            if (abs(pitchDegrees) > 65.0) verticalMode = true
        }

        return if (verticalMode) {
            SensorManager.remapCoordinateSystem(
                screenAdjustedMatrix, SensorManager.AXIS_X, SensorManager.AXIS_Z, verticalMatrix
            )
            SensorManager.getOrientation(verticalMatrix, orientationAngles)
            Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
        } else {
            Math.toDegrees(orientationAngles[0].toDouble()).toFloat()
        }
    }

    private companion object {
        const val MAX_ANCHOR_UPDATE_RATE_DPS = 100f
    }
}
