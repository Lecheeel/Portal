package com.system.location.service.backend

import com.system.location.service.backend.mock.MockText
import com.system.location.service.backend.mock.*
import com.system.location.service.core.backend.BackendResult
import com.system.location.service.core.backend.BackendDiagnostic
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.core.location.LocationSample
import com.system.location.service.core.providers.ProviderSample
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

internal val testText = MockText { id, args -> "$id: ${args.joinToString()}" }

class MockProviderBackendTest {
    private class Port : MockProviderPort {
        var allowed = true
        val registered = linkedSetOf<String>()
        val enabled = mutableSetOf<String>()
        val fixes = mutableListOf<Pair<String, LocationSample>>()
        val providerSamples = mutableListOf<Pair<String, ProviderSample>>()
        var failRegister: String? = null
        var failEnable: String? = null
        var failPublish = false
        var failRemove = false
        var missing: String? = null
        var missingAlways = false
        var registrations = 0
        var flushes = 0
        var optional = false
        var rejectUnauthorizedCleanup = false
        var afterPublish: ((String) -> Unit)? = null
        override fun optionalProviders() = if (optional) setOf("fused") else emptySet()
        var extraDiagnostics: List<BackendDiagnostic> = emptyList()
        override fun diagnostics() = extraDiagnostics
        override fun permissionGranted() = allowed
        override fun pendingProviders() = registered.toSet()
        override fun register(provider: String) {
            registrations++
            registered += provider
            if (failRegister == provider) error("register failed after allocation")
        }
        override fun enable(provider: String, enabled: Boolean) {
            if (enabled && failEnable == provider) error("enable failed")
            if (enabled) this.enabled += provider else this.enabled -= provider
        }
        override fun publish(provider: String, sample: LocationSample) {
            if (missing == provider) { if (!missingAlways) missing = null; throw MissingMockProviderException(provider, text = testText) }
            if (failPublish) throw SecurityException("mock authorization revoked")
            fixes += provider to sample
            afterPublish?.invoke(provider)
        }
        override fun publish(provider: String, sample: ProviderSample) {
            providerSamples += provider to sample
            publish(provider, sample.sample)
        }
        override fun remove(provider: String) {
            if (rejectUnauthorizedCleanup && !allowed) throw MockAuthorizationException("cleanup", testText)
            if (failRemove) throw SecurityException("cleanup denied")
            registered -= provider
        }
        override fun flushRealLocation() { flushes++ }
    }
    private val sample = LocationSample(Wgs84(25.123456789123, 119.12345678912), 15.0, 2f, 3f, 45f, 1, 1)
    @Test fun stoppingTheTestProviderFlushesTheRealProviderCache() = runBlocking {
        val port = Port()
        val backend = MockProviderBackend(port, testText)
        backend.prepare(); backend.start()
        assertEquals(BackendResult.Success, backend.stop())
        assertEquals(1, port.flushes)
    }

