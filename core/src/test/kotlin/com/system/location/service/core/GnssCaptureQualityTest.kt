package com.system.location.service.core

import com.system.location.service.core.gnss.CaptureIssue
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.core.gnss.*
import org.junit.Assert.*
import org.junit.Test

class GnssCaptureQualityTest {
    private fun capture() = GnssCapture(deviceModel = "receiver", osVersion = "os",
        startedAtMillis = 1000, endedAtMillis = 61000,
        frames = (0..60).map { index -> GnssObservationFrame(1000L + index * 1000,
            observer = Wgs84(31.0, 121.0), satellites = listOf(
                GnssSatellite(Constellation.GPS, 1, 30f, 100f, 35f, true, true, true))) })

    @Test fun validCaptureHasAnExplicitEligibilityResult() {
        assertTrue(GnssCaptureValidator.validate(capture(), 62000).eligible)
    }

    @Test fun sparseStaleOrUnlocatedEvidenceCannotDriveSimulation() {
        assertFalse(GnssCaptureValidator.validate(capture().copy(frames = capture().frames.take(1)), 62000).eligible)
        assertFalse(GnssCaptureValidator.validate(capture(), 62000 + GnssCaptureValidator.MAX_AGE_MILLIS).eligible)
        assertFalse(GnssCaptureValidator.validate(capture().copy(frames = capture().frames.map { it.copy(observer = null) }), 62000).eligible)
    }

    @Test fun zeroCn0StatusPlaceholdersCannotCreateAReplayProfile() {
        val noSignal = capture().copy(frames = capture().frames.map { frame ->
            frame.copy(satellites = frame.satellites.map { it.copy(cn0DbHz = 0f) })
        })
        val quality = GnssCaptureValidator.validate(noSignal, 62000)
        assertFalse(quality.eligible)
        assertTrue(CaptureIssue.WINDOW in quality.issues)
        assertFalse("Coordinates exist; missing signal must not be reported as missing position",
            quality.issues.any { it == CaptureIssue.OBSERVER || it == CaptureIssue.SYNC })
    }

    @Test fun coordinatesOnZeroSignalFramesCannotAuthorizeUnlocatedSignalFrames() {
        val original = capture()
        val unpaired = original.copy(frames = original.frames.mapIndexed { index, frame ->
            if (index < 40) frame.copy(observer = null)
            else frame.copy(satellites = frame.satellites.map { it.copy(cn0DbHz = 0f) })
        })
        val quality = GnssCaptureValidator.validate(unpaired, 62000)
        assertFalse(quality.eligible)
        assertTrue(quality.issues.contains(CaptureIssue.SYNC))
        assertFalse(quality.issues.contains(CaptureIssue.OBSERVER))
        val absent = original.copy(frames = original.frames.map { it.copy(observer = null) })
        assertTrue(GnssCaptureValidator.validate(absent, 62000).issues.contains(CaptureIssue.OBSERVER))
    }

    @Test fun correlatedRepeatsDoNotCreateFalsePrecisionInShortCaptures() {
        val short = capture().frames.take(5)
        val profile = GnssObservationProfileBuilder.build(short, "device", "os").constellations.single()
        assertEquals(0.0, profile.ratioConfidenceLow, 0.0)
        assertEquals(1.0, profile.ratioConfidenceHigh, 0.0)
    }
}
