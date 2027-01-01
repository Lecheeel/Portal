package com.system.location.service.backend.mock

import com.system.location.service.R
import com.system.location.service.core.backend.*
import com.system.location.service.core.location.LocationSample
import com.system.location.service.core.providers.ProviderKind
import com.system.location.service.core.providers.ProviderMixer
import com.system.location.service.core.providers.ProviderSample
import kotlinx.coroutines.*

/** Task seam: production wraps the GMS Task; tests control completion without Android. */
internal interface GmsOperation {
    val isComplete: Boolean
    val isSuccessful: Boolean
    val failure: Exception?
    fun then(action: () -> GmsOperation?): GmsOperation
}
internal interface GmsOwnership {
    val pending: Boolean
    fun record(pending: Boolean)
}

/** Owns the actual GMS lifecycle, including submission coalescing and cleanup ordering. */
internal class GmsMockSession(
    private val requested: Boolean,
    private val available: () -> Boolean,
    private val ownership: GmsOwnership,
    private val setMode: (Boolean) -> GmsOperation,
    private val submit: (ProviderSample) -> GmsOperation,
    private val nanos: () -> Long,
    private val timeoutMs: Long = 2000,
    private val text: MockText = MockText.app,
) : FusedMockPort {
    private val generationLock = Any()
    private var generation = 0L
    // Timeouts only end our wait; the remote operation may still change mock mode later.
    // Retain enable, disable, and chained compensation Tasks until every one is terminal.
    private val modeOperations = mutableListOf<GmsOperation>()
    private var publishing: GmsOperation? = null
    private var active = false
    private var detail = text(R.string.gms_wait)
    private var submitted = 0L
    private var coalesced = 0L
    private var lastSuccessNanos: Long? = null
    private var publishStarted = 0L
    override val capability get() = when {
        !requested -> CapabilityStatus(Availability.REQUIRES_ACTION, text(R.string.gms_optional))
        !available() -> CapabilityStatus(Availability.UNAVAILABLE, text(R.string.gms_unavailable))
        active -> CapabilityStatus(Availability.AVAILABLE, text(R.string.gms_active))
        else -> CapabilityStatus(Availability.EXPERIMENTAL, detail)
    }
    override fun diagnostics() = listOf(BackendDiagnostic("GMS_FUSED", when {
        active -> "AVAILABLE"; !requested -> "DISABLED"; !available() -> "UNAVAILABLE"; else -> "EXPERIMENTAL"
    }, text(R.string.gms_summary, detail, submitted, coalesced, lastSuccessNanos?.div(1_000_000) ?: 0, ownership.pending)))
    override suspend fun prepare() { if (ownership.pending) stop() }
    override suspend fun start() {
        if (!requested) { detail = text(R.string.gms_disabled); return }
        if (!available()) { detail = text(R.string.gms_standard); return }
        check(!ownership.pending) { text(R.string.gms_pending) }
        val token = synchronized(generationLock) { ++generation }
        ownership.record(true)
        val enabling = synchronized(generationLock) { setMode(true).also { modeOperations += it } }
        try {
            await(enabling)
            active = true; detail = text(R.string.gms_on)
        } catch (error: Exception) {
            active = false; detail = text(R.string.gms_incomplete, error.message)
            // Track the continuation too: enable may be complete before its callback runs.
            synchronized(generationLock) {
                modeOperations += enabling.then {
                    synchronized(generationLock) {
                        if (generation == token) setMode(false).also { modeOperations += it } else null
                    }
                }
            }
            throw error
        }
    }
    override suspend fun publish(sample: LocationSample) {
        val providerSample = ProviderMixer().mix(sample)[ProviderKind.FUSED] ?: return
        publish(providerSample)
    }
    override suspend fun publish(sample: ProviderSample) {
        if (!active) return
        publishing?.let { task ->
            if (!task.isComplete) {
                coalesced++
                if (nanos() - publishStarted > 2_000_000_000) {
                    active = false; detail = text(R.string.gms_timeout); throw IllegalStateException(detail)
                }
                return
            }
            if (!task.isSuccessful) { active = false; detail = text(R.string.gms_failed, task.failure?.message); throw IllegalStateException(detail) }
            lastSuccessNanos = publishStarted
        }
        publishStarted = nanos()
        publishing = submit(sample)
        submitted++
    }
    override suspend fun stop() {
        active = false
        if (!ownership.pending) return
        check(available()) { text(R.string.gms_retained) }
        // Publication can remain pending forever. Disable is independent of that Task.
        val disable = synchronized(generationLock) {
            // Every retry gets a fresh attempt, without forgetting older remote operations.
            modeOperations.removeAll { it.isComplete }
            setMode(false).also { modeOperations += it }
        }
        await(disable)
        synchronized(generationLock) {
            check(modeOperations.all { it.isComplete }) { text(R.string.gms_delayed) }
            ownership.record(false)
            generation++
            modeOperations.clear()
        }
        publishing = null
        detail = text(R.string.gms_off)
    }
    private suspend fun await(task: GmsOperation) {
        val complete = withTimeoutOrNull(timeoutMs) { while (!task.isComplete) delay(1); true } ?: false
        check(complete) { text(R.string.gms_op_timeout) }
        check(task.isSuccessful) { task.failure?.message ?: text(R.string.gms_cancel) }
    }
}
