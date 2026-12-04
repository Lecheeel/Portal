package com.system.location.service.core

import com.system.location.service.core.carrier.CarrierIdentityConfig
import com.system.location.service.core.carrier.CarrierIdentityMode
import com.system.location.service.core.carrier.SimCarrierProfile
import com.system.location.service.core.environment.*
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.core.gnss.*
import com.system.location.service.core.location.LocationSample
import com.system.location.service.core.routing.*
import com.system.location.service.core.runtime.*
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PreparedRuntimeConfigurationTest {
    @Test fun orbitUpdatesArePreparedAtomicallyAndAbsentKeyPreservesAcceptedResource() {
        val resource = com.system.location.service.core.gnss.RinexNavigationResource.import(
            RinexNavigationResourceTest.navigation(), "https://example.org/nav", 1794096000000)
        val payload = com.system.location.service.core.gnss.RinexNavigationResource.encodeWire(resource)
        val original = RuntimeSnapshot()
        val prepared = PreparedRuntimeConfiguration.prepare(mapOf("gnss_navigation" to payload))
        val updated = prepared.applyTo(original)
        assertNull(original.configuration.gnssNavigation)
        assertEquals(resource, updated.configuration.gnssNavigation)
        assertSame(updated.configuration.gnssNavigation,
            PreparedRuntimeConfiguration.prepare(mapOf("min_satellites" to 32)).applyTo(updated).configuration.gnssNavigation)
        assertNull(PreparedRuntimeConfiguration.prepare(mapOf("gnss_navigation" to null)).applyTo(updated).configuration.gnssNavigation)
        for (value in listOf<Any>("broken", 123, "x".repeat(131073))) {
            assertThrows(Exception::class.java) { PreparedRuntimeConfiguration.prepare(mapOf("gnss_navigation" to value)) }
        }
        assertEquals(resource, updated.configuration.gnssNavigation)
    }

    private val route = RoutingConfig(mode = RoutingMode.PER_APP, routes = listOf(AppRoute("test.app", point = Wgs84(1.0, 2.0))))
    private val environment = EnvironmentProfile(EnvironmentSourceType.REPLAY, generatedAtMillis = 100, seed = 42)
    private val initial = RuntimeSnapshot(configRevision = 7, environmentVersion = 3, routing = route,
        environment = environment, configuration = HookConfiguration(wifiFingerprintEnabled = true,
            wifiFingerprintCatalogJson = WifiFingerprintImporter.encodeJson(WifiFingerprintCatalog())))

    @Test fun partialUpdatePreservesUnspecifiedConfigurationAndOneRevision() {
        val result = PreparedRuntimeConfiguration.prepare(mapOf("min_satellites" to 20)).applyTo(initial)
        assertEquals(20, result.configuration.minimumSatellites)
        assertEquals(8L, result.configRevision)
        assertSame(route, result.routing)
        assertSame(environment, result.environment)
        assertEquals(3L, result.environmentVersion)
        assertTrue(result.configuration.wifiFingerprintEnabled)
        assertEquals(initial.configuration.wifiFingerprintCatalogJson, result.configuration.wifiFingerprintCatalogJson)
    }

    @Test fun carrierIdentityIsDecodedAndCanBeClearedAtomically() {
        val config = CarrierIdentityConfig(
            mode = CarrierIdentityMode.GLOBAL,
            sims = listOf(SimCarrierProfile(
                slot = 1, countryIso = "CN", mcc = 460, mnc = 0, mncDigits = 2,
                carrierName = "中国移动", operatorName = "China Mobile",
            )),
        )
        val json = Json.encodeToString(CarrierIdentityConfig.serializer(), config)
        val result = PreparedRuntimeConfiguration.prepare(mapOf(
            "carrier_identity_enabled" to true,
            "carrier_identity_json" to json,
        )).applyTo(initial)
        assertTrue(result.configuration.carrierIdentityEnabled)
        assertEquals(config, result.configuration.carrierIdentity)
        val cleared = PreparedRuntimeConfiguration.prepare(mapOf(
            "carrier_identity_enabled" to false,
            "carrier_identity_json" to "",
        )).applyTo(result)
        assertFalse(cleared.configuration.carrierIdentityEnabled)
        assertNull(cleared.configuration.carrierIdentity)
    }

    @Test fun batterySimulationTargetsAndLevelUpdateAtomically() {
        val configured = PreparedRuntimeConfiguration.prepare(mapOf(
            "battery_simulation_enabled" to true,
            "battery_simulation_level" to 23,
            "battery_targets" to "com.example.first,com.example.second",
        )).applyTo(initial)

        assertTrue(configured.configuration.batterySimulationEnabled)
        assertEquals(23, configured.configuration.batterySimulationLevel)
        assertEquals(setOf("com.example.first", "com.example.second"), configured.configuration.batteryTargets)

        val partial = PreparedRuntimeConfiguration.prepare(mapOf("battery_simulation_level" to 81)).applyTo(configured)
        assertTrue(partial.configuration.batterySimulationEnabled)
        assertEquals(81, partial.configuration.batterySimulationLevel)
        assertEquals(configured.configuration.batteryTargets, partial.configuration.batteryTargets)

        assertThrows(IllegalArgumentException::class.java) {
            PreparedRuntimeConfiguration.prepare(mapOf("battery_simulation_level" to 101))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PreparedRuntimeConfiguration.prepare(mapOf("battery_targets" to "not a package"))
        }
    }

    @Test fun gnssPolicyUpdatesAtomicallyAndSurvivesRuntimeSerialization() {
        val changed = PreparedRuntimeConfiguration.prepare(mapOf("gnss_mode" to "AUTONOMOUS",
            "gnss_minimum_policy" to "GUARANTEE_QUANTITY", "gnss_environment" to "INDOOR",
            "gnss_virtual_seed" to 123L)).applyTo(initial)
        val policy = changed.configuration.gnssSimulation
        assertEquals(GnssSimulationMode.AUTONOMOUS, policy.mode)
        assertEquals(GnssMinimumPolicy.GUARANTEE_QUANTITY, policy.minimumPolicy)
        assertEquals(GnssSimulationEnvironment.INDOOR, policy.environment)
        assertEquals(123L, policy.virtualSeed)
        val partial = PreparedRuntimeConfiguration.prepare(mapOf("gnss_mode" to "REPLAY")).applyTo(changed)
        assertEquals(policy.copy(mode = GnssSimulationMode.REPLAY), partial.configuration.gnssSimulation)
        val wire = Json.encodeToString(HookConfiguration.serializer(), changed.configuration)
        assertEquals(policy, Json.decodeFromString(HookConfiguration.serializer(), wire).gnssSimulation)
        assertEquals(GnssSimulationPolicy(), Json.decodeFromString(HookConfiguration.serializer(), "{}").gnssSimulation)
        for (invalid in listOf(mapOf("gnss_mode" to "UNKNOWN"), mapOf("gnss_minimum_policy" to "UNKNOWN"),
            mapOf("gnss_environment" to true), mapOf("gnss_virtual_seed" to 123))) {
            assertThrows(IllegalArgumentException::class.java) { PreparedRuntimeConfiguration.prepare(invalid) }
        }
    }

    @Test fun explicitNullClearsAndBlankLegacyStringsClear() {
        for (clear in listOf(null, "", " ")) {
            val result = PreparedRuntimeConfiguration.prepare(mapOf("routing_json" to clear,
                "environment_json" to clear, "wifi_fingerprint_json" to clear, "gnss_capture" to clear)).applyTo(initial)
            assertNull(result.routing)
            assertNull(result.environment)
            assertNull(result.configuration.wifiFingerprintCatalogJson)
            assertNull(result.configuration.gnssSource)
            assertEquals(4L, result.environmentVersion)
        }
    }

    @Test fun invalidFieldRejectsWholeBatchWithoutPublication() {
        val badValues = mapOf<String, Any?>("min_satellites" to 129, "accuracy" to Float.NaN,
            "report_interval" to 49L, "sensor_variation" to 0.6, "environment_ap_count" to 2,
            "altitude" to Double.POSITIVE_INFINITY, "speed" to -1.0, "enable" to "true",
            "disable_fused_location" to null, "cell_mode" to "UNKNOWN", "environment_source" to null,
            "routing_json" to "{bad", "environment_json" to "{}", "wifi_fingerprint_json" to "broken",
            "gnss_capture" to 123)
        val store = RuntimeSnapshotStore(initial)
        for ((key, bad) in badValues) {
            assertThrows("Must reject $key", IllegalArgumentException::class.java) {
                val prepared = PreparedRuntimeConfiguration.prepare(mapOf("enable" to true, key to bad))
                store.update(prepared::applyTo)
            }
            assertSame(initial, store.current())
        }
    }

    @Test fun corruptOptionalCaptureDoesNotRejectRequiredConfiguration() {
        val result = PreparedRuntimeConfiguration.prepare(mapOf("enable" to true,
            "min_satellites" to 20, "gnss_capture" to "{broken")).applyTo(initial)
        assertTrue(result.configuration.enabled)
        assertEquals(20, result.configuration.minimumSatellites)
        assertNull(result.configuration.gnssSource)
        assertTrue(result.configuration.gnssCaptureRejected)
        val partial = PreparedRuntimeConfiguration.prepare(mapOf("min_satellites" to 21)).applyTo(result)
        assertTrue(partial.configuration.gnssCaptureRejected)
        val cleared = PreparedRuntimeConfiguration.prepare(mapOf("gnss_capture" to null)).applyTo(partial)
        assertFalse(cleared.configuration.gnssCaptureRejected)
        assertEquals(21, cleared.configuration.minimumSatellites)
    }

    @Test fun corruptOptionalCaptureCannotHideInvalidRequiredSettingOrOversizePayload() {
        assertThrows(IllegalArgumentException::class.java) {
            PreparedRuntimeConfiguration.prepare(mapOf("gnss_capture" to "broken", "min_satellites" to -1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PreparedRuntimeConfiguration.prepare(mapOf("gnss_capture" to "x".repeat(262_145)))
        }
    }

    @Test fun corruptReplacementPreservesLastDecodedSourceAndSuccessfulReplacementClearsDiagnostic() {
        val capture = GnssCapture(deviceModel = "test", osVersion = "test", startedAtMillis = 1000,
            endedAtMillis = 61000, frames = (0..60).map {
                GnssObservationFrame(1000L + it * 1000, Wgs84(30.0, 120.0), satellites = listOf(
                    GnssSatellite(Constellation.GPS, 1, 30f, 100f, 35f, true, true, true)))
            })
        val payload = GnssCaptureWire.encode(capture)
        val previous = CapturedGnssSource.prepare(payload)!!
        val ready = initial.copy(configuration = initial.configuration.copy(gnssSource = previous))
        val rejected = PreparedRuntimeConfiguration.prepare(mapOf("gnss_capture" to "broken"), previous)
            .applyTo(ready)
        assertSame(previous, rejected.configuration.gnssSource)
        assertTrue(rejected.configuration.gnssCaptureRejected)
        val repaired = PreparedRuntimeConfiguration.prepare(mapOf("gnss_capture" to payload), previous)
            .applyTo(rejected)
        assertSame(previous, repaired.configuration.gnssSource)
        assertFalse(repaired.configuration.gnssCaptureRejected)
    }

    @Test fun decodesCompleteBatchAndKeepsExistingActiveSpeed() {
        val prepared = PreparedRuntimeConfiguration.prepare(mapOf("enable" to true, "speed" to 100.0,
            "accuracy" to 8f, "enable_nmea" to false, "min_satellites" to 30,
            "routing_json" to Json.encodeToString(RoutingConfig.serializer(), route),
            "environment_json" to EnvironmentProfileCodec.encode(environment), "cell_mode" to "AUTO",
            "environment_source" to "REPLAY", "sensor_cadence_scale" to 1.5))
        val result = prepared.applyTo(RuntimeSnapshot(speedMps = 5.0))
        assertTrue(result.configuration.enabled)
        assertFalse(result.configuration.nmeaEnabled)
        assertEquals(30, result.configuration.minimumSatellites)
        assertEquals(8f, result.accuracyMeters)
        assertEquals(5.0, result.speedMps, 0.0)
        assertEquals(route, result.routing)
        assertEquals(environment, result.environment)
        assertEquals(CellMode.AUTO, result.cellMode)
        assertEquals(EnvironmentSourceMode.REPLAY, result.environmentSourceMode)
        assertEquals(1.5, result.configuration.sensorCadenceScale, 0.0)
        val stopped = PreparedRuntimeConfiguration.prepare(mapOf("enable" to false, "speed" to 100.0)).applyTo(result)
        assertEquals(100.0, stopped.speedMps, 0.0)
    }

    @Test fun preparedPatchMergesAgainstLatestStateAndCopiesCallerInput() {
        val input = mutableMapOf<String, Any?>("min_satellites" to 22)
        val prepared = PreparedRuntimeConfiguration.prepare(input)
        input["min_satellites"] = 33
        val sample = LocationSample(Wgs84(3.0, 4.0), 10.0, 5f, 2f, 90f, 1000, 1000)
        val latest = initial.copy(configRevision = 20, sample = sample, latitude = 3.0,
            configuration = initial.configuration.copy(enabled = true, nmeaEnabled = false))
        val result = prepared.applyTo(latest)
        assertSame(sample, result.sample)
        assertEquals(3.0, result.latitude, 0.0)
        assertEquals(21L, result.configRevision)
        assertEquals(22, result.configuration.minimumSatellites)
        assertTrue(result.configuration.enabled)
        assertFalse(result.configuration.nmeaEnabled)
        assertEquals(result, prepared.applyTo(latest))
    }

    @Test fun stepSettingsDefaultToAutomaticXposedAndKeepSavedCadenceOnToggle() {
        val defaults = initial.configuration.stepSimulation
        assertTrue(defaults.usesXposed)
        assertNull(defaults.fixedCadence)
        val manual = PreparedRuntimeConfiguration.prepare(mapOf(
            "step_simulation_method" to "NATIVE", "step_simulation_automatic" to false,
            "step_simulation_cadence" to 145,
        )).applyTo(initial)
        assertTrue(manual.configuration.stepSimulation.usesNative)
        assertEquals(145, manual.configuration.stepSimulation.fixedCadence)
        val disabled = PreparedRuntimeConfiguration.prepare(mapOf("step_simulation_enabled" to false)).applyTo(manual)
        assertFalse(disabled.configuration.stepSimulation.usesNative)
        assertEquals(145, disabled.configuration.stepSimulation.fixedCadence)
        assertThrows(IllegalArgumentException::class.java) {
            PreparedRuntimeConfiguration.prepare(mapOf("step_simulation_cadence" to 221))
        }
    }
}
