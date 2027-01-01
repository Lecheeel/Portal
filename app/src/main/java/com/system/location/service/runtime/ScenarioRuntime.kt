package com.system.location.service.runtime

import com.system.location.service.core.runtime.ScenarioNotice
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.system.location.service.LocationServiceApp
import com.system.location.service.R
import com.system.location.service.backend.xposed.XposedBackend
import com.system.location.service.backend.mock.MockProviderBackend
import com.system.location.service.backend.mock.AndroidMockProviderPort
import com.system.location.service.backend.native.NativeSensorSession
import com.system.location.service.core.backend.*
import com.system.location.service.core.config.ConfigEnvelope
import com.system.location.service.core.environment.CellMode
import com.system.location.service.core.environment.EnvironmentConfig
import com.system.location.service.core.environment.EnvironmentSourceMode
import com.system.location.service.core.environment.EnvironmentRestorePolicy
import com.system.location.service.core.privacy.DiagnosticExportRedactor
import com.system.location.service.core.location.LocationSanitizer
import com.system.location.service.core.playback.NoiseProfile
import com.system.location.service.core.routing.RoutingConfig
import com.system.location.service.core.runtime.*
import com.system.location.service.core.scenario.Scenario
import com.system.location.service.core.sensors.StepSimulationSettings
import com.system.location.service.data.persistence.StepSimulationPreferences
import com.system.location.service.ext.experimentalOrbitMotion
import com.system.location.service.ext.experimentalOrbitRadius
import com.system.location.service.ext.speed
import com.system.location.service.ext.environmentReplayJson
import com.system.location.service.ext.environmentSourceMode
import com.system.location.service.ext.environmentApCount
import com.system.location.service.ext.cellMode
import com.system.location.service.ext.physicalNoise
import com.system.location.service.ext.routingJson
import com.system.location.service.ext.orbitPeriodSeconds
import com.system.location.service.data.persistence.AtomicDocumentStore
import com.system.location.service.BuildConfig
import android.os.Build
import java.io.File
import com.system.location.service.backend.mock.FusedMockBackend
import com.system.location.service.backend.mock.AndroidGmsMockPort
import com.system.location.service.ext.startupBurstEnabled
import com.system.location.service.ext.gmsMockEnabled
import com.system.location.service.ext.platformFusedEnabled
import com.system.location.service.ext.experimentalClearMockFlag
import com.system.location.service.ext.smoothRouteMotion
import com.system.location.service.ext.routeEndPosition
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.service.MockServiceHelper
import com.system.location.service.gnss.gnssReplayProblem
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/** Process-owned command facade. UI cancellation never cancels an accepted runtime command. */
object ScenarioRuntime {
    internal class MockWirelessReminder(val scenarioId: String, val startedAt: Long?)

    private val context get() = LocationServiceApp.appContext
    private val localized get() = ContextCompat.getContextForLanguage(context)

    /** Serialize system configuration with runtime commands; a Mock Provider session has no Hook config. */
    suspend fun applyConfigNow(): Boolean {
        initialized.await()
        return commands.withLock {
            val current = state.value
            if (!current.isActive || current.backend == BackendType.MOCK_PROVIDER) return@withLock false
            val manager = context.getSystemService(LocationManager::class.java) ?: return@withLock false
            withContext(Dispatchers.IO) {
                if (!MockServiceHelper.isServiceInit()) MockServiceHelper.tryInitService(manager)
                runCatching { MockServiceHelper.putConfig(manager, context) }.getOrDefault(false)
            }
        }
    }

