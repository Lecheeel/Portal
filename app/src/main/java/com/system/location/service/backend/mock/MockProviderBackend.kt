package com.system.location.service.backend.mock

import com.system.location.service.R
import com.system.location.service.core.backend.*
import com.system.location.service.core.location.LocationSample
import com.system.location.service.core.providers.ProviderKind
import com.system.location.service.core.providers.ProviderMixer
import com.system.location.service.core.providers.ProviderSample

/** Android operations are injected so partial registration and cleanup can be tested on the JVM. */
interface MockProviderPort {
    fun optionalProviders(): Set<String> = emptySet()
    fun diagnostics(): List<BackendDiagnostic> = emptyList()
    fun permissionGranted(): Boolean
    fun pendingProviders(): Set<String>
    fun register(provider: String)
    fun enable(provider: String, enabled: Boolean)
    fun publish(provider: String, sample: LocationSample)
    fun publish(provider: String, sample: ProviderSample) = publish(provider, sample.sample)
    fun remove(provider: String)
    /** Ask the real hardware/network providers for one fresh fix after the test provider goes away. */
    fun flushRealLocation() {}
}

class MissingMockProviderException(provider: String, cause: Exception? = null, text: MockText = MockText.app) :
    IllegalStateException(text(R.string.provider_missing, provider), cause)
class MockAuthorizationException(operation: String, text: MockText = MockText.app) :
    SecurityException(text(R.string.provider_revoked, operation))

class MockProviderBackend(private val port: MockProviderPort, private val text: MockText = MockText.app) : LocationBackend {
    enum class Phase { IDLE, PREPARED, RUNNING, PAUSED, STOPPED, ERROR }
    var phase = Phase.IDLE
        private set
    private val owned = linkedSetOf<String>()
    private val lastRecovery = mutableMapOf<String, Long>()
    private var recoveryCount = 0
    private val optionalFailures = mutableMapOf<String, String>()
    private val providerMixer = ProviderMixer(useSampleAccuracy = true)
    override val type = BackendType.MOCK_PROVIDER
    override suspend fun diagnose() = listOf(
        BackendDiagnostic("MOCK_PERMISSION", if (port.permissionGranted()) "AVAILABLE" else "REQUIRES_ACTION",
            text(R.string.provider_phase, phase), text(R.string.provider_choose)),
        BackendDiagnostic("PROVIDER_OWNERSHIP", "INFO", text(R.string.provider_pending, port.pendingProviders().joinToString().ifEmpty { text(R.string.provider_none) })),
        BackendDiagnostic("PROVIDER_RECOVERY", "INFO", text(R.string.provider_recovery, recoveryCount))) +
        optionalFailures.map { BackendDiagnostic("OPTIONAL_${it.key.uppercase()}", "UNAVAILABLE", it.value) } + port.diagnostics()
    override val capabilities get() = Capability.entries.associateWith {
        when (it) {
            Capability.STANDARD_MOCK -> CapabilityStatus(
                if (runCatching { port.permissionGranted() }.getOrDefault(false)) Availability.AVAILABLE else Availability.REQUIRES_ACTION,
                text(R.string.provider_standard))
            Capability.BACKGROUND_PLAYBACK -> CapabilityStatus(Availability.AVAILABLE, text(R.string.provider_foreground))
            Capability.GMS_FUSED -> CapabilityStatus(Availability.UNAVAILABLE, text(R.string.provider_gms))
            else -> CapabilityStatus(Availability.UNAVAILABLE, text(R.string.provider_hooks))
        }
    }

    override suspend fun prepare(): BackendResult {
        if (phase in setOf(Phase.RUNNING, Phase.PAUSED)) return failure("PREPARE", text(R.string.provider_stop))
        return guarded("PREPARE") {
            if (!port.permissionGranted()) return@guarded failure("CHECK_MOCK_PERMISSION", text(R.string.provider_permission))
            owned += port.pendingProviders()
            if (owned.isNotEmpty()) {
                val cleanup = cleanup()
                if (cleanup is BackendResult.Failure) return@guarded cleanup
            }
            phase = Phase.PREPARED
            BackendResult.Success
        }
    }

    override suspend fun start(): BackendResult {
        if (phase != Phase.PREPARED) return failure("START_PROVIDER", text(R.string.provider_not_ready))
        return guarded("START_PROVIDER") {
            requireAuthorization { text(R.string.provider_start) }
            for (provider in listOf("gps", "network")) {
                // Track attempted registration too: a platform operation may fail after allocating.
                owned += provider
                port.register(provider)
                port.enable(provider, true)
            }
            optionalFailures.clear()
            for (provider in port.optionalProviders().filter { it == "fused" }) {
                try { owned += provider; port.register(provider); port.enable(provider, true) }
                catch (error: Exception) {
                    optionalFailures[provider] = text(R.string.provider_optional_start, error.message)
                    // Retain ownership on cleanup failure so stop can retry it.
                    runCatching { port.remove(provider) }.onSuccess { owned.remove(provider) }
                }
            }
            phase = Phase.RUNNING
            lastRecovery.clear()
            recoveryCount = 0
            BackendResult.Success
        }
    }

