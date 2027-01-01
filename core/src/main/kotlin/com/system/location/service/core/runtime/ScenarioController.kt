package com.system.location.service.core.runtime

import com.system.location.service.core.backend.*
import com.system.location.service.core.location.LocationSanitizer
import com.system.location.service.core.playback.PlaybackEngine
import com.system.location.service.core.scenario.Scenario
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Owns the only runtime state. A service supplies ticks; UI only sends commands and observes. */
class ScenarioController(private val factory: (BackendType) -> LocationBackend, private val clock: RuntimeClock,
    private val diagnosticSink: (DiagnosticEvent) -> Unit = {},
    private val diagnosticBatchSink: ((List<DiagnosticEvent>) -> Unit)? = null,
    private val text: ScenarioText = ScenarioText { notice, args -> listOf(notice, *args).joinToString() }) {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(RuntimeState())
    val state = mutableState.asStateFlow()
    private val mutableDiagnostics = MutableStateFlow<List<DiagnosticEvent>>(emptyList())
    val diagnostics = mutableDiagnostics.asStateFlow()
    private var backend: LocationBackend? = null
    private var engine: PlaybackEngine? = null
    private var orbitEnabled = false
    private var orbitRadiusMeters = 0.2
    private var orbitPeriodSeconds = 20.0
    private var routeEndPosition = RouteEndPosition.REAL_LOCATION
    private var previousSubmissionNanos: Long? = null
    private var healthRecordedAt: Long? = null
    private var storageFailureReported = false
    private var asyncStorageFailureReported = false
    private val lastRecords = linkedMapOf<DiagnosticEvent, Long>()
    @Volatile var intervalMs = 500L
        private set
    /** Retains even a complete start/stop between observers; never reset by backend selection. */
    @Volatile var startGeneration = 0L
        private set

    suspend fun selectBackend(type: BackendType): Boolean = mutex.withLock {
        if (backend != null || state.value.isActive) return@withLock false
        val instance = createBackend(type) ?: return@withLock false
        mutableState.value = RuntimeState(backend = type, capabilities = instance.capabilities)
        true
    }

    suspend fun start(input: Scenario, type: BackendType = state.value.backend,
        holdAtEndpoint: Boolean = false,
        routeEndPosition: RouteEndPosition = RouteEndPosition.REAL_LOCATION): Boolean = mutex.withLock {
        // Freeze/validate before touching an already-running scenario.
        val next = try { PlaybackEngine(input) } catch (error: IllegalArgumentException) {
            event(BackendResult.Failure("VALIDATE_SCENARIO", error.message ?: "Invalid scenario"))
            if (!state.value.isActive) mutableState.value = state.value.copy(phase = RuntimePhase.ERROR,
                error = BackendResult.Failure("VALIDATE_SCENARIO", error.message ?: "Invalid scenario"))
            return@withLock false
        }
        // Advance before any backend lifecycle work: even a partially failed start can expose
        // simulated data. A StateFlow collector may miss a short PREPARING/RUNNING interval.
        startGeneration = Math.addExact(startGeneration, 1)
        if (!stopLocked()) return@withLock false
        val instance = createBackend(type) ?: return@withLock false
        backend = instance
        engine = next
        this.routeEndPosition = if (holdAtEndpoint) RouteEndPosition.END else routeEndPosition
            .takeIf { next.scenario.route != null && next.scenario.mode == com.system.location.service.core.scenario.RouteMode.ONCE }
            ?: RouteEndPosition.REAL_LOCATION
        next.setOrbit(orbitEnabled, orbitRadiusMeters, orbitPeriodSeconds)
        intervalMs = next.scenario.profile.intervalMs
        previousSubmissionNanos = null
        healthRecordedAt = null
        mutableState.value = RuntimeState(RuntimePhase.PREPARING, type, input.id, input.name,
            input.route?.id, capabilities = instance.capabilities, configuredSpeedMps = next.scenario.profile.speedMps)
        record("SCENARIO_PARAMETERS", "INFO", text(ScenarioNotice.PARAMETERS,
            input.route?.points?.size ?: 0, input.profile.speedMps, input.profile.smoothMotion,
            intervalMs, orbitEnabled, orbitRadiusMeters, orbitPeriodSeconds))
        if (!step("PREPARE") { instance.prepare() }) return@withLock false
        mutableState.value = state.value.copy(phase = RuntimePhase.READY, capabilities = instance.capabilities)
        if (!step("START") { instance.start() }) return@withLock false
        mutableState.value = state.value.copy(phase = RuntimePhase.RUNNING, startedAt = clock.millis())
        publishLocked()
    }

    suspend fun tick(): Boolean = mutex.withLock { publishLocked() }

    /** Explicit recovery only; retain the engine, route progress and paused state. */
    suspend fun rebuildMockProviders(): Boolean = mutex.withLock {
        if (state.value.backend != BackendType.MOCK_PROVIDER || !state.value.isActive) return@withLock false
        val instance = backend ?: return@withLock false
        val paused = state.value.phase == RuntimePhase.PAUSED
        val holding = state.value.phase == RuntimePhase.HOLDING
        if (!step("REBUILD_STOP") { instance.stop() }) return@withLock false
        if (!step("REBUILD_PREPARE") { instance.prepare() }) return@withLock false
        if (!step("REBUILD_START") { instance.start() }) return@withLock false
        if (paused && !step("REBUILD_PAUSE") { instance.pause() }) return@withLock false
        previousSubmissionNanos = null
        healthRecordedAt = null
        val published = if (holding) {
            val heldSample = state.value.sample ?: return@withLock false
            step("REBUILD_PUBLISH") { instance.publish(heldSample, state.value.scenarioId) }
        } else publishLocked()
        published.also { published ->
            if (published) record("REBUILD_PROVIDER", "SUCCESS", text(ScenarioNotice.REBUILT))
        }
    }
    suspend fun restoreDiagnostics(history: List<DiagnosticEvent>) = mutex.withLock {
        mutableDiagnostics.value = (history.takeLast(300).map { it.bounded() } + mutableDiagnostics.value).takeLast(300)
    }
    suspend fun note(stage: String, result: String, reason: String) = mutex.withLock { record(stage, result, reason) }

    /** Observe writer.failure here; reporting must not enqueue into the failing writer again. */
    suspend fun reportDiagnosticStorageFailure(error: Throwable?) = mutex.withLock {
        if (error == null) {
            asyncStorageFailureReported = false
        } else if (!asyncStorageFailureReported) {
            asyncStorageFailureReported = true
            mutableDiagnostics.value = (mutableDiagnostics.value + DiagnosticEvent(clock.millis(), state.value.backend,
                "DIAGNOSTIC_STORAGE", "FAILED", error.message ?: text(ScenarioNotice.LOG)).bounded()).takeLast(300)
        }
    }

    suspend fun pause(): Boolean = mutex.withLock {
        if (state.value.phase != RuntimePhase.RUNNING) return@withLock false
        // Account for movement up to the pause event, then freeze it.
        if (!publishLocked() || state.value.phase != RuntimePhase.RUNNING) return@withLock false
        if (!step("PAUSE") { backend!!.pause() }) return@withLock false
        engine!!.pause()
        mutableState.value = state.value.copy(phase = RuntimePhase.PAUSED)
        publishLocked()
    }

    suspend fun resume(): Boolean = mutex.withLock {
        if (state.value.phase != RuntimePhase.PAUSED) return@withLock false
        if (!step("RESUME") { backend!!.resume() }) return@withLock false
        engine!!.resume(clock.nanos())
        mutableState.value = state.value.copy(phase = RuntimePhase.RUNNING)
        publishLocked()
    }

    suspend fun setMotion(bearing: Double, moving: Boolean, strength: Double = 1.0,
        inputNanos: Long = clock.nanos()): Boolean = mutex.withLock {
        val playback = engine ?: return@withLock false
        if (playback.scenario.route != null || !bearing.isFinite() || !strength.isFinite() || strength !in 0.0..1.0 ||
            state.value.phase !in setOf(RuntimePhase.RUNNING, RuntimePhase.PAUSED)) return@withLock false
        // Integrate the old velocity only up to the input, even if the last submission blocked.
        // tick clamps late inputs to the last integrated time. Only publish the new velocity.
        playback.tick(inputNanos.coerceIn(0L, clock.nanos()), clock.millis())
        playback.setMotion(bearing, moving, strength)
        publishLocked()
    }

    suspend fun configureOrbit(enabled: Boolean, radiusMeters: Double, periodSeconds: Double = 20.0): Boolean = mutex.withLock {
        if (!radiusMeters.isFinite() || radiusMeters !in 0.05..5.0 || !periodSeconds.isFinite() || periodSeconds !in 5.0..120.0) return@withLock false
        orbitEnabled = enabled
        orbitRadiusMeters = radiusMeters
        orbitPeriodSeconds = periodSeconds
        engine?.setOrbit(enabled, radiusMeters, periodSeconds)
        true
    }
    suspend fun setSpeed(speed: Double, overrideRouteSpeed: Boolean = false): Boolean = mutex.withLock {
        if (!speed.isFinite() || speed !in 0.0..LocationSanitizer.MAX_SPEED_MPS ||
            state.value.phase !in setOf(RuntimePhase.RUNNING, RuntimePhase.PAUSED)) return@withLock false
        // Settle elapsed movement at the old speed before changing it.
        if (!publishLocked() || !state.value.isActive) return@withLock false
        engine!!.setSpeed(speed, overrideRouteSpeed)
        mutableState.value = state.value.copy(configuredSpeedMps = speed)
        publishLocked()
    }

    suspend fun stop(): Boolean = mutex.withLock { stopLocked() }

    suspend fun reportFailure(failure: BackendResult.Failure) = mutex.withLock {
        stopLocked()
        mutableState.value = state.value.copy(phase = RuntimePhase.ERROR, error = failure)
        event(failure)
    }

    suspend fun refreshDiagnostics() = mutex.withLock {
        val instance = backend ?: createBackend(state.value.backend) ?: return@withLock
        try {
            recordDiagnostics(instance.diagnose())
            mutableState.value = state.value.copy(capabilities = instance.capabilities)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { event(BackendResult.Failure("DIAGNOSE", error.message ?: text(ScenarioNotice.DIAGNOSE))) }
    }

    private fun createBackend(type: BackendType): LocationBackend? = try { factory(type) }
    catch (cancelled: CancellationException) { throw cancelled }
    catch (error: Exception) {
        val failure = BackendResult.Failure("CREATE_BACKEND", error.message ?: error.javaClass.simpleName)
        mutableState.value = RuntimeState(phase = RuntimePhase.ERROR, backend = type, error = failure)
        event(failure)
        null
    }

    suspend fun interrupted(reason: String) = mutex.withLock {
        stopLocked()
        val failure = BackendResult.Failure("PROCESS_INTERRUPTED", reason, text(ScenarioNotice.RESELECT))
        mutableState.value = state.value.copy(phase = RuntimePhase.ERROR, error = failure)
        event(failure)
    }

    /** On process recreation, retain a failing backend so the user can retry cleanup. */
    suspend fun recoverInterrupted(type: BackendType, reason: String) = mutex.withLock {
        backend = createBackend(type) ?: return@withLock
        val clean = stopLocked()
        val failure = BackendResult.Failure("PROCESS_INTERRUPTED", reason +
            "; " + if (clean) text(ScenarioNotice.CLEAN) else text(ScenarioNotice.CLEANUP, state.value.error?.reason),
            if (clean) text(ScenarioNotice.RESTART) else text(ScenarioNotice.RETRY))
        mutableState.value = state.value.copy(backend = type, phase = RuntimePhase.ERROR, error = failure)
        event(failure)
    }

    private suspend fun publishLocked(): Boolean {
        if (state.value.phase !in setOf(RuntimePhase.RUNNING, RuntimePhase.PAUSED)) return false
        val frame = engine!!.tick(clock.nanos(), clock.millis())
        val started = clock.nanos()
        if (!step("PUBLISH") { backend!!.publish(frame.sample, state.value.scenarioId) }) return false
        val ended = clock.nanos()
        val gap = previousSubmissionNanos?.let { (frame.sample.elapsedNanos - it).coerceAtLeast(0) / 1_000_000.0 } ?: 0.0
        val latency = (ended - started).coerceAtLeast(0) / 1_000_000.0
        previousSubmissionNanos = frame.sample.elapsedNanos
        val old = state.value.submissionHealth
        val health = SubmissionHealth(old.count + 1, gap, maxOf(old.maxGapMs, gap), latency, maxOf(old.maxLatencyMs, latency),
            old.delayedCount + if (gap > maxOf(1000.0, intervalMs * 3.0)) 1 else 0)
        mutableState.value = state.value.copy(sample = frame.sample, currentPoint = frame.segment,
            progress = frame.progress, lastUpdateAt = frame.sample.timeMillis, submissionHealth = health)
        record("PUBLISH", "SUCCESS", text(ScenarioNotice.RECENT))
        if (healthRecordedAt == null || ended - healthRecordedAt!! >= 5_000_000_000) {
            healthRecordedAt = ended
            record("SUBMISSION_HEALTH", "INFO", text(ScenarioNotice.HEALTH,
                health.count, intervalMs, gap.toLong(), health.maxGapMs.toLong(), latency.toLong(), health.delayedCount))
            try { recordDiagnostics(backend!!.diagnose()) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { record("DIAGNOSE", "FAILED", error.message ?: text(ScenarioNotice.DIAGNOSE)) }
            mutableState.value = state.value.copy(capabilities = backend!!.capabilities)
        }
        if (frame.completed) {
            val heldAt = routeEndPosition
            if (heldAt == RouteEndPosition.REAL_LOCATION) return stopLocked()
            val route = engine?.scenario?.route ?: return stopLocked()
            val target = if (heldAt == RouteEndPosition.START) route.points.first() else route.points.last()
            val heldSample = frame.sample.copy(coordinate = target, speed = 0f)
            if (heldSample.coordinate != frame.sample.coordinate &&
                !step("PUBLISH_ROUTE_END_POSITION") { backend!!.publish(heldSample, state.value.scenarioId) }) return false
            mutableState.value = state.value.copy(
                phase = RuntimePhase.HOLDING,
                currentPoint = if (heldAt == RouteEndPosition.START) 0 else route.points.lastIndex,
                progress = if (heldAt == RouteEndPosition.START) 0.0 else 1.0,
                sample = heldSample,
                holdingPosition = heldAt,
            )
            record("ROUTE_COMPLETE", "SUCCESS", text(if (heldAt == RouteEndPosition.START)
                ScenarioNotice.START_HOLD else ScenarioNotice.END_HOLD))
            return true
        }
        return true
    }

    private suspend fun step(stage: String, action: suspend () -> BackendResult): Boolean {
        val result = try { action() } catch (cancelled: CancellationException) {
            withContext(NonCancellable) { stopLocked() }
            throw cancelled
        } catch (error: Exception) {
            BackendResult.Failure(stage, error.message ?: error.javaClass.simpleName)
        }
        if (result is BackendResult.Failure) {
            stopLocked()
            mutableState.value = state.value.copy(phase = RuntimePhase.ERROR, error = result)
            event(result)
            return false
        }
        if (stage != "PUBLISH") record(stage, "SUCCESS", text(ScenarioNotice.DONE))
        return true
    }

    private suspend fun stopLocked(): Boolean = withContext(NonCancellable) {
        val active = backend ?: run {
            if (state.value.phase != RuntimePhase.IDLE) mutableState.value = state.value.copy(phase = RuntimePhase.STOPPED, error = null)
            return@withContext true
        }
        mutableState.value = state.value.copy(phase = RuntimePhase.STOPPING)
        suspend fun cleanup(action: suspend () -> BackendResult): BackendResult = try { action() }
        catch (error: Exception) { BackendResult.Failure("CLEANUP", error.message ?: error.javaClass.simpleName) }
        val stopped = cleanup { active.stop() }
        // Backends use stop() as the authoritative external cleanup operation. Only retry
        // through release() after a failed stop; calling both on success duplicates Binder/API
        // cleanup for every current backend implementation.
        val released = if (stopped is BackendResult.Failure) cleanup { active.release() } else BackendResult.Success
        val failure = (released as? BackendResult.Failure) ?: (stopped as? BackendResult.Failure)
        if (released is BackendResult.Success) { backend = null; engine = null }
        mutableState.value = state.value.copy(phase = if (failure == null) RuntimePhase.STOPPED else RuntimePhase.ERROR,
            error = failure, sample = state.value.sample?.copy(speed = 0f), holdingPosition = null)
        failure?.let(::event)
        if (failure == null) record("CLEANUP", "SUCCESS", text(ScenarioNotice.RELEASED))
        failure == null
    }

    private fun event(failure: BackendResult.Failure) {
        record(failure.stage, "FAILED", failure.reason, failure.suggestion)
    }
    private fun recordDiagnostics(details: List<BackendDiagnostic>) {
        val boundedDetails = details.take(300)
        val currentHooks = boundedDetails.filter { it.stage == "HOOK_POINT" }.map {
            DiagnosticEvent(0, state.value.backend, it.stage, it.result, it.reason, it.suggestion).bounded()
        }.toSet()
        // Remove disappeared/changed details so a later return to an older status is visible.
        lastRecords.keys.removeAll { it.backend == state.value.backend && it.stage == "HOOK_POINT" && it !in currentHooks }
        val batch = mutableListOf<DiagnosticEvent>()
        boundedDetails.forEach { record(it.stage, it.result, it.reason, it.suggestion, batch) }
        if (batch.isNotEmpty()) persist(batch)
    }

    private fun record(stage: String, result: String, reason: String, suggestion: String = "",
        batch: MutableList<DiagnosticEvent>? = null) {
        val now = clock.millis()
        val monotonic = clock.nanos()
        val event = DiagnosticEvent(now, state.value.backend, stage, result, reason, suggestion).bounded()
        // Hook details have independent content identities across polls and list reordering.
        // Ordinary stages compare only with their latest state, so A -> B -> A stays visible.
        val key = event.copy(timestamp = 0)
        if (stage != "HOOK_POINT") {
            lastRecords.keys.removeAll { it.backend == event.backend && it.stage == stage && it != key }
        }
        val previous = lastRecords[key]
        val duplicate = previous != null && (stage == "HOOK_POINT" || monotonic - previous in 0 until 5_000_000_000)
        if (duplicate && stage !in setOf("PREPARE", "START", "CLEANUP", "SCENARIO_PARAMETERS")) {
            lastRecords.remove(key)
            lastRecords[key] = previous
            return
        }
        lastRecords.remove(key)
        lastRecords[key] = monotonic
        while (lastRecords.size > 300) lastRecords.remove(lastRecords.keys.first())
        mutableDiagnostics.value = (mutableDiagnostics.value + event).takeLast(300)
        if (batch != null) batch += event else persist(listOf(event))
    }

    /** Sinks must only enqueue in memory; never perform IO under the controller mutex. */
    private fun persist(events: List<DiagnosticEvent>) {
        try {
            diagnosticBatchSink?.invoke(events) ?: events.forEach(diagnosticSink)
            storageFailureReported = false
        }
        catch (error: Exception) {
            events.forEach { lastRecords.remove(it.copy(timestamp = 0)) }
            if (!storageFailureReported) {
                storageFailureReported = true
                mutableDiagnostics.value = (mutableDiagnostics.value + DiagnosticEvent(clock.millis(), state.value.backend,
                    "DIAGNOSTIC_STORAGE", "FAILED", error.message ?: text(ScenarioNotice.LOG)).bounded()).takeLast(300)
            }
        }
    }

    private fun DiagnosticEvent.bounded() = copy(
        stage = stage.take(128),
        result = result.take(64),
        reason = reason.take(2048),
        suggestion = suggestion.take(512),
    )
}
