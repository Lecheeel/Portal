package com.system.location.service.ui

import org.junit.Assert.*
import org.junit.Test

class HeadingTest {
    @Test fun joystickTracksCirclesAcrossNorthAndSettlesAfterRelease() {
        for (step in listOf(8, 16)) {
            var angle = 0f
            for (ms in step..6000 step step) {
                val goal = (ms * 360f / 1500f) % 360f
                angle = advanceHeading(angle, goal, step.toFloat(), manual = true)
                assertTrue(kotlin.math.abs(headingDelta(angle.toDouble(), goal.toDouble())) < 3.0)
            }
            repeat(10) { angle = advanceHeading(angle, 0f, step.toFloat(), manual = true) }
            assertEquals(0f, angle)
        }
    }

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