    internal suspend fun applyNearbyCells(
        scenarioId: String,
        startedAt: Long?,
        area: com.system.location.service.core.environment.NearbyCellArea,
        snapshot: com.system.location.service.core.environment.NearbyCellSnapshot?,
    ): Boolean? {
        initialized.await()
        return commands.withLock {
            val current = state.value
            if (current.scenarioId != scenarioId || current.startedAt != startedAt ||
                current.phase !in setOf(RuntimePhase.RUNNING, RuntimePhase.PAUSED, RuntimePhase.HOLDING) ||
                current.backend == BackendType.MOCK_PROVIDER ||
                current.sample?.coordinate?.let(com.system.location.service.core.environment.NearbyCellArea::at) != area
            ) return@withLock null
            val manager = context.getSystemService(LocationManager::class.java) ?: return@withLock false
            withContext(Dispatchers.IO) {
                runCatching {
                    if (!MockServiceHelper.isServiceInit()) MockServiceHelper.tryInitService(manager)
                    MockServiceHelper.putNearbyCells(manager, snapshot)
                }.getOrDefault(false)
            }
        }
    }

    internal fun updateStepSimulation(change: (StepSimulationSettings) -> StepSimulationSettings) = scope.async {
        initialized.await()
        stepChanges.withLock {
            val previous = StepSimulationPreferences.read(context.sharedPrefs.all)
            val updated = change(previous)
            if (previous == updated) return@withLock BackendResult.Success
            val immediate = commands.withLock {
                val current = state.value
                if (current.isActive && current.backend == BackendType.XPOSED && updated.usesNative) null
                else saveStepSimulation(updated)
            }
            if (immediate != null) return@withLock immediate

            // A Root prompt can outlive the location lease. Keep publishing while Native prepares.
            val prepared = withContext(Dispatchers.IO) {
                val manager = context.getSystemService(LocationManager::class.java)
                if (manager == null) BackendResult.Failure("STEP_MODULE", localized.getString(R.string.collect_service))
                else NativeSensorSession.prepare(context, manager)
            }
            if (prepared is BackendResult.Failure) return@withLock prepared
            commands.withLock { saveStepSimulation(updated) }
        }
    }

    private suspend fun saveStepSimulation(settings: StepSimulationSettings): BackendResult {
        val current = state.value
        if (current.isActive && current.backend != BackendType.MOCK_PROVIDER) {
            val result = withContext(Dispatchers.IO) { applyStepSimulation(current.backend, settings) }
            if (result is BackendResult.Failure) return result
        }
        StepSimulationPreferences.write(context.sharedPrefs, settings)
        return BackendResult.Success
    }

    private fun applyStepSimulation(backend: BackendType, settings: StepSimulationSettings): BackendResult {
        val manager = context.getSystemService(LocationManager::class.java)
        val status = manager?.let(MockServiceHelper::runtimeStatus)
        if (manager == null || status?.getBoolean("step_simulation_supported") != true) {
            return BackendResult.Failure("STEP_MODULE", localized.getString(R.string.scene_step_error), localized.getString(R.string.scene_check_module))
        }
        val startNative = backend == BackendType.XPOSED && settings.usesNative && !status.getBoolean("native_enabled")
        if (startNative) {
            val enabled = NativeSensorSession.enable(context, manager, motionSensors = false)
            if (enabled is BackendResult.Failure) return enabled
        }
        if (!MockServiceHelper.putStepSimulation(manager, settings)) {
            if (startNative) MockServiceHelper.setNativeEnabled(manager, false)
            return BackendResult.Failure("STEP_CONFIG", localized.getString(R.string.scene_step_inactive), localized.getString(R.string.system_check))
        }
        return BackendResult.Success
    }
    suspend fun gnssMockRunning(): Boolean {
        initialized.await()
        return commands.withLock {
            if (!state.value.isActive || state.value.backend == BackendType.MOCK_PROVIDER) return@withLock false
            withContext(Dispatchers.IO) {
                runCatching { MockServiceHelper.isGnssMockStart(context.getSystemService(LocationManager::class.java)) }
                    .getOrDefault(false)
            }
        }
    }

    /** One serialized operation applies the saved replay combination without restarting movement. */
    fun applyReplaySettings() = command {
        if (!state.value.isActive || state.value.backend == BackendType.MOCK_PROVIDER) return@command false
        withContext(Dispatchers.IO) {
            if (context.gnssReplayProblem() != null) return@withContext false
            val manager = context.getSystemService(LocationManager::class.java) ?: return@withContext false
            if (!MockServiceHelper.isServiceInit()) MockServiceHelper.tryInitService(manager)
            MockServiceHelper.putConfig(manager, context) &&
                com.system.location.service.backend.xposed.activateReplay(context, manager)
        }
    }

