package com.system.location.service.ui.home

import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.environment.CellMode
import com.system.location.service.environment.NearbyCellsController.Mode
import org.junit.Assert.*
import org.junit.Test

class StartCellsTest {
    @Test fun respectsModeReplayAndExistingSelection() {
        fun suggest(backend: BackendType = BackendType.XPOSED, source: String = "AUTO",
            mode: String = "FULL_REPLAY", selected: Mode = Mode.DISABLED) = canSuggestCells(backend, source, mode, selected)
        assertTrue(suggest())
        assertTrue(suggest(BackendType.NATIVE))
        assertFalse(suggest(BackendType.MOCK_PROVIDER))
        assertFalse(suggest(source = "REPLAY"))
        assertFalse(suggest(mode = CellMode.NO_SIM_WIFI_ONLY.name))
        assertFalse(suggest(mode = CellMode.LEGACY_CDMA.name))
        assertFalse(suggest(selected = Mode.MANUAL))
        assertFalse(suggest(selected = Mode.AUTO))
    }
}
