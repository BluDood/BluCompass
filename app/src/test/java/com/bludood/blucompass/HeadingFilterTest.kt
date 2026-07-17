package com.bludood.blucompass

import com.bludood.blucompass.sensor.HeadingFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class HeadingFilterTest {

    @Test
    fun `first reading snaps immediately`() {
        val filter = HeadingFilter()
        assertEquals(123.4f, filter.update(123.4f), 0.001f)
    }

    @Test
    fun `normalize maps into 0 until 360`() {
        assertEquals(350f, HeadingFilter.normalize(-10f), 0.001f)
        assertEquals(5f, HeadingFilter.normalize(365f), 0.001f)
        assertEquals(0f, HeadingFilter.normalize(720f), 0.001f)
    }

    @Test
    fun `shortestDelta takes the short way across north`() {
        assertEquals(20f, HeadingFilter.shortestDelta(350f, 10f), 0.001f)
        assertEquals(-20f, HeadingFilter.shortestDelta(10f, 350f), 0.001f)
        assertEquals(0f, HeadingFilter.shortestDelta(90f, 90f), 0.001f)
    }

    @Test
    fun `crossing north does not spin the long way round`() {
        val filter = HeadingFilter()
        filter.update(355f)
        // The continuous output should move slightly past 360, not drop toward 5.
        val result = filter.update(5f)
        assertTrue("expected heading just above 355, got $result", result > 355f)
    }

    @Test
    fun `converges to a steady target`() {
        val filter = HeadingFilter()
        filter.update(0f)
        var value = 0f
        repeat(300) { value = filter.update(90f) }
        assertEquals(90f, HeadingFilter.normalize(value), 0.5f)
    }

    @Test
    fun `large errors are tracked faster than small ones`() {
        val small = HeadingFilter()
        small.update(0f)
        val smallStep = abs(small.update(2f))          // 2 degree error

        val large = HeadingFilter()
        large.update(0f)
        val largeStep = abs(HeadingFilter.shortestDelta(0f, large.update(90f))) // 90 degree error

        val smallFraction = smallStep / 2f
        val largeFraction = largeStep / 90f
        assertTrue(
            "large errors should close a bigger fraction per update",
            largeFraction > smallFraction,
        )
    }
}
