package com.system.location.service.ui

import org.junit.Assert.*
import org.junit.Test

class HeadingTest {
    @Test fun crossesNorthInBothDirectionsAndSettles() {
        assertEquals(2.0, headingDelta(359.0, 1.0), 0.0)
        assertEquals(-2.0, headingDelta(1.0, 359.0), 0.0)
        for ((from, to) in listOf(359f to 1f, 1f to 359f)) {
            var current = from
            repeat(30) {
                current = advanceHeading(current, to, 8f)
                assertTrue(current >= 359f || current <= 1f)
            }
            assertEquals(to, current)
        }
    }

    @Test fun followsChangingTargetAtDifferentFrameRates() {
        fun advance(step: Int): Float {
            var value = 0f
            repeat(64 / step) { value = advanceHeading(value, 90f, step.toFloat()) }
            return value
        }
        assertEquals(advance(8), advance(16), 0.001f)
        var value = 0f
        repeat(240) { i ->
            val target = (i * 3 % 360).toFloat()
            value = advanceHeading(value, target, 8f)
            assertTrue(kotlin.math.abs(headingDelta(value.toDouble(), target.toDouble())) < 12)
        }
    }
}
