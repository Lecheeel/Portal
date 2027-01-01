package com.system.location.service.ui.viewmodel

import com.system.location.service.R
import android.location.LocationManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.system.location.service.LocationServiceApp
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.core.runtime.RuntimePhase
import com.system.location.service.core.scenario.*
import com.system.location.service.ext.*
import com.system.location.service.runtime.ScenarioRuntime
import com.system.location.service.ui.mock.HistoricalLocation
import com.system.location.service.ui.mock.HistoricalRoute
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import com.system.location.service.data.repository.LibraryRepositories
import com.system.location.service.core.repository.SavedLocation

/** UI selections and event dispatch only. The service owns the running frozen scene. */
class MockServiceViewModel : ViewModel() {
    private val localized get() = androidx.core.content.ContextCompat.getContextForLanguage(LocationServiceApp.appContext)
    var locationManager: LocationManager? = null
    var selectedLocation: HistoricalLocation? = null
    var selectedRoute: HistoricalRoute? = null
    val runtimeState = ScenarioRuntime.state
    private fun profile() = with(LocationServiceApp.appContext) {
        movementProfile()
    }
    suspend fun startPoint(point: Pair<Double, Double>, name: String = ""): Boolean {
        return ScenarioRuntime.start(Scenario(UUID.randomUUID().toString(), name.ifBlank { localized.getString(R.string.map_point_scene) },
            point = Wgs84(point.first, point.second), profile = profile())).await()
    }
    suspend fun startRoute(route: HistoricalRoute): Boolean {
        val id = route.id
        return ScenarioRuntime.start(Scenario(id, route.name,
            route = Route(id, route.name, route.route.map { Wgs84(it.first, it.second) }), mode = route.mode, profile = profile())).await()
    }
    suspend fun stopScenario() = ScenarioRuntime.stop().await()
    fun pauseScenario() { ScenarioRuntime.pause() }
    fun resumeScenario() { ScenarioRuntime.resume() }
    fun isServiceStart() = runtimeState.value.isActive
    fun isPaused() = runtimeState.value.phase == RuntimePhase.PAUSED
    fun failureMessage() = runtimeState.value.error?.let { "${it.stage}: ${it.reason}\n${it.suggestion}" } ?: localized.getString(R.string.map_scene_failed)
    fun saveLocation(name: String, address: String, latitude: Double, longitude: Double) = viewModelScope.async(Dispatchers.IO) {
        runCatching {
            LibraryRepositories.ensureMigrated()
            LibraryRepositories.locations.create(SavedLocation(UUID.randomUUID().toString(), name, Wgs84(latitude, longitude), address))
        }
    }
}
