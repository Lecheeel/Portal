package com.system.location.service.backend.xposed

import androidx.core.content.ContextCompat
import com.system.location.service.R
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import com.system.location.service.backend.native.NativeSensorSession
import com.system.location.service.core.backend.*
import com.system.location.service.core.location.LocationSample
import com.system.location.service.core.performance.PerformanceProbe
import com.system.location.service.core.sensors.StepSimulationSettings
import com.system.location.service.data.persistence.StepSimulationPreferences
import com.system.location.service.ext.mockWifiEnabled
import com.system.location.service.ext.sensorTargetPackages
import com.system.location.service.gnss.gnssReplayOnStart
import com.system.location.service.gnss.gnssReplayProblem
import com.system.location.service.gnss.applySatelliteStartupDefaults
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.hook.security.SampleWire
import com.system.location.service.service.MockServiceHelper

/** The scenario runtime owns movement. One authenticated IPC sends each immutable fix. */
class XposedBackend(private val context: Context, private val manageNativeSteps: Boolean = true) : LocationBackend {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val publishProbe = PerformanceProbe()
    private var previousCpuMillis = 0L
    private var previousCpuWallMillis = 0L
    private var connected = false
    private var startNativeSteps = false
    override val type = BackendType.XPOSED
    override suspend fun diagnose(): List<BackendDiagnostic> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return listOf(BackendDiagnostic("XPOSED_API", "UNAVAILABLE", ContextCompat.getString(context, R.string.system_api), ContextCompat.getString(context, R.string.system_select_app)))
        }
        if (!MockServiceHelper.isServiceInit()) MockServiceHelper.tryInitService(manager)
        val status = MockServiceHelper.runtimeStatus(manager)
        connected = status?.getInt("sample_version")?.let(SampleWire::isCompatible) == true
        if (!connected) return listOf(BackendDiagnostic("REMOTE_COMMAND", "FAILED", ContextCompat.getString(context, R.string.system_disconnected), ContextCompat.getString(context, R.string.system_scope)))
        val scope = status!!.getString("hook_scope") ?: "unknown"
        val expected = status.getInt("hook_expected")
        val missing = status.getInt("hook_missing")
        val missingPoints = status.getStringArrayList("hook_missing_points").orEmpty()
        val publishSamples = status.getInt("publish_samples", 0)
        val latency = if (publishSamples > 0) {
            val p50 = status.getLong("publish_p50_nanos") / 1_000_000.0
            val p95 = status.getLong("publish_p95_nanos") / 1_000_000.0
            val max = status.getLong("publish_max_nanos") / 1_000_000.0
            BackendDiagnostic(
                "PUBLISH_LATENCY",
                if (p95 > 100.0) "WARN" else "INFO",
                "n=$publishSamples · p50=%.1f ms · p95=%.1f ms · max=%.1f ms".format(p50, p95, max),
            )
        } else null
        val appLatency = publishProbe.snapshot()?.let { stats ->
            BackendDiagnostic(
                "APP_PUBLISH_LATENCY",
                if (stats.p95Nanos > 100_000_000L) "WARN" else "INFO",
                "n=${stats.samples} · p50=%.1f ms · p95=%.1f ms · max=%.1f ms".format(
                    stats.p50Nanos / 1_000_000.0,
                    stats.p95Nanos / 1_000_000.0,
                    stats.maxNanos / 1_000_000.0,
                ),
            )
        }
        val memory = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        val runtime = Runtime.getRuntime()
        val heapUsedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val heapMaxMb = runtime.maxMemory() / (1024 * 1024)
        val appMemory = BackendDiagnostic(
            "APP_MEMORY",
            "INFO",
            "pss=${memory.totalPss / 1024} MB · heap=$heapUsedMb/$heapMaxMb MB",
        )
        val cpuMillis = android.os.Process.getElapsedCpuTime()
        val wallMillis = SystemClock.elapsedRealtime()
        val cpuPercent = if (previousCpuWallMillis > 0L && wallMillis > previousCpuWallMillis) {
            (cpuMillis - previousCpuMillis).coerceAtLeast(0L) * 100.0 / (wallMillis - previousCpuWallMillis)
        } else 0.0
        previousCpuMillis = cpuMillis
        previousCpuWallMillis = wallMillis
        val appCpu = BackendDiagnostic("APP_CPU", "INFO", "cpu=%.1f%% (since last diagnose)".format(cpuPercent))
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPercent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val batteryTemp = (batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        val battery = BackendDiagnostic(
            "BATTERY",
            "INFO",
            "level=%s · temp=%.1f°C".format(
                if (batteryPercent >= 0) "$batteryPercent%" else "unknown",
                batteryTemp,
            ),
        )
        return listOf(BackendDiagnostic("REMOTE_COMMAND", "CONNECTED", ContextCompat.getString(context, R.string.system_connected)),
            BackendDiagnostic("HOOK_SUMMARY", "INFO", "system_server：installed=${status.getInt("hook_installed")}, matched=${status.getInt("hook_matched")}, skipped=${status.getInt("hook_skipped")}, failed=${status.getInt("hook_failed")}"),
            BackendDiagnostic("HOOK_OWNERSHIP", if (missing == 0) "INFO" else "WARN",
                "scope=$scope · expected=$expected · missing=$missing" +
                    if (missingPoints.isEmpty()) "" else " · ${missingPoints.joinToString(", ")}"),
            BackendDiagnostic("LAST_PUBLISH", "INFO", ContextCompat.getContextForLanguage(context).getString(R.string.system_last, status.getLong("last_publish").toString(), status.getBoolean("is_start").toString()))) +
            listOfNotNull(latency) +
            listOfNotNull(appLatency) +
            listOf(appMemory) +
            listOf(appCpu) +
            listOf(battery) +
            status.getStringArrayList("hook_details").orEmpty().take(60).map { BackendDiagnostic("HOOK_POINT", "INFO", it) }
    }
    override val capabilities get() = Capability.entries.associateWith { capability ->
        when (capability) {
            Capability.XPOSED, Capability.GNSS_INJECTION -> CapabilityStatus(
                if (connected) Availability.AVAILABLE else Availability.REQUIRES_ACTION,
                ContextCompat.getString(context, R.string.system_scope_hint))
            Capability.BACKGROUND_PLAYBACK -> CapabilityStatus(Availability.AVAILABLE, ContextCompat.getString(context, R.string.system_service))
            Capability.SENSOR_SIMULATION -> if (StepSimulationPreferences.read(context.sharedPrefs.all).usesNative) {
                CapabilityStatus(Availability.EXPERIMENTAL, ContextCompat.getString(context, R.string.system_native_steps))
            } else CapabilityStatus(
                if (context.sensorTargetPackages.isEmpty()) Availability.REQUIRES_ACTION else Availability.EXPERIMENTAL,
                ContextCompat.getString(context, R.string.system_xposed_steps))
            else -> CapabilityStatus(Availability.UNAVAILABLE, ContextCompat.getString(context, R.string.system_unsupported))
        }
    }
    override suspend fun prepare(): BackendResult {
        startNativeSteps = false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return BackendResult.Failure("XPOSED_API", ContextCompat.getString(context, R.string.system_api), ContextCompat.getString(context, R.string.system_select_app))
        }
        MockServiceHelper.tryInitService(manager)
        connected = MockServiceHelper.isServiceInit()
        if (!connected) return checked(false, "CONNECT", ContextCompat.getString(context, R.string.system_enable_scope))
        val status = MockServiceHelper.runtimeStatus(manager)
        if (status?.getInt("sample_version")?.let(SampleWire::isCompatible) != true) {
            connected = false
            return BackendResult.Failure("PROTOCOL", ContextCompat.getString(context, R.string.system_protocol), ContextCompat.getString(context, R.string.system_install))
        }
        val stepSettings = StepSimulationPreferences.read(context.sharedPrefs.all)
        if (stepSettings != StepSimulationSettings() && !status.getBoolean("step_simulation_supported")) {
            return BackendResult.Failure("STEP_MODULE", ContextCompat.getString(context, R.string.system_steps), ContextCompat.getString(context, R.string.system_enable))
        }
        context.applySatelliteStartupDefaults(status.getString("hook_scope") == "SYSTEM_SERVER" &&
            status.getInt("hook_installed") > 0)
        context.gnssReplayProblem()?.let { return BackendResult.Failure("GNSS_CAPTURE", it, ContextCompat.getString(context, R.string.system_record)) }
        if (!MockServiceHelper.setNativeEnabled(manager, false)) {
            return BackendResult.Failure("NATIVE_DISABLE", ContextCompat.getString(context, R.string.system_disable), ContextCompat.getString(context, R.string.system_reconnect))
        }
        if (manageNativeSteps && stepSettings.usesNative) {
            val prepared = NativeSensorSession.prepare(context, manager)
            if (prepared is BackendResult.Failure) return prepared
            startNativeSteps = true
        }
        return checked(MockServiceHelper.putConfig(manager, context), "CONFIGURE", ContextCompat.getString(context, R.string.system_check_service))
    }
    override suspend fun start(): BackendResult {
        val started = checked(activateReplay(context, manager), "REPLAY_START", ContextCompat.getString(context, R.string.system_check))
        if (started is BackendResult.Failure || !startNativeSteps) return started
        return NativeSensorSession.enable(context, manager, motionSensors = false)
    }
    override suspend fun publish(sample: LocationSample, scenarioId: String?): BackendResult {
        val started = SystemClock.elapsedRealtimeNanos()
        return try {
            checked(MockServiceHelper.publishSample(manager, sample, scenarioId),
                "PUBLISH", ContextCompat.getString(context, R.string.system_active))
        } finally {
            publishProbe.record((SystemClock.elapsedRealtimeNanos() - started).coerceAtLeast(0L))
        }
    }
    override suspend fun stop(): BackendResult {
        if (!connected) {
            MockServiceHelper.tryInitService(manager)
            connected = MockServiceHelper.isServiceInit()
        }
        if (!connected) return checked(false, "STOP", ContextCompat.getString(context, R.string.system_stop))
        val stopped = MockServiceHelper.tryCloseMock(manager)
        return checked(stopped, "STOP", ContextCompat.getString(context, R.string.system_stop))
    }
    override suspend fun release() = stop()
    private fun checked(ok: Boolean, stage: String, suggestion: String) =
        if (ok) BackendResult.Success else BackendResult.Failure(stage, ContextCompat.getString(context, R.string.system_remote), suggestion)
}

/** Used under the runtime command lock for live changes, and during backend startup. */
internal fun activateReplay(context: Context, manager: LocationManager): Boolean = ReplayActivation.apply(
    context.mockWifiEnabled, context.gnssReplayOnStart && context.sharedPrefs.getString("gnssSimulationMode", "AUTONOMOUS") != "OFF",
    setEnvironment = { enabled ->
        val accepted = if (enabled) MockServiceHelper.startWifiMock(manager) else MockServiceHelper.stopWifiMock(manager)
        accepted && MockServiceHelper.isWifiMockStart(manager) == enabled
    },
    setSatellite = { enabled ->
        val accepted = if (enabled) MockServiceHelper.startGnssMock(manager) else MockServiceHelper.stopGnssMock(manager)
        accepted && MockServiceHelper.isGnssMockStart(manager) == enabled
    },
)