    @Test fun revokedAuthorizationStopsBeforeAnySubmissionAndRetainsCleanupForRetry() = runBlocking {
        val port = Port().apply { rejectUnauthorizedCleanup = true }
        val backend = MockProviderBackend(port, testText)
        backend.prepare(); backend.start(); port.allowed = false
        val result = backend.publish(sample) as BackendResult.Failure
        assertEquals("MOCK_PERMISSION_REVOKED", result.stage)
        assertTrue(port.fixes.isEmpty())
        assertEquals(2, port.registrations)
        assertEquals(setOf("gps", "network"), port.registered)
        port.allowed = true
        assertEquals(BackendResult.Success, backend.stop())
        assertTrue(port.registered.isEmpty())
    }
    @Test fun authorizationLossBetweenProvidersCannotReportSuccessOrReregister() = runBlocking {
        val port = Port().apply { afterPublish = { allowed = false } }
        val backend = MockProviderBackend(port, testText)
        backend.prepare(); backend.start()
        val result = backend.publish(sample) as BackendResult.Failure
        assertEquals("MOCK_PERMISSION_REVOKED", result.stage)
        assertEquals(listOf("gps"), port.fixes.map { it.first })
        assertEquals(2, port.registrations)
    }
    @Test fun optionalPlatformFusedFailureDoesNotDisableGpsOrNetworkAndStillCleans() = runBlocking {
        val port = Port().apply { optional = true; failRegister = "fused" }
        val backend = MockProviderBackend(port, testText)
        backend.prepare(); assertEquals(BackendResult.Success, backend.start())
        assertEquals(BackendResult.Success, backend.publish(sample))
        assertEquals(setOf("gps", "network"), port.enabled)
        assertTrue(backend.diagnose().any { it.stage == "OPTIONAL_FUSED" })
        assertEquals(BackendResult.Success, backend.stop()); assertTrue(port.registered.isEmpty())
    }
    @Test fun missingProviderRetriesOnceButPermissionFailureNeverRetries() = runBlocking {
        val port = Port(); val backend = MockProviderBackend(port, testText)
        backend.prepare(); backend.start(); port.missing = "gps"
        assertEquals(BackendResult.Success, backend.publish(sample))
        assertEquals(3, port.registrations)
        port.failPublish = true
        assertTrue(backend.publish(sample) is BackendResult.Failure)
        assertEquals(3, port.registrations)
        assertTrue(port.registered.isEmpty())
    }
    @Test fun recoveryIsBoundedAndCannotReviveAStoppedSession() = runBlocking {
        val port = Port(); val backend = MockProviderBackend(port, testText)
        backend.prepare(); backend.start(); port.missing = "gps"; port.missingAlways = true
        assertTrue(backend.publish(sample) is BackendResult.Failure)
        assertEquals(3, port.registrations)
        backend.stop()
        assertTrue(backend.publish(sample) is BackendResult.Failure)
        assertEquals(3, port.registrations)
    }

    @Test fun providerFieldMasksReachThePortWithEachProviderSample() = runBlocking {
        val port = Port()
        val backend = MockProviderBackend(port, testText)
        backend.prepare(); backend.start()
        assertEquals(BackendResult.Success, backend.publish(sample))

        val gps = port.providerSamples.first { it.first == "gps" }.second
        val network = port.providerSamples.first { it.first == "network" }.second
        assertTrue(gps.has(com.system.location.service.core.providers.ProviderFieldMask.ALTITUDE))
        assertTrue(gps.has(com.system.location.service.core.providers.ProviderFieldMask.SPEED))
        assertFalse(network.has(com.system.location.service.core.providers.ProviderFieldMask.ALTITUDE))
        assertFalse(network.has(com.system.location.service.core.providers.ProviderFieldMask.SPEED))
        assertNull(gps.mslAltitudeMeters)
        backend.stop()
        Unit
    }

    @Test fun reflectionDiagnosticDoesNotClaimDownstreamAcceptanceOrBlockPublishing() = runBlocking {
        val port = Port()
        port.extraDiagnostics = listOf(BackendDiagnostic("MOCK_FLAG_EXPERIMENT", "UNAVAILABLE", "reflection blocked"))
        val backend = MockProviderBackend(port, testText)
        assertTrue(backend.diagnose().contains(port.extraDiagnostics.single()))
        assertEquals(BackendResult.Success, backend.prepare())
        assertEquals(BackendResult.Success, backend.start())
        assertEquals(BackendResult.Success, backend.publish(sample))
        assertEquals(setOf("gps", "network"), port.fixes.map { it.first }.toSet())
        assertEquals(sample.accuracy, port.fixes.first { it.first == "gps" }.second.accuracy, 0f)
        assertEquals(sample.accuracy * 10f, port.fixes.first { it.first == "network" }.second.accuracy, 0f)
        assertTrue(port.fixes.first { it.first == "network" }.second.timeMillis <
            port.fixes.first { it.first == "gps" }.second.timeMillis)
    }

