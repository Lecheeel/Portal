package com.system.location.service.core.environment

/** Selects an optional capacity override while leaving all other battery properties untouched. */
object BatteryLevelPolicy {
    fun reportedCapacity(
        propertyId: Int,
        capacityPropertyId: Int,
        enabled: Boolean,
        targetSelected: Boolean,
        level: Int,
    ): Int? = level.takeIf {
        enabled && targetSelected && propertyId == capacityPropertyId && it in 0..100
    }
}