    override suspend fun publish(sample: LocationSample, scenarioId: String?): BackendResult {
        if (phase !in setOf(Phase.RUNNING, Phase.PAUSED)) return failure("PUBLISH", text(R.string.provider_inactive))
        return guarded("PUBLISH") {
            requireAuthorization { text(R.string.provider_publish) }
            val fix = if (phase == Phase.PAUSED) sample.copy(speed = 0f) else sample
            owned.toList().filterNot { it in optionalFailures }.forEach { provider ->
                requireAuthorization { text(R.string.provider_submit_before, provider) }
                try {
                    val providerFix = providerMixer.mix(fix)[providerKind(provider)]
                    if (providerFix == null) port.publish(provider, fix)
                    else publishWithRecovery(provider, providerFix)
                    requireAuthorization { text(R.string.provider_submit_after, provider) }
                }
                catch (error: Exception) {
                    if (error is MockAuthorizationException) throw error
                    if (provider != "fused") throw error
                    optionalFailures[provider] = text(R.string.provider_optional_publish, error.message)
                    runCatching { port.remove(provider) }.onSuccess { owned.remove(provider) }
                }
            }
            BackendResult.Success
        }
    }
    private fun providerKind(provider: String): ProviderKind = when (provider) {
        "gps" -> ProviderKind.GPS
        "network" -> ProviderKind.NETWORK
        "fused" -> ProviderKind.FUSED
        else -> ProviderKind.GPS
    }

    private fun publishWithRecovery(provider: String, fix: ProviderSample) {        try { port.publish(provider, fix) }
        catch (missing: MissingMockProviderException) {
            val previous = lastRecovery[provider]
            if (!port.permissionGranted() || recoveryCount >= 3 ||
                previous != null && fix.sample.elapsedNanos - previous < 5_000_000_000) throw missing
            lastRecovery[provider] = fix.sample.elapsedNanos
            recoveryCount++
            port.register(provider)
            port.enable(provider, true)
            port.publish(provider, fix)
        }
    }
    override suspend fun pause(): BackendResult {
        if (phase != Phase.RUNNING) return failure("PAUSE", text(R.string.provider_paused))
        phase = Phase.PAUSED
        return BackendResult.Success
    }
    override suspend fun resume(): BackendResult {
        if (phase != Phase.PAUSED) return failure("RESUME", text(R.string.provider_running))
        phase = Phase.RUNNING
        return BackendResult.Success
    }
    override suspend fun stop(): BackendResult {
        owned += port.pendingProviders().filter { it in setOf("gps", "network", "fused") }
        return cleanup()
    }
    override suspend fun release(): BackendResult = stop()
    private inline fun requireAuthorization(operation: () -> String) {
        if (!port.permissionGranted()) throw MockAuthorizationException(operation(), text)
    }

    private inline fun guarded(stage: String, action: () -> BackendResult): BackendResult = try { action() }
    catch (error: Exception) {
        val cleanup = cleanup()
        phase = Phase.ERROR
        failure(if (error is MockAuthorizationException) "MOCK_PERMISSION_REVOKED" else stage, (error.message ?: error.javaClass.simpleName) +
            if (cleanup is BackendResult.Failure) "; " + text(R.string.provider_cleanup, cleanup.reason) else "")
    }
    private fun cleanup(): BackendResult {
        val errors = mutableListOf<String>()
        val hadProviders = owned.isNotEmpty()
        owned.toList().asReversed().forEach { provider ->
            // Removal restores the original provider even when disabling it fails.
            runCatching { port.enable(provider, false) }
            try { port.remove(provider); owned.remove(provider) }
            catch (error: Exception) { errors += "$provider: ${error.message ?: error.javaClass.simpleName}" }
        }
        // A test provider leaves its last fix in the platform cache. Wake the real providers so
        // applications that read getLastKnownLocation after stopping do not keep the fake fix.
        if (hadProviders) runCatching { port.flushRealLocation() }
        phase = if (errors.isEmpty()) Phase.STOPPED else Phase.ERROR
        return if (errors.isEmpty()) BackendResult.Success else failure("CLEANUP_PROVIDER", errors.joinToString("; "))
    }
    private fun failure(stage: String, reason: String) = BackendResult.Failure(stage, reason,
        text(R.string.provider_recover))
}
