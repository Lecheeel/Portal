package com.system.location.service.ui.startup

import com.system.location.service.core.backend.BackendType
import org.junit.Assert.assertEquals
import org.junit.Test

class FullBackendTest {
    @Test fun nativeRequiresCompatibleDeviceAndPackage() {
        assertEquals(BackendType.NATIVE, fullBackend(arm64 = true, packaged = true))
        assertEquals(BackendType.XPOSED, fullBackend(arm64 = true, packaged = false))
        assertEquals(BackendType.XPOSED, fullBackend(arm64 = false, packaged = true))
        assertEquals(BackendType.XPOSED, fullBackend(arm64 = false, packaged = false))
    }
}
