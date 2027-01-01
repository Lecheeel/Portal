package com.system.location.service.ui

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import com.system.location.service.R
import android.os.SystemClock
import android.widget.TextView
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.runtime.RuntimePhase
import com.system.location.service.core.runtime.RuntimeState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Limit sample-only redraws to 5 Hz; lifecycle, backend, errors and capabilities remain immediate. */
fun Flow<RuntimeState>.displayStates(): Flow<RuntimeState> = flow {
    var previous: RuntimeState? = null
    var lastRender = 0L
    collect { state ->
        val old = previous
        val now = SystemClock.uptimeMillis()
        val controlsChanged = old == null || old.phase != state.phase || old.backend != state.backend ||
            old.scenarioId != state.scenarioId || old.scenarioName != state.scenarioName ||
            old.routeId != state.routeId || old.error != state.error || old.capabilities != state.capabilities ||
            old.configuredSpeedMps != state.configuredSpeedMps
        if (controlsChanged || now - lastRender >= 200L) {
            previous = state
            lastRender = now
            emit(state)
        }
    }
}

fun TextView.setTextIfChanged(value: CharSequence) {
    if (!android.text.TextUtils.equals(text, value)) text = value
}

@StringRes
private fun RuntimePhase.labelRes(): Int = when (this) {
    RuntimePhase.IDLE -> R.string.phase_idle
    RuntimePhase.PREPARING -> R.string.phase_preparing
    RuntimePhase.READY -> R.string.phase_ready
    RuntimePhase.RUNNING -> R.string.phase_running
    RuntimePhase.PAUSED -> R.string.overlay_paused
    RuntimePhase.HOLDING -> R.string.phase_end
    RuntimePhase.STOPPING -> R.string.phase_stopping
    RuntimePhase.STOPPED -> R.string.phase_stopped
    RuntimePhase.ERROR -> R.string.phase_error
}

@Composable
fun RuntimeState.displayLabel(): String = stringResource(labelRes())

@StringRes
internal fun RuntimeState.labelRes(): Int = when {
    phase != RuntimePhase.HOLDING -> phase.labelRes()
    holdingPosition == com.system.location.service.core.runtime.RouteEndPosition.START -> R.string.phase_start
    else -> R.string.phase_end
}

fun BackendType.displayLabel(): String = when (this) {
    BackendType.MOCK_PROVIDER -> "APP"
    BackendType.XPOSED, BackendType.NATIVE -> "System"
}
