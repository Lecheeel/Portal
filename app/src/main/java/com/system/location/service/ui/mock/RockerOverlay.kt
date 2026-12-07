package com.system.location.service.ui.mock

import android.content.Context
import android.content.SharedPreferences
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.system.location.service.LocationServiceApp
import com.system.location.service.R
import com.system.location.service.android.widget.RockerView
import com.system.location.service.android.window.OverlayUtils
import com.system.location.service.core.backend.BackendResult
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.runtime.RuntimePhase
import com.system.location.service.data.persistence.StepSimulationPreferences
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.ext.speed
import com.system.location.service.runtime.ScenarioRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Main-thread owner of the overlay, independent of navigation and playback lifetime. */
object RockerOverlay {
    private val context get() = LocationServiceApp.appContext
    private val preferences get() = context.getSharedPreferences("rocker_overlay", Context.MODE_PRIVATE)
    const val DEFAULT_OPACITY = 85
    const val MIN_OPACITY = 25
    private const val OPACITY_KEY = "opacity_percent"
    private val savedOpacity by lazy {
        MutableStateFlow(((preferences.all[OPACITY_KEY] as? Int) ?: DEFAULT_OPACITY).coerceIn(MIN_OPACITY, 100))
    }
    val opacity by lazy { savedOpacity.asStateFlow() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var rocker: Rocker? = null
    private var observing = false
    private var overlayNightMode: Int? = null
    private var moving = false
    private var locked = false
    private var bearing = 0.0
    private var strength = 0.0
    private var stepUpdating = false
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "speed" || key == null) scope.launch { updateSpeedState() }
        if (key == null || key in StepSimulationPreferences.keys) scope.launch { updateStepState() }
    }
    val isEnabled get() = preferences.getBoolean("enabled", true)
    var isVisible by mutableStateOf(false)
        private set

    private fun overlayContext(): Context {
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val displayContext = context.createDisplayContext(display)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            displayContext.createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        } else {
            displayContext
        }
    }

    fun refresh(): Boolean {
        if (!isEnabled || !OverlayUtils.hasOverlayPermissions(context)) {
            moving = false
            locked = false
            publishMotion()
            rocker?.hide()
            isVisible = false
            return false
        }
        val nightMode = context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
        if (rocker != null && overlayNightMode != nightMode) {
            moving = false
            locked = false
            publishMotion()
            rocker?.hide()
            isVisible = false
            rocker = null
        }
        overlayNightMode = nightMode
        if (!observing) {
            observing = true
            context.sharedPrefs.registerOnSharedPreferenceChangeListener(preferenceListener)
            scope.launch {
                ScenarioRuntime.state.map { Triple(it.phase, it.scenarioId, it.startedAt) }
                    .distinctUntilChanged().collect {
                        moving = false
                        locked = false
                        if (it.first == RuntimePhase.PAUSED) publishMotion()
                        rocker?.resetMovement()
                        updatePlaybackState()
                    }
            }
            scope.launch {
                ScenarioRuntime.state.map { Triple(it.phase, it.routeId, it.configuredSpeedMps) }
                    .distinctUntilChanged().collect { updateSpeedState() }
            }
            scope.launch {
                ScenarioRuntime.state.map { it.backend }.distinctUntilChanged().collect { updateStepState() }
            }
        }
        return try {
            val window = rocker ?: Rocker(ContextThemeWrapper(overlayContext(), R.style.AppTheme)).also { view ->
                rocker = view
                view.onSpeedChanged = { speed ->
                    val change = ScenarioRuntime.setSpeed(speed, overrideRouteSpeed = true)
                    scope.launch {
                        if (!change.await()) {
                            updateSpeedState()
                            Toast.makeText(context, R.string.overlay_speed_failed, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                view.onStepSimulationChanged = ::setStepSimulation
                view.setRockerListener(object : RockerView.Companion.OnMoveListener {
                    override fun onStarted() {
                        bearing = ScenarioRuntime.state.value.sample?.bearing?.toDouble() ?: bearing
                        moving = true
                    }
                    override fun onAngle(angle: Double) {
                        bearing = angle
                        publishMotion()
                    }
                    override fun onStrength(strength: Double) { this@RockerOverlay.strength = strength }
                    override fun onLockChanged(isLocked: Boolean) { locked = isLocked }
                    override fun onFinished() {
                        if (!locked) {
                            moving = false
                            publishMotion()
                        }
                    }
                })
            }
            updatePlaybackState()
            updateSpeedState()
            updateStepState()
            window.setOpacity(savedOpacity.value)
            window.show()
            isVisible = window.isStart
            true
        } catch (error: RuntimeException) {
            Log.e("RockerOverlay", "Unable to show floating rocker", error)
            false
        }
    }

    fun setEnabled(enabled: Boolean): Boolean {
        preferences.edit().putBoolean("enabled", enabled).apply()
        if (enabled) return refresh()
        moving = false
        locked = false
        publishMotion()
        rocker?.hide()
        isVisible = false
        return true
    }

    fun setOpacity(percent: Int) {
        val value = percent.coerceIn(MIN_OPACITY, 100)
        if (savedOpacity.value == value) return
        preferences.edit().putInt(OPACITY_KEY, value).apply()
        savedOpacity.value = value
        rocker?.setOpacity(value)
    }

    private fun publishMotion() {
        val state = ScenarioRuntime.state.value
        if (state.routeId == null && state.phase in setOf(RuntimePhase.RUNNING, RuntimePhase.PAUSED)) {
            ScenarioRuntime.motion(bearing, moving, strength)
        }
    }

    private fun updatePlaybackState() {
        val state = ScenarioRuntime.state.value
        rocker?.setPlaybackState(state.phase, state.routeId != null, state.holdingPosition)
    }

    private fun updateSpeedState() {
        val state = ScenarioRuntime.state.value
        rocker?.setSpeedState(state.isActive && state.routeId != null,
            if (state.isActive) state.configuredSpeedMps ?: context.speed else context.speed)
    }

    private fun updateStepState() {
        val supported = ScenarioRuntime.state.value.backend != BackendType.MOCK_PROVIDER
        val enabled = supported && StepSimulationPreferences.read(context.sharedPrefs.all).enabled
        rocker?.setStepSimulationState(enabled, supported && !stepUpdating)
    }

    private fun setStepSimulation(enabled: Boolean) {
        if (stepUpdating || ScenarioRuntime.state.value.backend == BackendType.MOCK_PROVIDER) return
        stepUpdating = true
        updateStepState()
        scope.launch {
            try {
                val result = ScenarioRuntime.updateStepSimulation { it.copy(enabled = enabled) }.await()
                when (result) {
                    is BackendResult.Failure ->
                        Toast.makeText(context, "${result.reason}\n${result.suggestion}", Toast.LENGTH_LONG).show()
                    BackendResult.Success ->
                        Toast.makeText(context, if (enabled) R.string.overlay_steps_enabled
                            else R.string.overlay_steps_disabled, Toast.LENGTH_SHORT).show()
                }
            } finally {
                stepUpdating = false
                updateStepState()
            }
        }
    }
}
