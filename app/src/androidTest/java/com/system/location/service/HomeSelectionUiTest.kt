package com.system.location.service

import android.app.AppOpsManager
import android.content.Context
import android.content.SharedPreferences
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.core.repository.SavedLocation
import com.system.location.service.core.repository.SavedRoute
import com.system.location.service.core.runtime.FileConfigStore
import com.system.location.service.core.runtime.RuntimePhase
import com.system.location.service.core.runtime.RuntimeState
import com.system.location.service.core.scenario.Route
import com.system.location.service.core.scenario.RouteMode
import com.system.location.service.data.repository.LibraryRepositories
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.runtime.ScenarioRuntime
import com.system.location.service.ui.mock.RockerOverlay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class HomeSelectionUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Before fun fixture() {
        acceptSelectedMapForUiTest()
        grantUiPermissions()
    }

    @Test fun dashboardTracksRouteAndClearsSamplesOnStop() = withSavedTargets { _, route ->
        withMockRuntime(speed = 6f) {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                selectSavedTarget(uiText(R.string.home_routes), route.route.name)
                compose.onNodeWithText(uiText(R.string.home_start)).performClick()
                awaitRunning(route.route.name)
                val panel = hasAnyAncestor(hasTestTag("home-runtime-panel"))
                compose.onNode(hasText(uiText(R.string.ui_runtime_title)) and panel).assertDoesNotExist()
                compose.onNode(hasText("km/h", substring = true) and panel).assertDoesNotExist()
                compose.onNode(hasText(uiText(R.string.phase_running), substring = true) and panel).assertDoesNotExist()
                compose.openPage(scenario, R.id.nav_runtime)
                compose.scrollToText("km/h", substring = true).assertIsDisplayed()
                val progress = hasContentDescription(uiText(R.string.dashboard_progress))
                val range = compose.scrollTo(progress).assertIsDisplayed().fetchSemanticsNode()
                    .config[SemanticsProperties.ProgressBarRangeInfo]
                assertEquals(0f..1f, range.range)
                assertTrue(range.current in range.range)
                compose.scrollToText(uiText(R.string.dashboard_pause)).assertHasClickAction().performClick()
                compose.waitUntil(10_000) { ScenarioRuntime.state.value.phase == RuntimePhase.PAUSED }
                compose.scrollTo(hasText(uiText(R.string.overlay_paused)) and hasAnyAncestor(hasTestTag("dashboard-motion"))).assertIsDisplayed()
                val paused = requireNotNull(ScenarioRuntime.state.value.sample)
                val coordinates = "%.6f, %.6f".format(java.util.Locale.ROOT, paused.latitude, paused.longitude)
                compose.waitUntil(5000) { compose.onAllNodesWithText(coordinates).fetchSemanticsNodes().isNotEmpty() }
                val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                compose.scrollToText(coordinates).assertIsDisplayed()
                    .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
                assertEquals(coordinates, layouts.single().layoutInput.text.text)
                assertFalse(layouts.single().didOverflowHeight)
                captureUi("dashboard-paused")
                compose.scrollToText(uiText(R.string.dashboard_resume)).assertHasClickAction().performClick()
                compose.waitUntil(10_000) { ScenarioRuntime.state.value.phase == RuntimePhase.RUNNING }
                compose.waitUntil(10_000) {
                    compose.onAllNodes(hasText(uiText(R.string.phase_running)) and hasAnyAncestor(hasTestTag("dashboard-motion")))
                        .fetchSemanticsNodes().isNotEmpty() && ScenarioRuntime.state.value.progress > 0
                }
                compose.onNodeWithText(uiText(R.string.sat_predicted)).assertDoesNotExist()
                compose.onNodeWithText("模拟配置").assertDoesNotExist()
                captureUi("dashboard-running")
                compose.scrollToText(uiText(R.string.notify_stop)).assertHasClickAction().performClick()
                compose.waitUntil(10_000) { ScenarioRuntime.state.value.phase == RuntimePhase.STOPPED }
                compose.scrollToText(uiText(R.string.dashboard_wait)).assertIsDisplayed()
                compose.onNode(progress).assertDoesNotExist()
                compose.onNodeWithText("km/h", substring = true).assertDoesNotExist()
                compose.scrollToText(uiText(R.string.sat_live)).assertIsDisplayed()
            }
        }
    }

    @Test fun mapActionsAndPlaybackRemainAccessible() = withSavedTargets { _, route ->
        withMockRuntime {
            ActivityScenario.launch(MainActivity::class.java).use {
                fun icon(id: Int) = compose.onNodeWithContentDescription(uiText(id))
                    .assertIsDisplayed().assertHasClickAction()
                    .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
                fun checkLayout(active: Boolean) {
                    val search = compose.onNodeWithTag("home-search-controls").fetchSemanticsNode().boundsInRoot
                    val panel = compose.onNodeWithTag("home-runtime-panel").fetchSemanticsNode().boundsInRoot
                    assertTrue(search.bottom <= panel.top)
                    val actions = listOf(R.string.home_layers, R.string.home_target, R.string.home_replay,
                        R.string.home_coordinates, if (active) R.string.home_center_mock else R.string.home_center_real)
                    val bounds = actions.map { icon(it).fetchSemanticsNode().boundsInRoot }
                    for ((index, rect) in bounds.withIndex()) {
                        assertFalse("${uiText(actions[index])}: $rect vs $panel", rect.overlaps(panel))
                        assertFalse(rect.overlaps(search))
                        assertFalse(bounds.take(index).any { it.overlaps(rect) })
                    }
                    for (id in listOf(if (active) R.string.home_switch else R.string.home_start, R.string.home_stop)) {
                        compose.onNodeWithText(uiText(id)).assertIsDisplayed().assertHasClickAction()
                        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                        compose.onNodeWithText(uiText(id), useUnmergedTree = true)
                            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
                        val layout = layouts.single()
                        assertFalse(uiText(id), layout.didOverflowHeight || layout.isLineEllipsized(layout.lineCount - 1))
                    }
                }
                icon(R.string.home_menu)
                icon(R.string.home_search).assert(SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription, uiText(R.string.common_collapsed)))
                checkLayout(false)
                selectSavedTarget(uiText(R.string.home_routes), route.route.name)
                compose.onNodeWithText(uiText(R.string.home_start)).performClick()
                awaitRunning(route.route.name)
                checkLayout(true)
                icon(R.string.home_pause).performClick()
                compose.waitUntil(10_000) { ScenarioRuntime.state.value.phase == RuntimePhase.PAUSED }
                icon(R.string.home_resume).performClick()
                compose.waitUntil(10_000) { ScenarioRuntime.state.value.phase == RuntimePhase.RUNNING }
                stopFromHome()
                icon(R.string.home_center_real)
            }
        }
    }

    @Test fun homePausesResumesAndStopsTheActiveRouteAcrossRecreation() = withSavedTargets { _, route ->
        withMockRuntime {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.onNodeWithContentDescription(uiText(R.string.home_pause)).assertDoesNotExist()
                selectSavedTarget(uiText(R.string.home_routes), route.route.name)
                compose.onNodeWithText(uiText(R.string.home_start)).performClick()
                awaitRunning(route.route.name)
                scenario.onActivity { it.openDrawer() }
                compose.onNodeWithTag("drawer-mode").assertIsDisplayed()
                compose.onNodeWithTag("drawer-mode-slider").assertDoesNotExist()
                scenario.onActivity { it.systemBackForUiTest() }
                compose.onNodeWithContentDescription(uiText(R.string.home_pause)).assertIsEnabled().performClick()
                compose.waitUntil(10_000) { ScenarioRuntime.state.value.phase == RuntimePhase.PAUSED }
                val session = ScenarioRuntime.state.value.scenarioId
                compose.onNodeWithContentDescription(uiText(R.string.home_resume)).assertIsEnabled()
                compose.onNodeWithText("${uiText(R.string.overlay_paused)} · APP · ${route.route.name}").assertDoesNotExist()
                scenario.recreate()
                compose.onNodeWithContentDescription(uiText(R.string.home_resume)).assertIsEnabled()
                assertEquals(session, ScenarioRuntime.state.value.scenarioId)
                assertEquals(RuntimePhase.PAUSED, ScenarioRuntime.state.value.phase)
                captureUi("home-route-paused")
                compose.onNodeWithContentDescription(uiText(R.string.home_resume)).performClick()
                compose.waitUntil(10_000) { ScenarioRuntime.state.value.phase == RuntimePhase.RUNNING }
                compose.onNodeWithContentDescription(uiText(R.string.home_pause)).assertIsEnabled()
                stopFromHome()
                compose.onNodeWithContentDescription(uiText(R.string.home_pause)).assertDoesNotExist()
                compose.onNodeWithText("${uiText(R.string.phase_stopped)} · APP").assertDoesNotExist()
                compose.onNodeWithText(uiText(R.string.home_start)).assertIsEnabled()
            }
        }
    }

    @Test fun favoriteUsesSelectedNameAndAddressAndDiscardsCancelledEdits() = withSavedTargets { location, _ ->
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            selectSavedTarget(uiText(R.string.home_places), location.name)
            scenario.recreate()
            assertSelectionWithoutStart(location.name)
            repeat(2) {
                compose.onNodeWithContentDescription(uiText(R.string.save_location)).performClick()
                compose.onNode(hasSetTextAction() and hasText(location.name)).performTextReplacement("改名")
                compose.onNode(hasSetTextAction() and hasText(location.address)).assertIsDisplayed()
                compose.onNodeWithText(uiText(R.string.common_cancel)).performClick()
            }
        }
    }

    @Test fun savedRouteThenLocationRequireExplicitStartAndKeepTheirScenarioType() = withSavedTargets { location, route ->
        withMockRuntime {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                selectSavedTarget(uiText(R.string.home_routes), route.route.name)
                assertSelectionWithoutStart(route.route.name)
                scenario.recreate()
                assertSelectionWithoutStart(route.route.name)
                compose.onNodeWithText(uiText(R.string.home_start)).assertIsEnabled().performClick()
                awaitRunning(route.route.name)
                val routeRuntime = ScenarioRuntime.state.value
                assertEquals(route.route.id, routeRuntime.scenarioId)
                assertEquals("A saved route must run as a route, not its first point", route.route.id, routeRuntime.routeId)
                assertCoordinate(route.route.points.first(), routeRuntime)
                val runningRouteId = routeRuntime.scenarioId
                scenario.recreate()
                assertEquals("Recreation must retain the active route session", runningRouteId, ScenarioRuntime.state.value.scenarioId)
                assertEquals(RuntimePhase.RUNNING, ScenarioRuntime.state.value.phase)
                compose.onNodeWithText(uiText(R.string.home_switch)).assertIsEnabled()
                stopFromHome()
                val savedRouteScenario = checkNotNull(FileConfigStore(File(context.noBackupFilesDir, "active-config.json")).load()).scenario
                assertEquals(route.route, savedRouteScenario.route)
                assertEquals(route.mode, savedRouteScenario.mode)

                selectSavedTarget(uiText(R.string.home_places), location.name)
                assertSelectionWithoutStart(location.name)
                scenario.recreate()
                assertSelectionWithoutStart(location.name)
                compose.onNodeWithText(uiText(R.string.home_start)).assertIsEnabled().performClick()
                awaitRunning(location.name)
                val pointRuntime = ScenarioRuntime.state.value
                assertNull("Choosing a location must clear the previous route target", pointRuntime.routeId)
                assertCoordinate(location.coordinate, pointRuntime)
                stopFromHome()
                val savedPointScenario = checkNotNull(FileConfigStore(File(context.noBackupFilesDir, "active-config.json")).load()).scenario
                assertNull(savedPointScenario.route)
                assertEquals(location.coordinate, savedPointScenario.point)
            }
        }
    }

    @Test fun runningRouteCanSwitchToANewCoordinateWithoutStoppingFromHome() = withSavedTargets { _, route ->
        withMockRuntime {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                selectSavedTarget(uiText(R.string.home_routes), route.route.name)
                compose.onNodeWithText(uiText(R.string.home_start)).performClick()
                awaitRunning(route.route.name)
                val previousId = ScenarioRuntime.state.value.scenarioId
                compose.onNodeWithContentDescription(uiText(R.string.home_coordinates)).performClick()
                compose.onNodeWithText(uiText(R.string.common_latitude)).performTextReplacement("25.123456")
                compose.onNodeWithText(uiText(R.string.common_longitude)).performTextReplacement("119.123456")
                compose.onNodeWithText(uiText(R.string.common_ok)).performClick()
                // Selection is a preview until the user confirms the switch.
                assertEquals(previousId, ScenarioRuntime.state.value.scenarioId)
                assertEquals(route.route.id, ScenarioRuntime.state.value.routeId)
                scenario.recreate()
                compose.onNodeWithText(uiText(R.string.home_switch)).assertIsEnabled().performClick()
                compose.waitUntil(15_000) {
                    val state = ScenarioRuntime.state.value
                    assertNotEquals("Switch failed: ${state.error}", RuntimePhase.ERROR, state.phase)
                    state.phase == RuntimePhase.RUNNING && state.scenarioId != previousId && state.sample != null
                }
                compose.ignoreMockWirelessReminderIfShown()
                assertNull(ScenarioRuntime.state.value.routeId)
                assertCoordinate(Wgs84(25.123456, 119.123456), ScenarioRuntime.state.value)
                compose.onNodeWithText(uiText(R.string.home_stop)).assertIsEnabled()
                stopFromHome()
            }
        }
    }

    @Test fun dismissingRecreatedPickerKeepsTheSelectedRouteWithoutStarting() = withSavedTargets { location, route ->
        withMockRuntime {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                selectSavedTarget(uiText(R.string.home_routes), route.route.name)
                assertSelectionWithoutStart(route.route.name)
                openPicker()
                compose.onNode(hasText(uiText(R.string.home_routes)) and hasAnyAncestor(hasTestTag("home-target-picker"))).performClick().assertIsSelected()
                scenario.recreate()
                compose.onNode(hasText(uiText(R.string.home_routes)) and hasAnyAncestor(hasTestTag("home-target-picker"))).assertIsSelected()
                compose.scrollTo(hasText(route.route.name) and hasAnyAncestor(hasTestTag("home-target-picker"))).assertIsDisplayed()
                compose.onNodeWithText(uiText(R.string.common_close)).performClick()
                assertSelectionWithoutStart(route.route.name)
                selectSavedTarget(uiText(R.string.home_places), location.name)
                assertSelectionWithoutStart(location.name)
            }
        }
    }

    @Test fun robotStartsSavedRouteAndOnlyEnablesManualControlForAPoint() = withSavedTargets { location, route ->
        withMockRuntime {
            val appOps = context.getSystemService(AppOpsManager::class.java)
            val previousMode = appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, Process.myUid(), context.packageName)
            val preferences = context.getSharedPreferences("rocker_overlay", Context.MODE_PRIVATE)
            val savedVisibility = preferences.snapshot("enabled")
            fun permission(mode: String) {
                ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
                    "appops set ${context.packageName} SYSTEM_ALERT_WINDOW $mode")).use { it.readBytes() }
            }
            try {
                permission("allow")
                instrumentation.runOnMainSync { RockerOverlay.setEnabled(false) }
                preferences.edit().putBoolean("enabled", true).commit()
                ActivityScenario.launch(MainActivity::class.java).use {
                    compose.onNodeWithText(uiText(R.string.home_start)).assertIsDisplayed()
                    compose.onNodeWithTag("rocker_expand").performClick()
                    fun choose(label: String) {
                        compose.onNodeWithTag("rocker_targets").performClick()
                        compose.waitUntil(10_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
                        compose.onNodeWithText(label).performClick()
                    }
                    choose(context.getString(R.string.overlay_target_route, route.route.name))
                    awaitRunning(route.route.name)
                    assertEquals(route.route.id, ScenarioRuntime.state.value.routeId)
                    compose.onNodeWithTag("rocker_direction").assertIsNotEnabled()
                    assertFalse(runBlocking { ScenarioRuntime.motion(90.0, true).await() })
                    choose(context.getString(R.string.overlay_target_location, location.name))
                    awaitRunning(location.name)
                    assertNull(ScenarioRuntime.state.value.routeId)
                    assertCoordinate(location.coordinate, ScenarioRuntime.state.value)
                    compose.onNodeWithTag("rocker_direction").assertIsEnabled()
                }
            } finally {
                instrumentation.runOnMainSync { RockerOverlay.setEnabled(false) }
                preferences.restore(savedVisibility)
                permission(when (previousMode) {
                    AppOpsManager.MODE_ALLOWED -> "allow"
                    AppOpsManager.MODE_IGNORED -> "ignore"
                    AppOpsManager.MODE_ERRORED -> "deny"
                    else -> "default"
                })
            }
        }
    }

    @Test fun deletingTheSelectedRecordClearsItsTargetAfterRecreation() = withSavedTargets { location, route ->
        withMockRuntime {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                selectSavedTarget(uiText(R.string.home_routes), route.route.name)
                assertSelectionWithoutStart(route.route.name)
                LibraryRepositories.routes.delete(route.route.id)
                scenario.recreate()
                assertDeletedTargetCleared(route.route.name)
                selectSavedTarget(uiText(R.string.home_places), location.name)
                assertSelectionWithoutStart(location.name)
                LibraryRepositories.locations.delete(location.id)
                scenario.recreate()
                assertDeletedTargetCleared(location.name)
            }
        }
    }

    private fun assertDeletedTargetCleared(name: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(uiText(R.string.home_deleted))).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(name).assertDoesNotExist()
        compose.onNodeWithText(uiText(R.string.home_start)).assertIsNotEnabled()
        compose.onNodeWithText(uiText(R.string.home_stop)).assertIsNotEnabled()
        assertFalse("A deleted target must not start a fallback point or route", ScenarioRuntime.state.value.isActive)
    }

    private fun openPicker() {
        compose.onNodeWithContentDescription(uiText(R.string.home_target)).assertIsDisplayed().performClick()
    }

    private fun selectSavedTarget(tab: String, name: String) {
        openPicker()
        compose.onNode(hasText(tab) and hasAnyAncestor(hasTestTag("home-target-picker"))).performClick()
        compose.scrollTo(hasText(name) and hasAnyAncestor(hasTestTag("home-target-picker"))).performClick()
        compose.onNode(hasText(name) and hasAnyAncestor(hasTestTag("home-target-picker"))).assertDoesNotExist()
    }

    private fun assertSelectionWithoutStart(name: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(name)).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodes(hasText(uiText(R.string.home_start)) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(name).assertIsDisplayed()
        compose.onNodeWithText(uiText(R.string.home_start)).assertIsEnabled()
        compose.onNodeWithText(uiText(R.string.home_stop)).assertIsNotEnabled()
        assertFalse("Selecting or restoring a saved target must never start simulation", ScenarioRuntime.state.value.isActive)
    }

    private fun awaitRunning(name: String) {
        compose.waitUntil(15_000) {
            val state = ScenarioRuntime.state.value
            assertNotEquals("Home start failed: ${state.error}", RuntimePhase.ERROR, state.phase)
            state.phase == RuntimePhase.RUNNING && state.scenarioName == name && state.sample != null
        }
        assertEquals(name, ScenarioRuntime.state.value.scenarioName)
        compose.ignoreMockWirelessReminderIfShown()
    }

    private fun assertCoordinate(expected: Wgs84, state: RuntimeState) {
        val sample = checkNotNull(state.sample) { "Running target must publish a sample" }
        assertEquals(expected.latitude, sample.coordinate.latitude, 0.000001)
        assertEquals(expected.longitude, sample.coordinate.longitude, 0.000001)
    }

    private fun stopFromHome() {
        compose.onNodeWithText(uiText(R.string.home_stop)).assertIsEnabled().performClick()
        compose.waitUntil(10_000) { !ScenarioRuntime.state.value.isActive }
        assertEquals(RuntimePhase.STOPPED, ScenarioRuntime.state.value.phase)
        compose.onNodeWithText(uiText(R.string.home_start)).assertIsEnabled()
    }

    /** Append uniquely named records so existing user data cannot affect selection assertions. */
    private fun withSavedTargets(test: (SavedLocation, SavedRoute) -> Unit) {
        LibraryRepositories.ensureMigrated()
        val locations = LibraryRepositories.locations.list()
        val routes = LibraryRepositories.routes.list()
        val token = UUID.randomUUID().toString()
        val location = SavedLocation("home-point-$token", "Home point $token", Wgs84(25.123456, 119.123456), "Home test address")
        val route = SavedRoute(Route("home-route-$token", "Home route $token",
            listOf(Wgs84(26.1, 120.1), Wgs84(26.2, 120.2))), mode = RouteMode.LOOP)
        val selected = context.sharedPrefs.snapshot("selectedLocation", "selectedRoute")
        try {
            LibraryRepositories.locations.create(location)
            LibraryRepositories.routes.create(route)
            test(location, route)
        } finally {
            try { LibraryRepositories.locations.replaceAll(locations) }
            finally {
                try { LibraryRepositories.routes.replaceAll(routes) }
                finally { context.sharedPrefs.restore(selected) }
            }
        }
    }

    /** Exercise the real foreground service and Mock Provider; never replace runtime responses. */
    private fun withMockRuntime(speed: Float = 0f, test: () -> Unit) {
        runBlocking { ScenarioRuntime.refreshDiagnostics().await() }
        assertFalse("Selection tests require an inactive runtime", ScenarioRuntime.state.value.isActive)
        val backend = ScenarioRuntime.state.value.backend
        val preferences = context.getSharedPreferences("scenario_runtime", Context.MODE_PRIVATE)
        val runtimePreferences = preferences.snapshot("backend", "interrupted")
        val motionKeys = arrayOf("gmsMockEnabled", "platformFusedEnabled", "experimentalOrbitMotion", "startupBurstEnabled", "speed")
        val motionPreferences = context.sharedPrefs.snapshot(*motionKeys)
        val config = File(context.noBackupFilesDir, "active-config.json")
        val originalConfig = config.takeIf { it.exists() }?.readBytes()
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val previousMockMode = appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), context.packageName)
        fun setMockMode(mode: String) {
            ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
                "appops set ${context.packageName} android:mock_location $mode")).use { it.readBytes() }
        }
        try {
            setMockMode("allow")
            assertEquals("Mock authorization must be effective", AppOpsManager.MODE_ALLOWED,
                appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), context.packageName))
            context.sharedPrefs.edit().putBoolean("gmsMockEnabled", false).putBoolean("platformFusedEnabled", false)
                .putBoolean("experimentalOrbitMotion", false).putBoolean("startupBurstEnabled", false).putFloat("speed", speed)
                .commit().also { assertTrue("Cannot save deterministic motion preferences", it) }
            assertTrue(runBlocking { ScenarioRuntime.selectBackend(BackendType.MOCK_PROVIDER).await() })
            test()
        } finally {
            try {
                assertTrue("Test runtime must release its providers", runBlocking { ScenarioRuntime.stop().await() })
                assertFalse(ScenarioRuntime.state.value.isActive)
                assertTrue("Original backend must be restored", runBlocking { ScenarioRuntime.selectBackend(backend).await() })
            } finally {
                try {
                    try {
                        if (originalConfig == null) {
                            assertTrue("Test config must be removed", !config.exists() || config.delete())
                        } else config.writeBytes(originalConfig)
                    } finally {
                        try { context.sharedPrefs.restore(motionPreferences) }
                        finally { preferences.restore(runtimePreferences) }
                    }
                } finally {
                    setMockMode(when (previousMockMode) {
                        AppOpsManager.MODE_ALLOWED -> "allow"
                        AppOpsManager.MODE_IGNORED -> "ignore"
                        AppOpsManager.MODE_ERRORED -> "deny"
                        AppOpsManager.MODE_FOREGROUND -> "foreground"
                        else -> "default"
                    })
                }
            }
        }
    }

    private fun SharedPreferences.snapshot(vararg keys: String): Map<String, Any?> =
        keys.associateWith { all[it] }

    private fun SharedPreferences.restore(values: Map<String, Any?>) {
        val editor = edit()
        values.forEach { (key, value) ->
            when (value) {
                null -> editor.remove(key)
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Float -> editor.putFloat(key, value)
                else -> error("Unexpected fixture preference type for $key")
            }
        }
        assertTrue("Fixture preferences must be restored", editor.commit())
    }
}
