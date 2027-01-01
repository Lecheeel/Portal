package com.system.location.service

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.core.environment.*
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.environment.EnvironmentStore
import com.system.location.service.ext.*
import com.system.location.service.gnss.gnssReplayOnStart
import com.system.location.service.gnss.replayEnvironmentName
import com.system.location.service.runtime.ScenarioRuntime
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class QuickReplayUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    @get:Rule val full = FullModeFixture()

    @Test fun mapChoicesSurviveRecreationAndAreSharedByBothPages() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertFalse("Preserve a running simulation", ScenarioRuntime.state.value.isActive)
        val keys = listOf("enableMockWifi", "disableWifiScan", "environmentSourceMode", "environmentReplayJson",
            "replayEnvironmentName", "gnssReplayOnStart", "gnssSimulationMode")
        val original = context.sharedPrefs.all.filterKeys { it in keys }
        val name = "quick-replay-${UUID.randomUUID()}"
        val store = EnvironmentStore(context)
        val profile = EnvironmentProfile(source = EnvironmentSourceType.REPLAY, origin = Wgs84(30.0, 120.0),
            originAccuracyMeters = 10.0, generatedAtMillis = System.currentTimeMillis(), seed = 42,
            wifi = listOf(WifiAp("test-ap", "A4:50:46:12:34:56", -55, 2412, 1)))
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        try {
            store.save(name, profile)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.onNodeWithContentDescription(uiText(R.string.home_replay)).performClick()
                compose.onNodeWithText(uiText(R.string.replay_environment)).performClick()
                compose.waitUntil(15_000) { compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(name).performClick()
                compose.waitUntil(5_000) { context.replayEnvironmentName == name }
                assertTrue(context.mockWifiEnabled)
                assertEquals("REPLAY", context.environmentSourceMode)
                assertEquals(profile, EnvironmentProfileCodec.decode(context.environmentReplayJson))
                compose.onNodeWithText(uiText(R.string.replay_environment)).performClick()
                compose.onNodeWithText(uiText(R.string.replay_procedural)).performClick()
                compose.waitUntil(5_000) { context.environmentSourceMode == "PROCEDURAL" }
                assertEquals("", context.environmentReplayJson)
                compose.onNodeWithText(uiText(R.string.replay_environment)).performClick()
                compose.onNodeWithText(name).performClick()
                compose.waitUntil(5_000) { context.replayEnvironmentName == name }
                compose.waitUntil(5_000) { compose.onAllNodes(hasText(uiText(R.string.replay_satellites)) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(uiText(R.string.replay_satellites)).performClick()
                compose.onNodeWithText(uiText(R.string.replay_sky_hint)).performClick()
                compose.waitUntil(5_000) { context.gnssReplayOnStart }
                assertEquals("AUTONOMOUS", context.sharedPrefs.getString("gnssSimulationMode", null))
                assertFalse("Choosing replay must not secretly start location", ScenarioRuntime.state.value.isActive)
                scenario.recreate()
                compose.onNodeWithText(name).assertExists()
                compose.onNodeWithText(uiText(R.string.replay_sky)).assertExists()
                captureUi("home-quick-replay")
                compose.onNodeWithText(uiText(R.string.replay_manage)).performClick()
                compose.waitForPage(scenario, R.id.nav_environment_library)
                compose.scrollToText(name).assertIsDisplayed()
                compose.openPage(scenario, R.id.nav_satellite_settings)
                compose.onNodeWithText(uiText(R.string.replay_sky)).assertExists()
                compose.onNodeWithText("真实卫星 · 实时观测").assertDoesNotExist()
                captureUi("satellite-quick-replay")
                compose.onNodeWithText(uiText(R.string.replay_satellites)).performClick()
                compose.onNodeWithText(uiText(R.string.replay_disable_satellites)).performClick()
                compose.waitUntil(5_000) { !context.gnssReplayOnStart }
                assertEquals("OFF", context.sharedPrefs.getString("gnssSimulationMode", null))
                scenario.recreate()
                compose.onNodeWithText(uiText(R.string.replay_off)).assertExists()
                assertEquals(uiText(R.string.simulation_group_title), uiText(R.string.simulation_title))
            }
        } finally {
            store.delete(name)
            context.sharedPrefs.edit().apply {
                keys.forEach(::remove)
                original.forEach { (key, value) -> when (value) {
                    is String -> putString(key, value)
                    is Boolean -> putBoolean(key, value)
                } }
            }.commit()
        }
    }
}
