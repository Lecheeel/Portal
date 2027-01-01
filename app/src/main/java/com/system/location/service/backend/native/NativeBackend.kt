package com.system.location.service.backend.native

import androidx.core.content.ContextCompat
import com.system.location.service.R
import android.content.Context
import android.location.LocationManager
import com.system.location.service.backend.xposed.XposedBackend
import com.system.location.service.core.backend.*
import com.system.location.service.core.location.LocationSample
import com.system.location.service.service.MockServiceHelper

/** Optional sensor extension around Xposed; it is not an independent location publisher. */
class NativeBackend(private val context: Context) : LocationBackend {
    private val xposed = XposedBackend(context, manageNativeSteps = false)
    private val manager = context.getSystemService(LocationManager::class.java)
    private var sensorsEnabled = false
    override val type = BackendType.NATIVE
    override suspend fun diagnose() = xposed.diagnose() + BackendDiagnostic("NATIVE", "EXPERIMENTAL",
        ContextCompat.getContextForLanguage(context).getString(R.string.native_depends, sensorsEnabled.toString()), ContextCompat.getString(context, R.string.native_symbols))
    override val capabilities get() = xposed.capabilities + mapOf(
        Capability.NATIVE to CapabilityStatus(Availability.EXPERIMENTAL, ContextCompat.getString(context, R.string.native_requirements)),
        Capability.SENSOR_SIMULATION to CapabilityStatus(Availability.EXPERIMENTAL, ContextCompat.getString(context, R.string.native_unload)))
    override suspend fun prepare(): BackendResult {
        if (!context.getSharedPreferences("scenario_runtime", Context.MODE_PRIVATE).getBoolean("native_opt_in", false))
            return BackendResult.Failure("NATIVE_OPT_IN", ContextCompat.getString(context, R.string.native_off), ContextCompat.getString(context, R.string.native_confirm))
        val connected = xposed.prepare()
        if (connected is BackendResult.Failure) return connected
        return NativeSensorSession.prepare(context, manager)
    }
    override suspend fun start(): BackendResult {
        val started = xposed.start()
        if (started is BackendResult.Failure) return started
        return NativeSensorSession.enable(context, manager, motionSensors = true).also {
            sensorsEnabled = it is BackendResult.Success
        }
    }
    override suspend fun publish(sample: LocationSample, scenarioId: String?): BackendResult {
        val published = xposed.publish(sample, scenarioId)
        if (published is BackendResult.Failure) return published
        if (!sensorsEnabled) {
            sensorsEnabled = MockServiceHelper.setNativeEnabled(manager, true)
            if (!sensorsEnabled) return BackendResult.Failure("NATIVE_ENABLE", ContextCompat.getString(context, R.string.native_unavailable), ContextCompat.getString(context, R.string.native_recheck))
        }
        return BackendResult.Success
    }
    override suspend fun pause() = xposed.pause()
    override suspend fun resume() = xposed.resume()
    override suspend fun stop(): BackendResult {
        val stopped = xposed.stop() // stop also disables native in system_server.
        if (stopped is BackendResult.Success) sensorsEnabled = false
        return stopped
    }
    override suspend fun release() = stop()
}
