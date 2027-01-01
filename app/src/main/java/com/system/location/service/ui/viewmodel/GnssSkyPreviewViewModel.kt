package com.system.location.service.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.system.location.service.core.gnss.GnssSimulationMode
import com.system.location.service.core.gnss.ReceiverGnssFrame
import com.system.location.service.core.gnss.RinexNavigationResource
import com.system.location.service.core.gnss.RinexNavigationResourceStore
import com.system.location.service.core.runtime.PreparedRuntimeConfiguration
import com.system.location.service.data.persistence.HookConfigurationPreferences
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.gnss.GnssSkyPreview
import com.system.location.service.hook.utils.FakeLoc
import com.system.location.service.runtime.ScenarioRuntime
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

data class GnssSkyPreviewState(val frame: ReceiverGnssFrame? = null)

/** Visible-screen prediction only. Does not publish or advance a receiver route. */
class GnssSkyPreviewViewModel(application: Application) : AndroidViewModel(application) {
    val state = flow {
        val engine = GnssSkyPreview()
        val file = File(application.noBackupFilesDir, "gnss/navigation-resource.json")
        val store = RinexNavigationResourceStore(file)
        var navigation: RinexNavigationResource? = null
        var previousStamp: Pair<Long, Long>? = null
        var ticksSinceRead = 30
        while (currentCoroutineContext().isActive) {
            val next = try {
                val configuration = withContext(Dispatchers.IO) {
                    val fallback = FakeLoc.runtimeSnapshots.current()
                    val stamp = file.lastModified() to file.length()
                    // Atomic replacements usually change the stamp. Also probe periodically for
                    // same-size, same-timestamp replacements; never decode a megabyte each tick.
                    if (stamp != previousStamp || ticksSinceRead >= 30) {
                        try {
                            navigation = store.load()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            navigation = navigation ?: fallback.configuration.gnssNavigation
                        }
                        previousStamp = stamp
                        ticksSinceRead = 0
                    }
                    ticksSinceRead++
                    PreparedRuntimeConfiguration.prepare(
                        HookConfigurationPreferences.readGnss(application.sharedPrefs.all, fallback)
                    ).applyTo(fallback).configuration
                }
                val runtime = ScenarioRuntime.state.value
                val sample = runtime.sample?.takeIf { runtime.isActive }
                when {
                    sample == null || configuration.gnssSimulation.mode == GnssSimulationMode.OFF ||
                        configuration.gnssSimulation.mode == GnssSimulationMode.REPLAY -> GnssSkyPreviewState()
                    else -> GnssSkyPreviewState(
                        frame = withContext(Dispatchers.Default) {
                            engine.frame(sample, configuration.minimumSatellites,
                                configuration.gnssSimulation, navigation, configuration.gnssSource,
                                System.currentTimeMillis())
                        },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Drop the previous frame when the target/configuration cannot be evaluated.
                GnssSkyPreviewState()
            }
            emit(next)
            delay(1000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 0, replayExpirationMillis = 0),
        GnssSkyPreviewState())
}
