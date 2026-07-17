package com.bludood.blucompass.sensor

import kotlin.math.abs

/**
 * Adaptive exponential low-pass filter for compass headings.
 *
 * The rotation vector sensor is already fairly stable, but the last degree or
 * two of jitter is very visible on a compass dial. A fixed low-pass filter
 * either lags when the user turns quickly or jitters when they hold still, so
 * the smoothing factor scales with the size of the error: near-stationary
 * readings are heavily smoothed, large turns are tracked almost immediately.
 *
 * The output is a *continuous* (unwrapped) angle rather than 0..360 so the UI
 * can rotate the dial through north without a 360-degree spin-back.
 */
class HeadingFilter(
    private val minAlpha: Float = 0.015f,
    private val maxAlpha: Float = 0.35f,
    private val gainPerDegree: Float = 0.01f,
) {
    private var initialized = false
    private var heading = 0f

    /** Feeds a raw azimuth in degrees and returns the smoothed continuous heading. */
    fun update(rawDegrees: Float): Float {
        val target = normalize(rawDegrees)
        if (!initialized) {
            heading = target
            initialized = true
            return heading
        }
        val delta = shortestDelta(normalize(heading), target)
        val alpha = (minAlpha + abs(delta) * gainPerDegree).coerceAtMost(maxAlpha)
        heading += alpha * delta
        return heading
    }

    /** Forgets history so the next reading snaps instantly (e.g. after resume). */
    fun reset() {
        initialized = false
    }

    companion object {
        /** Maps any angle into [0, 360). */
        fun normalize(degrees: Float): Float = ((degrees % 360f) + 360f) % 360f

        /** Signed shortest rotation from one angle to another, in [-180, 180). */
        fun shortestDelta(fromDegrees: Float, toDegrees: Float): Float {
            val diff = normalize(toDegrees - fromDegrees)
            return if (diff >= 180f) diff - 360f else diff
        }
    }
}
