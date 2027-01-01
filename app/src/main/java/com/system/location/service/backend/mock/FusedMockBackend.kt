package com.system.location.service.backend.mock

import com.system.location.service.R
import com.system.location.service.core.backend.*
import com.system.location.service.core.location.LocationSample
import com.system.location.service.core.providers.ProviderKind
import com.system.location.service.core.providers.ProviderMixer
import com.system.location.service.core.providers.ProviderSample
import kotlinx.coroutines.CancellationException

interface FusedMockPort {
    val capability: CapabilityStatus
    fun diagnostics(): List<BackendDiagnostic>
    suspend fun prepare()
    suspend fun start()
    suspend fun publish(sample: LocationSample)
    suspend fun publish(sample: ProviderSample) = publish(sample.sample)
    suspend fun stop()
}

/** The optional GMS channel may degrade; mandatory providers and cleanup remain authoritative. */
class FusedMockBackend(private val base: LocationBackend, private val fused: FusedMockPort, private val text: MockText = MockText.app) : LocationBackend {
    private var useFused = false
    private var failure: String? = null
    private val providerMixer = ProviderMixer(useSampleAccuracy = true)
    override val type get() = base.type
    override val capabilities get() = base.capabilities + (Capability.GMS_FUSED to fused.capability)
    override suspend fun diagnose() = base.diagnose() + fused.diagnostics() + listOfNotNull(failure?.let { BackendDiagnostic("GMS_DEGRADED", "UNAVAILABLE", it) })
    override suspend fun prepare(): BackendResult {
        val result = base.prepare()
        if (result is BackendResult.Failure) return result
        failure = null
        return try { fused.prepare(); BackendResult.Success }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { BackendResult.Failure("GMS_CLEANUP", error.message ?: text(R.string.gms_cleanup_failed), text(R.string.gms_retry)) }
    }
    override suspend fun start(): BackendResult {
        val result = base.start()
        if (result is BackendResult.Failure) return result
        useFused = false
        try { fused.start(); useFused = true }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { degrade(error, text(R.string.gms_start_failed)) }
        return BackendResult.Success
    }
    override suspend fun publish(sample: LocationSample, scenarioId: String?): BackendResult {
        val result = base.publish(sample, scenarioId)
        if (result is BackendResult.Failure) return result
        if (useFused) try {
            val providerSample = providerMixer.mix(sample)[ProviderKind.FUSED]
            if (providerSample == null) fused.publish(sample) else fused.publish(providerSample)
        }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { degrade(error, text(R.string.gms_publish_failed)) }
        return BackendResult.Success
    }
    private suspend fun degrade(error: Exception, fallback: String) {
        useFused = false
        failure = error.message ?: fallback
        // A stale fused mock fix can mask healthy platform providers: disable it on degradation.
        try { fused.stop() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (cleanup: Exception) { failure += "; " + text(R.string.gms_retry_cleanup, cleanup.message) }
    }
    override suspend fun pause() = base.pause()
    override suspend fun resume() = base.resume()
    override suspend fun stop(): BackendResult {
        useFused = false
        val result = base.stop()
        return try { fused.stop(); result }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { BackendResult.Failure("GMS_CLEANUP", error.message ?: text(R.string.gms_cleanup), text(R.string.gms_retry)) }
    }
    override suspend fun release() = stop()
}
