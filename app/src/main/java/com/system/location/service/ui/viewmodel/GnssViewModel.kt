package com.system.location.service.ui.viewmodel

import androidx.core.content.ContextCompat
import com.system.location.service.R
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.system.location.service.ext.*
import com.system.location.service.runtime.ScenarioRuntime
import com.system.location.service.gnss.gnssReplayOnStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class GnssUiState(
    val running: Boolean = false,
    val busy: Boolean = false,
    val geofence: Boolean = true,
    val fromLocation: Boolean = true,
    val nmea: Boolean = true,
    val message: String? = null,
)

enum class GnssSetting { GEOFENCE, FROM_LOCATION, NMEA }

/** Owns control commands and saved preferences independently of the satellite tab's composition. */
class GnssViewModel(application: Application) : AndroidViewModel(application) {
    private val localized get() = ContextCompat.getContextForLanguage(getApplication<Application>())
    private val mutableState = MutableStateFlow(readPreferences())
    val state = mutableState.asStateFlow()

    private fun readPreferences() = getApplication<Application>().let { context ->
        GnssUiState(geofence = context.enableRequestGeofence, fromLocation = context.enableGetFromLocation,
            nmea = context.enableNMEA)
    }

    suspend fun refresh() {
        if (state.value.busy) return
        val running = ScenarioRuntime.gnssMockRunning()
        // A command may have begun while the query was suspended.
        if (!state.value.busy) mutableState.value = readPreferences().copy(running = running)
    }

    fun toggle() {
        if (state.value.busy) return
        val enabled = !state.value.running
        runCommand {
            val accepted = ScenarioRuntime.setGnssMock(enabled).await()
            if (accepted) getApplication<Application>().gnssReplayOnStart = enabled
            mutableState.value = state.value.copy(
                running = ScenarioRuntime.gnssMockRunning(),
                message = if (accepted) null else localized.getString(R.string.capture_module),
            )
        }
    }

    fun setPreference(setting: GnssSetting, enabled: Boolean) {
        if (state.value.busy) return
        val context = getApplication<Application>()
        when (setting) {
            GnssSetting.GEOFENCE -> context.enableRequestGeofence = enabled
            GnssSetting.FROM_LOCATION -> context.enableGetFromLocation = enabled
            GnssSetting.NMEA -> context.enableNMEA = enabled
        }
        mutableState.value = readPreferences().copy(running = state.value.running)
        runCommand {
            val applied = ScenarioRuntime.applyConfigNow()
            mutableState.value = state.value.copy(running = ScenarioRuntime.gnssMockRunning(), message = if (applied) localized.getString(R.string.capture_applied)
                else localized.getString(R.string.capture_next))
        }
    }

    private fun runCommand(action: suspend () -> Unit) {
        mutableState.value = state.value.copy(busy = true, message = null)
        viewModelScope.launch {
            try { action() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { mutableState.value = state.value.copy(message = error.message ?: localized.getString(R.string.capture_operation)) }
            finally { mutableState.value = state.value.copy(busy = false) }
        }
    }
}
