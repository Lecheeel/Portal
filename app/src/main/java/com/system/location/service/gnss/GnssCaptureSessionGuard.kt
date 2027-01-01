package com.system.location.service.gnss

import com.system.location.service.R

internal data class GnssCaptureSystemState(val instance: String, val generation: Long, val active: Boolean) {
    init { require(instance.isNotBlank() && instance.length <= 256 && generation >= 0) }
}

/** Reject a window if even a complete local/remote simulation session occurred between polls. */
internal class GnssCaptureSessionGuard(
    private val localStartGeneration: Long,
    localActive: Boolean,
    systemRequired: Boolean,
    private val systemState: GnssCaptureSystemState?,
    private val label: (Int) -> String,
) {
    init {
        require(localStartGeneration >= 0)
        check(!localActive) { label(R.string.collect_stop) }
        check(!systemRequired || systemState != null) { label(R.string.collect_check) }
        check(systemState?.active != true) { label(R.string.collect_system_stop) }
    }

    fun checkLocal(generation: Long, active: Boolean) {
        check(!active && generation == localStartGeneration) { label(R.string.collect_discard) }
    }

    fun checkSystem(current: GnssCaptureSystemState?) {
        check(current == systemState) { label(R.string.collect_changed) }
    }
}
