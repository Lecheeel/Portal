package com.system.location.service.ui

/** Signed shortest turn, including crossings of north. */
internal fun headingDelta(from: Double, to: Double): Double = ((to - from) % 360 + 540) % 360 - 180

internal fun advanceHeading(current: Float, target: Float, elapsedMs: Float, manual: Boolean = false): Float {
    val delta = headingDelta(current.toDouble(), target.toDouble())
    if (kotlin.math.abs(delta) < 0.25) return target
    val timeConstantMs = if (manual) 12.0 else 32.0
    val fraction = 1 - kotlin.math.exp(-elapsedMs / timeConstantMs)
    return ((current + delta * fraction + 360) % 360).toFloat()
}
