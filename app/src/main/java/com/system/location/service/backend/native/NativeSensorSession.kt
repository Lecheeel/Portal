package com.system.location.service.backend.native

import androidx.core.content.ContextCompat
import com.system.location.service.R
import android.content.Context
import android.location.LocationManager
import com.system.location.service.core.backend.BackendResult
import com.system.location.service.service.MockServiceHelper

internal object NativeSensorSession {
    @Synchronized
    fun prepare(context: Context, manager: LocationManager): BackendResult {
        val status = MockServiceHelper.runtimeStatus(manager)
        if (status?.getBoolean("step_simulation_supported") != true) {
            return BackendResult.Failure("NATIVE_MODULE", ContextCompat.getString(context, R.string.native_step_settings), ContextCompat.getString(context, R.string.native_current))
        }
        if (!status.getBoolean("native_loaded")) {
            val installed = NativeLibraryInstaller.install(context)
            if (installed is BackendResult.Failure) return installed
            val loaded = try {
                MockServiceHelper.loadLibrary(manager, NativeLibraryInstaller.DESTINATION)
            } finally {
                NativeLibraryInstaller.removeInstalled()
            }
            if (loaded != "success") return BackendResult.Failure("NATIVE_LOAD",
                loaded ?: ContextCompat.getString(context, R.string.native_denied), ContextCompat.getString(context, R.string.native_check))
        }
        if (!MockServiceHelper.prepareNative(manager)) return BackendResult.Failure("NATIVE_SYMBOLS",
            ContextCompat.getString(context, R.string.native_steps_unavailable), ContextCompat.getString(context, R.string.native_switch))
        return BackendResult.Success
    }

    fun enable(context: Context, manager: LocationManager, motionSensors: Boolean): BackendResult =
        if (MockServiceHelper.setNativeEnabled(manager, true, motionSensors)) BackendResult.Success
        else BackendResult.Failure("NATIVE_ENABLE", ContextCompat.getString(context, R.string.native_sensors), ContextCompat.getString(context, R.string.system_reconnect))
}
