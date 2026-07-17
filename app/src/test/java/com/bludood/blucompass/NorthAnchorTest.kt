package com.bludood.blucompass

import com.bludood.blucompass.sensor.HeadingFilter
import com.bludood.blucompass.sensor.NorthAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class NorthAnchorTest {

    @Test
    fun `first measurement snaps immediately`() {
        val anchor = NorthAnchor()
        assertEquals(42f, anchor.update(42f, magnetometerTrusted = true), 0.001f)
        assertEquals(0f, anchor.confidence, 0.001f)
    }

    @Test
    fun `consistent measurements build confidence`() {
        val anchor = NorthAnchor()
        repeat(300) { anchor.update(90f, magnetometerTrusted = true) }
        assertTrue("confidence should be high, got ${anchor.confidence}", anchor.confidence > 0.9f)
        assertEquals(90f, anchor.offsetDegrees, 0.5f)
    }

    @Test
    fun `high confidence damps magnetometer noise harder than low confidence`() {
        val noise = { rng: Random -> (rng.nextFloat() - 0.5f) * 6f } // +/- 3 degrees

        // Fresh anchor: one noisy sample moves the estimate noticeably.
        val fresh = NorthAnchor()
        fresh.update(90f, magnetometerTrusted = true)
        fresh.update(93f, magnetometerTrusted = true)
        val freshStep = abs(HeadingFilter.shortestDelta(90f, fresh.offsetDegrees))

        // Locked-on anchor: the same disturbance barely registers.
        val locked = NorthAnchor()
        val rng = Random(7)
        repeat(500) { locked.update(90f + noise(rng), magnetometerTrusted = true) }
        val before = locked.offsetDegrees
        locked.update(93f, magnetometerTrusted = true)
        val lockedStep = abs(HeadingFilter.shortestDelta(before, locked.offsetDegrees))

        assertTrue(
            "locked step ($lockedStep) should be far smaller than fresh step ($freshStep)",
            lockedStep < freshStep / 5f,
        )
    }

    @Test
    fun `persistent disagreement drains confidence and reconverges`() {
        val anchor = NorthAnchor()
        repeat(300) { anchor.update(90f, magnetometerTrusted = true) }
        assertTrue(anchor.confidence > 0.9f)

        // North genuinely moved (e.g. gyro reference shifted) by 40 degrees.
        repeat(600) { anchor.update(130f, magnetometerTrusted = true) }
        assertEquals(130f, anchor.offsetDegrees, 1.5f)
    }

    @Test
    fun `untrusted magnetometer neither builds confidence nor drags the estimate`() {
        val anchor = NorthAnchor()
        anchor.update(90f, magnetometerTrusted = true)
        repeat(100) { anchor.update(150f, magnetometerTrusted = false) }
        assertEquals(0f, anchor.confidence, 0.001f)
        assertTrue(
            "estimate should move only reluctantly on bad data, got ${anchor.offsetDegrees}",
            abs(HeadingFilter.shortestDelta(90f, anchor.offsetDegrees)) < 55f,
        )
    }

    @Test
    fun `handles wrap-around near north`() {
        val anchor = NorthAnchor()
        anchor.update(359f, magnetometerTrusted = true)
        repeat(300) { anchor.update(1f, magnetometerTrusted = true) }
        val distance = abs(HeadingFilter.shortestDelta(anchor.offsetDegrees, 1f))
        assertTrue("should settle near 1 degree, got ${anchor.offsetDegrees}", distance < 1f)
    }
}