    @Test fun pointAndPausedSamplesShareCompleteLifecycle() = runBlocking {
        val port = Port(); val backend = MockProviderBackend(port, testText)
        assertTrue(backend.start() is BackendResult.Failure)
        assertEquals(BackendResult.Success, backend.prepare())
        assertEquals(BackendResult.Success, backend.start())
        backend.publish(sample)
        assertEquals(setOf("gps", "network"), port.enabled)
        assertEquals(setOf("gps", "network"), port.fixes.map { it.first }.toSet())
        assertEquals(sample.accuracy, port.fixes.first { it.first == "gps" }.second.accuracy, 0f)
        assertEquals(sample.accuracy * 10f, port.fixes.first { it.first == "network" }.second.accuracy, 0f)
        assertEquals(BackendResult.Success, backend.pause())
        backend.publish(sample)
        assertEquals(0f, port.fixes.last().second.speed)
        assertEquals(sample.coordinate, port.fixes.last().second.coordinate)
        assertEquals(BackendResult.Success, backend.resume())
        assertEquals(BackendResult.Success, backend.stop())
        assertEquals(BackendResult.Success, backend.release())
        assertTrue(port.registered.isEmpty()); assertTrue(port.enabled.isEmpty())
    }
    @Test fun permissionDeniedDoesNotAllocateProviders() = runBlocking {
        val port = Port().apply { allowed = false }; val backend = MockProviderBackend(port, testText)
        assertTrue(backend.prepare() is BackendResult.Failure)
        assertTrue(backend.start() is BackendResult.Failure)
        assertTrue(port.registered.isEmpty())
    }
    @Test fun partialRegistrationAndEnableFailuresRollbackBothProviders() = runBlocking {
        for (failEnable in listOf(false, true)) {
            val port = Port().apply { if (failEnable) this.failEnable = "network" else failRegister = "network" }
            val backend = MockProviderBackend(port, testText)
            backend.prepare()
            assertTrue(backend.start() is BackendResult.Failure)
            assertTrue(port.registered.isEmpty()); assertTrue(port.enabled.isEmpty())
        }
    }
    @Test fun publishFailureCleansProvidersAndCleanupCanRetry() = runBlocking {
        val port = Port(); val backend = MockProviderBackend(port, testText)
        backend.prepare(); backend.start(); port.failPublish = true; port.failRemove = true
        assertTrue(backend.publish(sample) is BackendResult.Failure)
        assertTrue(backend.release() is BackendResult.Failure)
        assertEquals(2, port.registered.size)
        port.failRemove = false
        assertEquals(BackendResult.Success, backend.release())
        assertTrue(port.registered.isEmpty())
    }
    @Test fun preparingAfterProcessInterruptionCleansJournaledProviders() = runBlocking {
        val port = Port().apply { registered += "gps" }
        val backend = MockProviderBackend(port, testText)
        assertEquals(BackendResult.Success, backend.prepare())
        assertTrue(port.registered.isEmpty())
        backend.start(); backend.stop()
        assertTrue(port.registered.isEmpty())
    }

    @Test fun stopAfterProcessRecreationCleansJournalWithoutStartingProviders() = runBlocking {
        val port = Port().apply { registered += "gps"; failRemove = true }
        val backend = MockProviderBackend(port, testText)
        assertTrue(backend.stop() is BackendResult.Failure)
        port.failRemove = false
        assertEquals(BackendResult.Success, backend.stop())
        assertTrue(port.registered.isEmpty())
        assertTrue(port.fixes.isEmpty())
    }

    @Test fun sameRouteRuntimePublishesBothProvidersAndFreezesAcrossPause() = runBlocking {
        val port = Port()
        var elapsed = 0L
        val clock = object : com.system.location.service.core.runtime.RuntimeClock {
            override fun nanos() = elapsed * 1_000_000
            override fun millis() = elapsed
        }
        val controller = com.system.location.service.core.runtime.ScenarioController({ MockProviderBackend(port, testText) }, clock)
        val scene = com.system.location.service.core.scenario.Scenario("route", "route", route =
            com.system.location.service.core.scenario.Route("r", "r", listOf(Wgs84(25.0, 119.0), Wgs84(25.01, 119.01))))
        assertTrue(controller.start(scene))
        elapsed = 1000; controller.tick()
        assertTrue(controller.pause())
        val point = controller.state.value.sample!!.coordinate
        elapsed = 90_000; controller.tick()
        val paused = port.fixes.takeLast(2)
        assertEquals(point, paused[0].second.coordinate)
        assertEquals(point, paused[1].second.coordinate)
        assertEquals(0f, paused[0].second.speed)
        assertEquals(0f, paused[1].second.speed)
        controller.resume(); elapsed = 91_000; controller.tick()
        assertNotEquals(point, port.fixes.last().second.coordinate)
        val resumed = port.fixes.takeLast(2)
        assertEquals(resumed[0].second.coordinate, resumed[1].second.coordinate)
        assertTrue(resumed[0].second.speed > 0f)
        assertNotEquals(resumed[0].second.accuracy, resumed[1].second.accuracy)
        assertTrue(controller.stop()); assertTrue(port.registered.isEmpty())
    }
}