    fun setGnssMock(enabled: Boolean) = command {
        if (!state.value.isActive || state.value.backend == BackendType.MOCK_PROVIDER) return@command false
        withContext(Dispatchers.IO) {
            val manager = context.getSystemService(LocationManager::class.java) ?: return@withContext false
            if (enabled) {
                if (!MockServiceHelper.putConfig(manager, context)) return@withContext false
                if (!MockServiceHelper.startGnssMock(manager)) return@withContext false
            } else if (!MockServiceHelper.stopGnssMock(manager)) return@withContext false
            MockServiceHelper.isGnssMockStart(manager) == enabled
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val commands = Mutex()
    private val stepChanges = Mutex()
    private val preferences get() = context.getSharedPreferences("scenario_runtime", Context.MODE_PRIVATE)
    private val journal by lazy { DiagnosticJournal(AtomicDocumentStore(File(context.noBackupFilesDir, "runtime-diagnostics.json"))) }
    private val configStore by lazy { FileConfigStore(File(context.noBackupFilesDir, "active-config.json")) }
    private val writer by lazy { DiagnosticWriter(journal) }
    private val physicalRecovery by lazy {
        com.system.location.service.backend.mock.AndroidPhysicalLocationRecovery(context, scope) { result, reason ->
            commands.withLock { controller.note("PHYSICAL_RECOVERY", result, reason) }
        }
    }
    val controller: ScenarioController = ScenarioController({ type ->
        val backend = when (type) {
            BackendType.XPOSED -> XposedBackend(context)
            BackendType.MOCK_PROVIDER -> com.system.location.service.backend.mock.RecoveringMockBackend(
                FusedMockBackend(MockProviderBackend(AndroidMockProviderPort(context)), AndroidGmsMockPort(context)), physicalRecovery)
            BackendType.NATIVE -> com.system.location.service.backend.native.NativeBackend(context)
        }
        object : LocationBackend by backend {
            override suspend fun prepare(): BackendResult {
                physicalRecovery.cancel()
                return backend.prepare()
            }
        }
    }, object : RuntimeClock {
        override fun nanos() = SystemClock.elapsedRealtimeNanos()
        override fun millis() = System.currentTimeMillis()
    }, diagnosticBatchSink = { events -> writer.enqueue(events) }, text = { notice, args ->
        val id = when (notice) {
            ScenarioNotice.PARAMETERS -> R.string.scene_parameters
            ScenarioNotice.REBUILT -> R.string.scene_rebuilt
            ScenarioNotice.LOG -> R.string.scene_log
            ScenarioNotice.DIAGNOSE -> R.string.scene_diagnose
            ScenarioNotice.RESELECT -> R.string.scene_reselect
            ScenarioNotice.CLEAN -> R.string.scene_clean
            ScenarioNotice.CLEANUP -> R.string.scene_cleanup
            ScenarioNotice.RESTART -> R.string.scene_restart
            ScenarioNotice.RETRY -> R.string.scene_retry
            ScenarioNotice.RECENT -> R.string.scene_recent
            ScenarioNotice.HEALTH -> R.string.scene_health
            ScenarioNotice.START_HOLD -> R.string.scene_start_hold
            ScenarioNotice.END_HOLD -> R.string.scene_end_hold
            ScenarioNotice.DONE -> R.string.scene_done
            ScenarioNotice.RELEASED -> R.string.scene_released
        }
        localized.getString(id, *args)
    })
    val state = controller.state
    val diagnostics = controller.diagnostics
    private val pendingMockWirelessReminder = MutableStateFlow<MockWirelessReminder?>(null)
    internal val mockWirelessReminder = pendingMockWirelessReminder.asStateFlow()

    internal fun dismissMockWirelessReminder(reminder: MockWirelessReminder) {
        pendingMockWirelessReminder.compareAndSet(reminder, null)
    }

    @Volatile private var service: ScenarioService? = null

    internal fun refreshLanguage(activity: Context) { service?.refreshLanguage(activity) }
    @Volatile private var ready = CompletableDeferred<Unit>()
    private val serviceStarts = ServiceStartGate()
    private var startupBurst: StartupBurst? = null
    private val lifecycle = RuntimeCommandLifecycle({ state.value }, {
        check(preferences.edit().putBoolean("interrupted", false).commit()) { localized.getString(R.string.scene_flag_clear) }
    }, { finishService() })
    private val initialized by lazy {
        scope.async {
            scope.launch { writer.failure.collect { controller.reportDiagnosticStorageFailure(it) } }
            withContext(Dispatchers.IO) {
                runCatching { journal.read() }.onSuccess { controller.restoreDiagnostics(it) }
                    .onFailure { controller.note("DIAGNOSTIC_STORAGE", "FAILED", it.message ?: localized.getString(R.string.scene_history)) }
                runCatching { configStore.load() }.getOrNull()?.let { saved ->
                    controller.note("CONFIG_STORE", "INFO", localized.getString(R.string.scene_restored, saved.revision.toString()))
                }
            }
            val selected = runCatching { BackendType.valueOf(preferences.getString("backend", "MOCK_PROVIDER")!!) }
                .getOrDefault(BackendType.MOCK_PROVIDER)
            controller.selectBackend(selected)
            if (preferences.getBoolean("interrupted", false)) {
                controller.recoverInterrupted(selected, localized.getString(R.string.scene_interrupted))
            }
        }
    }

    fun initialize() { initialized.start() }

    /** Consumers of backend policy must not observe the temporary pre-restoration default. */
    suspend fun awaitInitialized() { initialized.await() }

    fun selectBackend(type: BackendType) = command {
        controller.selectBackend(type).also { if (it) preferences.edit().putString("backend", type.name).commit() }
    }

    internal fun startupModePending(): Boolean = preferences.getBoolean(STARTUP_MODE_PENDING, false)

    internal fun beginStartupModeSetup(): Boolean = preferences.edit().putBoolean(STARTUP_MODE_PENDING, true).commit()

    internal suspend fun completeStartupModeSetup(type: BackendType): Boolean = saveMode(type, onboarding = true)

    internal suspend fun saveMode(type: BackendType, onboarding: Boolean = false): Boolean = command {
        if (onboarding != startupModePending()) return@command onboarding && state.value.backend == type
        val previous = state.value.backend
        if (!controller.selectBackend(type)) return@command false
        val previousBackend = preferences.getString("backend", null)
        val wasNativeOptedIn = preferences.getBoolean("native_opt_in", false)
        val settings = preferences.edit().putString("backend", type.name).remove(STARTUP_MODE_PENDING)
        if (type == BackendType.NATIVE) settings.putBoolean("native_opt_in", true)
        if (settings.commit()) return@command true

        preferences.edit().putString("backend", previousBackend).putBoolean("native_opt_in", wasNativeOptedIn)
            .putBoolean(STARTUP_MODE_PENDING, onboarding).commit()
        controller.selectBackend(previous)
        false
    }.await()
    fun start(scenario: Scenario): Deferred<Boolean> {
        val frozen = scenario.frozen()
        return command { startLocked(frozen) }
    }

    /** Caller holds commands throughout startup. */
    private suspend fun startLocked(frozen: Scenario): Boolean {
        physicalRecovery.cancel()
        return try {
            if (service == null) {
                ready = CompletableDeferred()
                val request = serviceStarts.begin()
                withContext(Dispatchers.Main) {
                    ContextCompat.startForegroundService(context, Intent(context, ScenarioService::class.java)
                        .putExtra(ScenarioService.REQUEST, request))
                }
                withTimeout(10_000) { ready.await() }
            }
            check(preferences.edit().putBoolean("interrupted", true).commit()) { localized.getString(R.string.scene_flag_save) }
            controller.configureOrbit(context.experimentalOrbitMotion, context.experimentalOrbitRadius, context.orbitPeriodSeconds)
            val started = controller.start(frozen, routeEndPosition = context.routeEndPosition)
            if (started) {
                if (BackgroundGuidance.isRestricted(context)) {
                    controller.note("BACKGROUND_RESTRICTED", "WARN", context.getString(R.string.background_restricted_playback))
                }
                val current = state.value
                pendingMockWirelessReminder.value = if (current.backend == BackendType.MOCK_PROVIDER)
                    MockWirelessReminder(frozen.id, current.startedAt) else null
                withContext(Dispatchers.IO) {
                    runCatching {
                        val revision = (configStore.load()?.revision ?: 0L) + 1L
                        val routing = context.routingJson.takeIf { it.isNotBlank() }
                            ?.let { Json.decodeFromString(RoutingConfig.serializer(), it) }
                            ?: RoutingConfig()
                        val sourceMode = runCatching { EnvironmentSourceMode.valueOf(context.environmentSourceMode) }
                            .getOrDefault(EnvironmentSourceMode.AUTO)
                        val environment = EnvironmentConfig(
                            source = EnvironmentRestorePolicy.savedSource(sourceMode, context.environmentReplayJson),
                            apPerCell = context.environmentApCount,
                            cellMode = runCatching { CellMode.valueOf(context.cellMode) }
                                .getOrDefault(CellMode.AUTO),
                        )
                        configStore.save(ConfigEnvelope(
                            revision = revision,
                            scenario = frozen,
                            routing = routing,
                            environment = environment,
                            noise = NoiseProfile(enabled = context.physicalNoise),
                            updatedAtMillis = System.currentTimeMillis(),
                            replayEnvironmentJson = context.environmentReplayJson.takeIf { it.isNotBlank() },
                        ))
                    }.onFailure { controller.note("CONFIG_STORE", "FAILED", it.message ?: localized.getString(R.string.scene_config)) }
                }
            }
            started.also {
                startupBurst = if (it && context.startupBurstEnabled)
                    StartupBurst(state.value.scenarioId, state.value.startedAt) else null
                service?.reschedule()
            }
        } catch (cancelled: CancellationException) {
            if (cancelled !is TimeoutCancellationException) throw cancelled
            failStart(cancelled)
        } catch (error: Exception) { failStart(error) }
    }

    private suspend fun failStart(error: Exception): Boolean {
        controller.reportFailure(BackendResult.Failure("FOREGROUND_SERVICE", error.message ?: error.javaClass.simpleName,
            localized.getString(R.string.scene_foreground)))
        return false
    }
    fun pause() = command { startupBurst = null; controller.pause() }
    fun refreshDiagnostics() = command { controller.refreshDiagnostics(); true }
    suspend fun diagnosticReport(): String = withContext(Dispatchers.IO) {
        initialized.await()
        flushDiagnostics()
        commands.withLock {
            buildString {
                appendLine("LocationService ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) revision=${BuildConfig.GIT_REVISION}")
                appendLine("Android ${Build.VERSION.RELEASE} API ${Build.VERSION.SDK_INT}")
                appendLine(BackgroundGuidance.diagnosticStatus(context))
                appendLine(localized.getString(R.string.scene_status, state.value.phase, state.value.backend, controller.intervalMs.toString()))
                appendLine(localized.getString(R.string.scene_prefs, context.gmsMockEnabled.toString(), context.platformFusedEnabled.toString(),
                    context.startupBurstEnabled.toString(), context.experimentalClearMockFlag.toString(), context.smoothRouteMotion.toString(),
                    context.experimentalOrbitMotion.toString(), context.experimentalOrbitRadius.toString(), context.orbitPeriodSeconds.toString()))
                appendLine(localized.getString(R.string.scene_notice))
                controller.diagnostics.value.forEach { appendLine("${java.time.Instant.ofEpochMilli(it.timestamp)} ${it.backend} ${it.stage} ${it.result}: ${it.reason} ${it.suggestion}") }
            }
                .let(DiagnosticExportRedactor::redact)
        }
    }
    fun resume() = command { controller.resume() }
    fun rebuildMockProviders() = command {
        startupBurst = null
        controller.rebuildMockProviders().also {
            service?.reschedule()
        }
    }
    private val motionQueue = MotionQueue()
    internal val motionPreview = motionQueue.preview

    init {
        scope.launch {
            motionQueue.run(SystemClock::elapsedRealtime) {
                command {
                    motionQueue.applyLatest { input ->
                        input.generation == controller.startGeneration &&
                            (!input.moving || state.value.phase == RuntimePhase.RUNNING) &&
                            controller.setMotion(input.bearing, input.moving, input.strength, input.nanos)
                    }
                }.join()
            }
        }
    }

    fun motion(bearing: Double, moving: Boolean, strength: Double = 1.0): Deferred<Boolean> {
        val generation = controller.startGeneration
        val current = state.value
        if (current.routeId != null || !bearing.isFinite() || strength !in 0.0..1.0 ||
            (current.phase != RuntimePhase.RUNNING && (moving || current.phase != RuntimePhase.PAUSED))) {
            return CompletableDeferred(false)
        }
        return motionQueue.offer(MotionQueue.Input(generation, SystemClock.elapsedRealtimeNanos(), bearing, moving, strength))
    }
    fun setSpeed(speed: Double, overrideRouteSpeed: Boolean = false): Deferred<Boolean> {
        val expected = state.value
        return command {
            val current = state.value
            if (!speed.isFinite() || speed !in 0.0..LocationSanitizer.MAX_SPEED_MPS ||
                current.scenarioId != expected.scenarioId || current.startedAt != expected.startedAt ||
                current.phase != expected.phase) return@command false
            val accepted = if (current.isActive) {
                controller.setSpeed(speed, overrideRouteSpeed && current.routeId != null)
            } else true
            if (accepted) context.speed = speed
            accepted
        }
    }
    fun stop() = command {
        startupBurst = null
        controller.stop()
    }

    private fun command(action: suspend () -> Boolean) = scope.async {
        initialized.await()
        try {
            commands.withLock { lifecycle.execute(action) }
        } finally {
            if (!state.value.isActive) flushDiagnostics()
        }
    }
    private suspend fun flushDiagnostics() {
        controller.reportDiagnosticStorageFailure(writer.flush().exceptionOrNull())
    }
    internal fun attached(instance: ScenarioService, request: Long): Boolean {
        if (!serviceStarts.accept(request)) return false
        service = instance
        ready.complete(Unit)
        return true
    }
    internal fun attachmentFailed(request: Long, error: Exception) {
        if (serviceStarts.accept(request)) ready.completeExceptionally(error)
    }
    internal fun detached(instance: ScenarioService) {
        if (service !== instance) return
        service = null
        command {
            // An old service can finish destruction after a replacement has attached.
            if (service == null) controller.interrupted(localized.getString(R.string.scene_killed))
            false
        }
    }
    internal suspend fun nextTickDelay(instance: ScenarioService): Long = commands.withLock {
        if (service !== instance) controller.intervalMs
        else if (state.value.phase == RuntimePhase.HOLDING) 60 * 60 * 1000L
        else startupBurst?.nextDelay(state.value, controller.intervalMs) ?: controller.intervalMs
    }
    internal suspend fun tick(instance: ScenarioService) {
        try {
            commands.withLock {
                if (service === instance) {
                    lifecycle.execute {
                        if (state.value.isActive && state.value.phase != RuntimePhase.HOLDING) {
                            startupBurst?.accept(state.value)
                            // A pending joystick update publishes its own frame, including on release.
                            if (motionQueue.preview.value == null) controller.tick()
                        }
                    }
                }
            }
        } finally {
            if (!state.value.isActive) flushDiagnostics()
        }
    }
    private suspend fun finishService() = withContext(Dispatchers.Main) {
        startupBurst = null
        pendingMockWirelessReminder.value = null
        serviceStarts.cancel()
        service?.let { instance -> service = null; instance.finishPlayback() }
    }
}

private const val STARTUP_MODE_PENDING = "startup_mode_pending"
