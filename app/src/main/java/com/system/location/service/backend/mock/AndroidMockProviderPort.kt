package com.system.location.service.backend.mock

import com.system.location.service.R
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.Context
import android.location.Criteria
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import androidx.core.location.LocationManagerCompat
import com.system.location.service.core.backend.BackendDiagnostic
import com.system.location.service.core.location.LocationSample
import com.system.location.service.core.providers.ProviderKind
import com.system.location.service.core.providers.ProviderMixer
import com.system.location.service.core.providers.ProviderSample
import com.system.location.service.ext.experimentalClearMockFlag
import com.system.location.service.ext.platformFusedEnabled

/** Standard mock APIs, with an opt-in local reflection experiment before submission. */
class AndroidMockProviderPort(context: Context) : MockProviderPort {
    private val text = MockText.app
    private val context = context.applicationContext
    private val manager = context.getSystemService(LocationManager::class.java)
    private val journal = context.getSharedPreferences("mock_provider_ownership", Context.MODE_PRIVATE)
    private val mockFlagExperiment = MockFlagExperiment()
    @Volatile private var lastFlagOutcome: MockFlagExperiment.Outcome? = null
    private var experimentWasEnabled = false
    override fun optionalProviders() = if (context.platformFusedEnabled) setOf("fused") else emptySet()
    override fun diagnostics(): List<BackendDiagnostic> {
        val enabled = context.experimentalClearMockFlag
        val outcome = lastFlagOutcome
        return listOf(BackendDiagnostic("PLATFORM_FUSED", if (context.platformFusedEnabled) "EXPERIMENTAL" else "DISABLED",
            text(R.string.provider_fused, if (context.platformFusedEnabled) text(R.string.provider_selected) else text(R.string.provider_disabled))), BackendDiagnostic("MOCK_FLAG_EXPERIMENT",
            if (!enabled) "DISABLED" else if (outcome == null) "PENDING" else if (outcome.invoked) "LOCAL_ONLY" else "UNAVAILABLE",
            if (!enabled) text(R.string.provider_experiment_off) else outcome?.detail ?: text(R.string.provider_waiting),
            text(R.string.provider_notice)))
    }
    override fun permissionGranted() = context.getSystemService(AppOpsManager::class.java)
        .unsafeCheckOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    override fun pendingProviders(): Set<String> = journal.getStringSet("providers", emptySet())!!.toSet()
    private fun record(providers: Set<String>) {
        check(journal.edit().putStringSet("providers", providers).commit()) { text(R.string.provider_journal) }
    }
    private inline fun requireAuthorization(operation: () -> String) {
        if (!permissionGranted()) throw MockAuthorizationException(operation(), text)
    }
    @Suppress("DEPRECATION")
    @SuppressLint("WrongConstant") // The legacy overload defines these values in Criteria.
    override fun register(provider: String) {
        requireAuthorization { text(R.string.provider_register_before, provider) }
        record(pendingProviders() + provider)
        val requiresNetwork = provider == LocationManager.NETWORK_PROVIDER
        val requiresSatellite = provider == LocationManager.GPS_PROVIDER
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.addTestProvider(provider, ProviderProperties.Builder()
                .setHasNetworkRequirement(requiresNetwork)
                .setHasSatelliteRequirement(requiresSatellite)
                .setHasAltitudeSupport(true).setHasSpeedSupport(true).setHasBearingSupport(true)
                .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
                .setAccuracy(ProviderProperties.ACCURACY_FINE).build())
        } else {
            manager.addTestProvider(provider, requiresNetwork, requiresSatellite,
                /* requiresCell = */ false, /* hasMonetaryCost = */ false,
                /* supportsAltitude = */ true, /* supportsSpeed = */ true, /* supportsBearing = */ true,
                Criteria.POWER_LOW, Criteria.ACCURACY_FINE)
        }
        requireAuthorization { text(R.string.provider_register_after, provider) }
    }
    override fun enable(provider: String, enabled: Boolean) {
        requireAuthorization { text(R.string.provider_set_before, provider) }
        manager.setTestProviderEnabled(provider, enabled)
        requireAuthorization { text(R.string.provider_set_after, provider) }
    }
    override fun publish(provider: String, sample: LocationSample) {
        val kind = when (provider) {
            LocationManager.GPS_PROVIDER -> ProviderKind.GPS
            LocationManager.NETWORK_PROVIDER -> ProviderKind.NETWORK
            "fused" -> ProviderKind.FUSED
            else -> error("No provider model for $provider")
        }
        val providerSample = ProviderMixer(useSampleAccuracy = true).mix(sample)[kind]
            ?: error("No provider model for $provider")
        publish(provider, providerSample)
    }
    override fun publish(provider: String, sample: ProviderSample) {
        requireAuthorization { text(R.string.provider_submit_before, provider) }
        val location = sample.toLocation(provider)
        val enabled = context.experimentalClearMockFlag
        if (enabled) {
            val outcome = mockFlagExperiment.clear(location)
            if (!experimentWasEnabled || outcome != lastFlagOutcome) {
                Log.i("MockFlagExperiment", outcome.detail)
            }
            lastFlagOutcome = outcome
        } else {
            lastFlagOutcome = null
        }
        experimentWasEnabled = enabled
        try { manager.setTestProviderLocation(provider, location) }
        catch (error: IllegalArgumentException) {
            val message = error.message.orEmpty().lowercase(java.util.Locale.ROOT)
            if (listOf("not a test provider", "doesn't exist", "does not exist", "unknown provider").any { message.contains(it) }) throw MissingMockProviderException(provider, error)
            throw error
        }
        requireAuthorization { text(R.string.provider_submit_after, provider) }
    }
    override fun remove(provider: String) {
        requireAuthorization { text(R.string.provider_clean_before, provider) }
        try { manager.removeTestProvider(provider) }
        catch (_: IllegalArgumentException) { /* Already removed by Android; cleanup is idempotent. */ }
        // A denied/no-op removal must not discard the durable cleanup obligation.
        requireAuthorization { text(R.string.provider_clean_after, provider) }
        record(pendingProviders() - provider)
    }

    /**
     * Removing a test provider does not invalidate the platform's cached fix. Ask each real
     * provider for one current location so a subsequent getLastKnownLocation is hardware-backed.
     */
    override fun flushRealLocation() {
        val handler = Handler(Looper.getMainLooper())
        listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        ).forEach { provider ->
            val enabled = runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
            if (!enabled) return@forEach
            val signal = CancellationSignal()
            handler.postDelayed({ runCatching { signal.cancel() } }, FLUSH_TIMEOUT_MS)
            try {
                LocationManagerCompat.getCurrentLocation(manager, provider, signal, context.mainExecutor) { _ ->
                    // The provider's own last-location cache is updated by the platform.
                }
            } catch (_: SecurityException) {
                // A best-effort cache refresh must not fail provider cleanup.
            } catch (_: Exception) {
                // Providers can disappear while cleanup is in progress.
            }
        }
    }

    private companion object {
        const val FLUSH_TIMEOUT_MS = 15_000L
    }
}
