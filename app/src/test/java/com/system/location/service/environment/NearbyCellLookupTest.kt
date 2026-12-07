package com.system.location.service.environment

import com.system.location.service.core.environment.CellTower
import com.system.location.service.core.environment.CellType
import com.system.location.service.core.environment.NearbyCellArea
import com.system.location.service.core.environment.NearbyCellRecord
import com.system.location.service.core.geo.Wgs84
import java.net.URI
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyCellLookupTest {
    private val tokyo = Wgs84(35.681, 139.767)
    private val area = NearbyCellArea.at(tokyo)

    @Test fun requestsBothRadiosAndPreservesFullNrIdentity() = runBlocking {
        val requests = mutableListOf<URI>()
        val client = OpenCellIdClient { uri ->
            requests += uri
            if (uri.query.contains("radio=LTE")) """{"count":0,"cells":[]}"""
            else """{"count":1,"cells":[{"lat":35.681,"lon":139.767,"mcc":440,"mnc":10,
                "tac":123456,"cellid":49000000000,"radio":"NR","samples":9}]}"""
        }
        val cell = client.cells(area, "testing&#value").single().cell
        assertEquals(2, requests.size)
        assertTrue(requests.all {
            it.scheme == "https" && it.host == "opencellid.org" && it.path == "/cell/getInArea" &&
                it.rawQuery.contains("key=testing%26%23value")
        })
        assertEquals(CellType.NR, cell.type)
        assertEquals(49_000_000_000L, cell.cellId)
        assertEquals(123456, cell.areaCode)
        assertEquals("44010", cell.operatorNumeric)
    }

    @Test fun distinguishesEmptyDataFromAnInvalidResponse() {
        val box = area.queryBounds().single()
        assertTrue(OpenCellIdClient.decode("""{"count":0}""", box, CellType.LTE).isEmpty())
        assertEquals(NearbyLookupIssue.BAD_RESPONSE, assertThrows(NearbyLookupException::class.java) {
            OpenCellIdClient.decode("""{"error":"bad key"}""", box, CellType.LTE)
        }.issue)
        assertEquals(NearbyLookupIssue.BAD_RESPONSE, assertThrows(NearbyLookupException::class.java) {
            OpenCellIdClient.decode("""{"count":1,"cells":[{"cellid":"invalid"}]}""", box, CellType.LTE)
        }.issue)
    }

    @Test fun synthesizesStableNrForTheLocalCarrierAndKeepsSourcesSeparate() {
        val lte = CellTower(CellType.LTE, 440, 10, 144, 77, rsrp = -95, mncDigits = 2,
            pci = 10, arfcn = 1200)
        val lteRecords = listOf(NearbyCellRecord(lte, tokyo, 5))
        assertFalse(NearbyCellChoices.list(area, tokyo, lteRecords, false).any { it.modeled })
        val first = NearbyCellChoices.list(area, tokyo, lteRecords, true)
        val moved = NearbyCellChoices.list(area, Wgs84(35.682, 139.768), lteRecords, true)
        val synthetic = first.filter { it.modeled }
        assertEquals(synthetic, moved.filter { it.modeled })
        val selected = requireNotNull(NearbyCellChoices.auto(first, true, null))
        val cells = NearbyCellChoices.snapshot(area, selected, first).cells
        assertEquals(lte, first.first().cell)
        assertTrue(cells.all {
            it.type == CellType.NR && it.operatorNumeric == "44010" && it.cellId != lte.cellId &&
                it.arfcn != lte.arfcn && it.bands == listOf(77)
        })
        assertEquals(1, cells.count { it.registered })

        val knownNr = lte.copy(type = CellType.NR, cellId = 5_000_000_000, arfcn = null)
        val mixed = NearbyCellChoices.list(area, tokyo, lteRecords + NearbyCellRecord(knownNr, tokyo), true)
        val real = requireNotNull(NearbyCellChoices.auto(mixed, true, selected.id))
        assertFalse(real.modeled)
        assertEquals(listOf(knownNr.copy(registered = true)), NearbyCellChoices.snapshot(area, real, mixed).cells)
    }
}
