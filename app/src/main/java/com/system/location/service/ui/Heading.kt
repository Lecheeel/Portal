package com.system.location.service.ui

/** Signed shortest turn, including crossings of north. */
internal fun headingDelta(from: Double, to: Double): Double = ((to - from) % 360 + 540) % 360 - 180

internal fun advanceHeading(current: Float, target: Float, elapsedMs: Float): Float {
    val delta = headingDelta(current.toDouble(), target.toDouble())
    if (kotlin.math.abs(delta) < 0.25) return target
    val fraction = 1 - kotlin.math.exp(-elapsedMs / 32.0)
    return ((current + delta * fraction + 360) % 360).toFloat()
}
