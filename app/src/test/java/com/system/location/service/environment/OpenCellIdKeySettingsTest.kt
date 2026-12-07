package com.system.location.service.environment

import com.system.location.service.R
import com.system.location.service.ui.environment.lookupMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenCellIdKeySettingsTest {
    @Test fun customKeyTakesPriorityAndClearingItRestoresThePreset() {
        val custom = OpenCellIdKeySettings.select("custom", "preset")
        assertEquals("custom", custom?.value)
        assertEquals(OpenCellIdKeySource.CUSTOM, custom?.source)

        val preset = OpenCellIdKeySettings.select(null, "preset")
        assertEquals("preset", preset?.value)
        assertEquals(OpenCellIdKeySource.BUILT_IN, preset?.source)
        assertNull(OpenCellIdKeySettings.select("", ""))
    }

    @Test fun quotaMessagesNameTheKeyActuallyUsed() {
        assertEquals(R.string.nearby_cells_builtin_quota,
            lookupMessage(NearbyLookupIssue.QUOTA, OpenCellIdKeySource.BUILT_IN))
        assertEquals(R.string.nearby_cells_quota,
            lookupMessage(NearbyLookupIssue.QUOTA, OpenCellIdKeySource.CUSTOM))
        assertEquals(R.string.nearby_cells_builtin_denied,
            lookupMessage(NearbyLookupIssue.ACCESS_DENIED, OpenCellIdKeySource.BUILT_IN))
        assertEquals(R.string.nearby_cells_network_error,
            lookupMessage(NearbyLookupIssue.NETWORK, OpenCellIdKeySource.BUILT_IN))
    }
}
