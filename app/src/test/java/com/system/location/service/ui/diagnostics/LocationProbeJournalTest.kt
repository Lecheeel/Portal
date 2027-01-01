package com.system.location.service.ui.diagnostics

import org.junit.Assert.*
import org.junit.Test

class LocationProbeJournalTest {
    @Test fun missingFixIsUnknownAndCannotCountAsNonMock() {
        val journal = LocationProbeJournal()
        journal.receive("lastKnown/gps", null, 100, "No sample")
        assertEquals(0, journal.sampleCount)
        assertEquals(0, journal.nonMockCount)
        assertTrue(journal.report("Summary").contains("No sample"))
    }
    @Test fun cachedAndLiveFixesRetainSourceAgeAndMockEvidence() {
        val journal = LocationProbeJournal()
        val fix = ProbeFix("gps", 25.0, 119.0, true, 1_000_000_000, 123, 3f)
        journal.receive("lastKnown/gps", fix, 6_000_000_000, "No sample")
        journal.receive("updates/gps", fix.copy(mock = false, elapsedNanos = 7_000_000_000), 6_000_000_000, "No sample")
        assertEquals(2, journal.sampleCount)
        assertEquals(1, journal.mockCount)
        assertEquals(1, journal.nonMockCount)
        assertTrue(journal.report("Summary").contains("ageMs=5000.0"))
        assertTrue(journal.report("Summary").contains("ageMs=-1000.0"))
        assertTrue(journal.report("Summary").contains("lastKnown/gps"))
        assertTrue(journal.report("Summary").contains("updates/gps"))
    }
    @Test fun boundedHistoryRetainsTotalsAndNewestEvidence() {
        val journal = LocationProbeJournal(2)
        journal.message("old", "discard me")
        journal.message("middle", "keep me")
        journal.message("latest", "keep me too")
        assertFalse(journal.report("Summary").contains("discard me"))
        assertTrue(journal.report("Summary").indexOf("latest") < journal.report("Summary").indexOf("middle"))
    }
}
