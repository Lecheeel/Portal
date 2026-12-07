package com.system.location.service.core

import com.system.location.service.core.environment.CellTower
import com.system.location.service.core.environment.CellType
import com.system.location.service.core.environment.NearbyCellArea
import com.system.location.service.core.environment.NearbyCellSnapshot
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.core.runtime.PreparedRuntimeConfiguration
import com.system.location.service.core.runtime.RuntimeSnapshot
import com.system.location.service.core.runtime.RuntimeStart
import com.system.location.service.core.runtime.RuntimeTransfer
import com.system.location.service.core.runtime.RuntimeTransferWire
import java.util.zip.GZIPInputStream
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyCellsTest {
    private val target = Wgs84(35.681, 139.767)
    private val area = NearbyCellArea.at(target)
    private val primary = CellTower(CellType.LTE, 440, 10, 123, 456, rsrp = -92, mncDigits = 2)

    @Test fun selectsOneServingCellAndKeepsOnlyCompatibleNeighbors() {
        val neighbor = primary.copy(cellId = 457, registered = true)
        val selected = NearbyCellSnapshot.select(area, primary,
            listOf(neighbor, neighbor, primary, primary.copy(mnc = 20), primary.copy(type = CellType.NR)))

        assertEquals(listOf(456L, 457L), selected.cells.map { it.cellId })
        assertEquals(listOf(true, false), selected.cells.map { it.registered })
        assertEquals(selected.cells, selected.cellsAt(target))
        assertNull(selected.cellsAt(Wgs84(31.23, 121.47)))
    }

    @Test fun datelineCacheBoundsCoverBothSides() {
        val east = Wgs84(-17.6, 179.999)
        val west = Wgs84(-17.6, -179.999)
        val bounds = NearbyCellArea.at(east).queryBounds()
        assertEquals(2, bounds.size)
        assertTrue(bounds.any { east in it })
        assertTrue(bounds.any { west in it })
        assertEquals(NearbyCellArea.at(Wgs84(90.0, -180.0)), NearbyCellArea.at(Wgs84(90.0, 180.0)))
    }

    @Test fun lookupFitsOpenCellIdAreaLimitAtTheEquator() {
        val point = Wgs84(0.005, 0.005)
        val bounds = NearbyCellArea.at(point).queryBounds().single()
        val maxMetersPerDegree = 112_000
        val width = (bounds.east - bounds.west) * maxMetersPerDegree
        val height = (bounds.north - bounds.south) * maxMetersPerDegree
        assertTrue(width * height < 4_000_000)
        assertTrue(point in bounds)
    }

    @Test fun oldSerializedSelectionKeepsItsOriginalCoordinateArea() {
        val legacy = Json.decodeFromString(NearbyCellArea.serializer(), """{"row":6284,"column":15988}""")
        val selected = NearbyCellSnapshot.select(legacy, primary, emptyList())
        assertEquals(selected.cells, selected.cellsAt(target))
        assertNull(selected.cellsAt(Wgs84(31.23, 121.47)))
    }

    @Test fun configurationPreservesUnrelatedStateAndClearsOnNewSession() {
        val selected = NearbyCellSnapshot.select(area, primary, emptyList())
        val initial = RuntimeSnapshot(environmentVersion = 12)
        val configured = PreparedRuntimeConfiguration.prepare(mapOf(
            "nearby_cells_json" to Json.encodeToString(NearbyCellSnapshot.serializer(), selected),
        )).applyTo(initial)
        assertEquals(selected, configured.nearbyCells)
        assertEquals(initial.environmentVersion, configured.environmentVersion)
        assertEquals(selected, PreparedRuntimeConfiguration.prepare(emptyMap()).applyTo(configured).nearbyCells)
        assertNull(PreparedRuntimeConfiguration.prepare(mapOf("nearby_cells_json" to null))
            .applyTo(configured).nearbyCells)
        assertNull(RuntimeStart(target).applyTo(configured).nearbyCells)
        assertThrows(IllegalArgumentException::class.java) {
            NearbyCellSnapshot(area, listOf(primary.copy(registered = true), primary.copy(mnc = 1)))
        }
    }

    @Test fun anInactiveSelectionDoesNotChangeTheExistingPeerWireShape() {
        val inactive = RuntimeTransfer(RuntimeSnapshot(), false)
        val encoded = RuntimeTransferWire.encode(inactive)
        val raw = GZIPInputStream(encoded.inputStream()).bufferedReader().use { it.readText() }
        assertFalse(raw.contains("nearbyCells"))

        val selected = NearbyCellSnapshot.select(area, primary, emptyList())
        val active = inactive.copy(state = inactive.state.copy(nearbyCells = selected))
        assertEquals(active, RuntimeTransferWire.decode(RuntimeTransferWire.encode(active)))
    }
}
