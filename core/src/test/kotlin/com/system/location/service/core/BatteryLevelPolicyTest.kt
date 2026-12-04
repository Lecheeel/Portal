package com.system.location.service.core

import com.system.location.service.core.environment.BatteryLevelPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryLevelPolicyTest {
    @Test
    fun overridesOnlyCapacityForEnabledSelectedTargets() {
        assertEquals(0, BatteryLevelPolicy.reportedCapacity(4, 4, enabled = true, targetSelected = true, level = 0))
        assertEquals(100, BatteryLevelPolicy.reportedCapacity(4, 4, enabled = true, targetSelected = true, level = 100))
        assertNull(BatteryLevelPolicy.reportedCapacity(1, 4, enabled = true, targetSelected = true, level = 40))
        assertNull(BatteryLevelPolicy.reportedCapacity(4, 4, enabled = false, targetSelected = true, level = 40))
        assertNull(BatteryLevelPolicy.reportedCapacity(4, 4, enabled = true, targetSelected = false, level = 40))
        assertNull(BatteryLevelPolicy.reportedCapacity(4, 4, enabled = true, targetSelected = true, level = 101))
    }
}
