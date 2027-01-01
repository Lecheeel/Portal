package com.system.location.service.environment

import org.junit.Assert.*
import org.junit.Test

class CaptureSelectionTest {
    @Test fun beaconAndDeviceFiltersPartitionTheScan() {
        val devices = setOf(CaptureData.BLUETOOTH)
        val beacons = setOf(CaptureData.BEACONS)
        val apple = ByteArray(23).apply { this[0] = 2; this[1] = 21 }
        assertTrue(devices.acceptsBle(null, false))
        assertFalse(devices.acceptsBle(apple, false))
        assertFalse(devices.acceptsBle(null, true))
        assertTrue(beacons.acceptsBle(apple, false))
        assertFalse(beacons.acceptsBle(apple.copyOf(2), false))
        assertTrue(beacons.acceptsBle(null, true))
        assertFalse(setOf(CaptureData.GNSS).acceptsBle(null, false))
        assertFalse(CaptureData.GNSS in CaptureData.wireless)
    }
}
