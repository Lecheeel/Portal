package com.system.location.service.core.gnss

/** Explicit eligibility: raw messages being present does not mean a complete ephemeris exists. */
enum class CaptureIssue { WAITING, FRAMES, WINDOW, EXPIRED, OBSERVER, SYNC, HORIZON }

data class GnssCaptureQuality(val eligible: Boolean, val issues: List<CaptureIssue>)

object GnssCaptureValidator {
    const val MIN_FRAMES = 20
    const val MIN_WINDOW_MILLIS = 30_000L
    const val MAX_AGE_MILLIS = 24 * 60 * 60 * 1000L

    fun validate(capture: GnssCapture, nowMillis: Long): GnssCaptureQuality {
        val issues = mutableListOf<CaptureIssue>()
        val usable = capture.frames.filter { it.satellites.any(::isUsableSatellite) }
        if (usable.size < MIN_FRAMES) issues += CaptureIssue.FRAMES
        if (usable.isEmpty() || usable.last().capturedAtMillis - usable.first().capturedAtMillis < MIN_WINDOW_MILLIS) {
            issues += CaptureIssue.WINDOW
        }
        if (nowMillis < capture.endedAtMillis || nowMillis - capture.endedAtMillis > MAX_AGE_MILLIS) {
            issues += CaptureIssue.EXPIRED
        }
        if (capture.frames.none { it.observer != null }) issues += CaptureIssue.OBSERVER
        else if (usable.isNotEmpty() && usable.none { it.observer != null })
            issues += CaptureIssue.SYNC
        if (capture.frames.any { it.satellites.any { satellite -> satellite.elevationDeg < 0f } }) {
            issues += CaptureIssue.HORIZON
        }
        return GnssCaptureQuality(issues.isEmpty(), issues)
    }

    /** CN0=0 is an Android placeholder, not evidence of a received signal. */
    fun isUsableSatellite(satellite: GnssSatellite): Boolean =
        satellite.elevationDeg >= 0f && satellite.azimuthDeg in 0f..<360f && satellite.cn0DbHz > 0f
}
