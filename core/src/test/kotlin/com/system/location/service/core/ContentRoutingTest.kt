package com.system.location.service.core

import com.system.location.service.core.routing.*
import org.junit.Test
import org.junit.Assert.assertEquals
import kotlinx.serialization.json.Json

class ContentRoutingTest {
    @Test fun scopeAndLegacyExclusionsSurviveEditsAndSerialization() {
        val old = Json.decodeFromString(RoutingConfig.serializer(), """{"mode":"PER_APP","deniedPackages":["old"]}""")
        val edited = old.withPolicies(setOf(RouteContent.WIFI, RouteContent.BLE), AppListPolicy(true, setOf("one")))
            .withPolicies(setOf(RouteContent.LOCATION), AppListPolicy(false, setOf("one")))
        val saved = Json.decodeFromString(RoutingConfig.serializer(), Json.encodeToString(RoutingConfig.serializer(), edited))
        assertEquals(edited, saved)
        fun decide(type: RouteContent, vararg names: String) = RoutingTable(saved, type).decision(10021, names.toList(), false)
        assertEquals(RoutingDecision.Deny, decide(RouteContent.LOCATION, "ONE"))
        assertEquals(RoutingDecision.Global, decide(RouteContent.WIFI, "one"))
        assertEquals(RoutingDecision.Deny, decide(RouteContent.BLE, "one", "two"))
        assertEquals(RoutingDecision.Deny, decide(RouteContent.WIFI))
        assertEquals(RoutingDecision.Global, decide(RouteContent.GNSS, "two"))
        assertEquals(RoutingDecision.Deny, decide(RouteContent.GNSS, "old"))
        val cleared = saved.withDeniedPackages(emptySet())
        assertEquals(RoutingMode.PER_APP, cleared.mode)
        assertEquals(RoutingMode.GLOBAL, cleared.withPolicies(saved.policies.keys, null).mode)
    }
}
