package com.system.location.service.ui.viewmodel

import androidx.core.content.ContextCompat
import com.system.location.service.R
import android.app.Application
import android.os.SystemClock
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.system.location.service.core.gnss.GnssObservationProfile
import com.system.location.service.core.gnss.GnssCapture
import com.system.location.service.core.gnss.GnssCapturePreview
import com.system.location.service.core.gnss.GnssCapturePreviewer
import com.system.location.service.gnss.GnssCaptureRepository
import com.system.location.service.gnss.GnssReceiverCollector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class GnssCaptureUiState(
    val loading: Boolean = true,
    val collecting: Boolean = false,
    val frames: Int = 0,
    val profile: GnssObservationProfile? = null,
    val message: String? = null,
)

class GnssCaptureViewModel(application: Application) : AndroidViewModel(application) {
    private val localized get() = ContextCompat.getContextForLanguage(getApplication<Application>())
    private val repository = GnssCaptureRepository(application)
    private val collector = GnssReceiverCollector(application)
    private val mutableState = MutableStateFlow(GnssCaptureUiState())
    val state = mutableState.asStateFlow()
    private var captureJob: Job? = null

    private val captureMutex = Mutex()
    private var previewer = GnssCapturePreviewer(null)

    init { viewModelScope.launch { reload() } }

    /** A cold flow runs only while the visible screen collects it; eligibility is reevaluated. */
    fun preview(minimumSatellites: Int): Flow<GnssCapturePreview> = flow {
        reload()
        // This process cannot survive a reboot; a visible preview session uses one boot identity.
        val bootCount = withContext(Dispatchers.IO) {
            runCatching { Settings.Global.getInt(getApplication<Application>().contentResolver,
                Settings.Global.BOOT_COUNT).takeIf { it >= 0 } }.getOrNull()
        }
        while (currentCoroutineContext().isActive) {
            val source = previewer
            emit(withContext(Dispatchers.Default) { source.current(System.currentTimeMillis(), minimumSatellites,
                SystemClock.elapsedRealtimeNanos(), bootCount) })
            delay(1000)
        }
    }

    private suspend fun accept(capture: GnssCapture?) {
        val profile = withContext(Dispatchers.Default) { capture?.profile() }
        previewer = GnssCapturePreviewer(capture)
        mutableState.value = state.value.copy(profile = profile)
    }

    private suspend fun reload() = captureMutex.withLock {
        try {
            accept(repository.load())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            previewer = GnssCapturePreviewer(null)
            mutableState.value = state.value.copy(profile = null, message = localized.getString(R.string.capture_read_error, error.message.orEmpty()))
        } finally { mutableState.value = state.value.copy(loading = false) }
    }

    fun capture() {
        if (state.value.loading || state.value.collecting) return
        mutableState.value = state.value.copy(collecting = true, frames = 0, message = null)
        captureJob = viewModelScope.launch {
            try {
                val capture = collector.capture { frames -> mutableState.value = state.value.copy(frames = frames) }
                captureMutex.withLock {
                    repository.save(capture)
                    accept(capture)
                }
                mutableState.value = state.value.copy(
                    message = localized.getString(R.string.capture_saved, capture.frames.size, capture.measurements.size, capture.navigation.size))
            } catch (cancelled: CancellationException) {
                mutableState.value = state.value.copy(message = localized.getString(R.string.capture_cancelled))
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = state.value.copy(message = error.message ?: localized.getString(R.string.capture_failed))
            } finally { mutableState.value = state.value.copy(collecting = false) }
        }
    }

    fun cancel() { captureJob?.cancel() }
}
