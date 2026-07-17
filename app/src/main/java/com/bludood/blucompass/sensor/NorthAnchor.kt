package com.bludood.blucompass.sensor

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Confidence-gated estimator of the offset between the gyro frame and
 * magnetic north.
 *
 * The gyro-based game rotation vector gives a smooth, low-noise heading but
 * has an arbitrary north; the magnetometer knows where north is but is noisy.
 * This class estimates the constant between the two. While confidence is low
 * (startup, or after the magnetic environment changed) it corrects quickly to
 * lock onto north; as consecutive magnetometer readings keep agreeing it gains
 * confidence and turns the correction gain way down, leaving the gyro to do
 * the heavy lifting while the magnetometer only counteracts slow drift.
 *
 * Persistent disagreement (walking past rebar, recalibration) drains
 * confidence again so the estimate re-converges instead of being stuck.
 */
class NorthAnchor(
    private val fastGain: Float = 0.08f,
    private val slowGain: Float = 0.002f,
    private val confidenceStep: Float = 0.006f,
    private val confidenceDrop: Float = 0.03f,
    private val agreementToleranceDegrees: Float = 3.5f,
    private val disagreementThresholdDegrees: Float = 12f,
) {
    /** Current offset estimate in degrees, in [0, 360). */
    var offsetDegrees: Float = 0f
        private set

    /** 0 = still acquiring north, 1 = fully locked on. */
    var confidence: Float = 0f
        private set

    var isInitialized: Boolean = false
        private set

    /**
     * Feeds one measured gyro-to-magnetic-north offset. [magnetometerTrusted]
     * should be false while the sensor reports low/unreliable calibration so
     * bad readings neither build confidence nor drag the estimate around.
     */
    fun update(measuredOffsetDegrees: Float, magnetometerTrusted: Boolean): Float {
        if (!isInitialized) {
            offsetDegrees = HeadingFilter.normalize(measuredOffsetDegrees)
            confidence = 0f
            isInitialized = true
            return offsetDegrees
        }

        val error = HeadingFilter.shortestDelta(offsetDegrees, measuredOffsetDegrees)

        confidence = when {
            !magnetometerTrusted -> confidence
            abs(error) <= agreementToleranceDegrees -> min(1f, confidence + confidenceStep)
            abs(error) >= disagreementThresholdDegrees -> max(0f, confidence - confidenceDrop)
            else -> confidence
        }

        var gain = fastGain + (slowGain - fastGain) * confidence
        if (!magnetometerTrusted) gain *= 0.2f
        offsetDegrees = HeadingFilter.normalize(offsetDegrees + gain * error)
        return offsetDegrees
    }

    fun reset() {
        isInitialized = false
        confidence = 0f
    }
}
