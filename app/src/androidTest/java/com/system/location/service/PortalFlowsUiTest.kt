package com.system.location.service

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.core.routing.*
import com.system.location.service.core.environment.CellTower
import com.system.location.service.core.environment.CellType
import com.system.location.service.core.environment.NearbyCellArea
import com.system.location.service.core.environment.NearbyCellSnapshot
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.environment.NearbyCellsController
import com.system.location.service.ui.runtime.NearbyStations
import com.system.location.service.ext.routingJson
import com.system.location.service.ui.settings.readRoutingSettings
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PortalFlowsUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    @get:Rule val full = FullModeFixture()

    @Before fun prepare() {
        acceptSelectedMapForUiTest()
        grantUiPermissions()
    }

    private fun withStations(state: NearbyCellsController.UiState, verify: () -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val view = androidx.compose.ui.platform.ComposeView(activity)
                activity.addContentView(view, android.view.ViewGroup.LayoutParams(-1, -1))
                view.setContent {
                    androidx.compose.material3.Surface {
                        androidx.compose.foundation.layout.Column { NearbyStations(state) }
                    }
                }
            }
            verify()
        }
    }

    @Test fun nearbyStationsExplainHowToSelectATarget() {
        withStations(NearbyCellsController.UiState(mode = NearbyCellsController.Mode.AUTO)) {
            compose.onNodeWithText(uiText(R.string.radio_hint)).assertIsDisplayed().assertHasNoClickAction()
        }
    }

    @Test fun dashboardShowsServingCellAndExpandsAppliedNeighbors() {
        val area = NearbyCellArea.at(Wgs84(35.0, 139.0))
        val towers = (101L..104L).map { CellTower(CellType.LTE, 440, 10, 144, it, rsrp = -95, mncDigits = 2) }
        val state = NearbyCellsController.UiState(mode = NearbyCellsController.Mode.AUTO,
            delivery = NearbyCellsController.Delivery.APPLIED,
            applied = NearbyCellSnapshot.select(area, towers.first(), towers))
        withStations(state) {
            compose.onNodeWithText(uiText(R.string.radio_applied, 4)).assertIsDisplayed().assertHasNoClickAction()
            compose.onNode(hasText(uiText(R.string.radio_main)) and hasText("ID 101")).assertIsDisplayed().assertHasNoClickAction()
            compose.onNodeWithText("ID 104").assertDoesNotExist()
            compose.onNodeWithText(uiText(R.string.radio_more, 4)).performClick()
            compose.onNode(hasText(uiText(R.string.radio_neighbor)) and hasText("ID 104")).assertIsDisplayed()
            compose.onNodeWithText(uiText(R.string.radio_less)).performClick()
            compose.onNodeWithText("ID 104").assertDoesNotExist()
        }
    }

    @Test fun overviewAndSettingsExposeStatusAndModeSeparately() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openPage(scenario, R.id.nav_runtime)
            compose.onNodeWithText(uiText(R.string.radio_device)).assertIsDisplayed()
            compose.onNodeWithText("模拟配置").assertDoesNotExist()
            compose.onNodeWithText("蓝点表示已配置").assertDoesNotExist()
            compose.onNodeWithText(uiText(R.string.dashboard_wait)).assertIsDisplayed()
            compose.scrollToText(uiText(R.string.radio_cadence)).assertIsDisplayed().assertHasNoClickAction()
            compose.scrollToText(uiText(R.string.radio_wireless)).assertIsDisplayed().assertHasNoClickAction()
            captureUi("dashboard-full")
            compose.scrollToText(uiText(R.string.sat_live)).assertIsDisplayed()
            compose.scrollToText(uiText(R.string.radio_target)).assertIsDisplayed()
            compose.onNodeWithTag("dashboard-sky").assertIsDisplayed()
            compose.onNodeWithText("模拟目标天空").assertDoesNotExist()
            captureUi("portal-overview")
            scenario.onActivity { it.openDrawer() }
            compose.onNodeWithTag("drawer-mode").assertTextEquals("System").assertHasNoClickAction()
            captureUi("portal-drawer")
            scenario.onActivity { it.systemBackForUiTest() }
            compose.openPage(scenario, R.id.nav_settings)
            compose.scrollToText(uiText(R.string.setup_modes_title)).performClick()
            compose.onNodeWithTag("setup-mode-SYSTEM").assertIsSelected()
            compose.onNodeWithTag("setup-mode-APP").assertIsNotSelected()
            captureUi("portal-modes")
        }
    }

    @Test fun multiSelectDoesNotStartScanningUntilConfirmed() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openPage(scenario, R.id.nav_route_gallery)
            compose.onNodeWithText(uiText(R.string.library_tab)).assertIsSelected()
            compose.onNodeWithText(uiText(R.string.ui_library_scenarios)).assertDoesNotExist()
            compose.onNodeWithText(uiText(R.string.environment_tools_title)).performClick()
            compose.onNodeWithText(uiText(R.string.env_current)).performClick()
            val selectAll = compose.onAllNodes(hasText(uiText(R.string.env_all)) and hasAnyAncestor(isDialog()))
            if (selectAll.fetchSemanticsNodes().isNotEmpty()) selectAll[0].performClick()
            compose.onNode(hasText(uiText(R.string.editor_clear)) and hasAnyAncestor(isDialog())).performClick()
            compose.onNodeWithText(uiText(R.string.env_begin)).assertIsNotEnabled()
            compose.onNodeWithText(uiText(R.string.env_cells)).performClick().assertIsOn()
            compose.onNodeWithText("Wi-Fi").performClick().assertIsOn()
            scenario.recreate()
            compose.onNodeWithText(uiText(R.string.env_cells)).assertIsOn()
            compose.onNodeWithText("Wi-Fi").assertIsOn()
            compose.onNodeWithText(uiText(R.string.env_begin)).assertIsEnabled()
            captureUi("portal-capture")
            compose.onNodeWithText(uiText(R.string.common_cancel)).performClick()
            compose.onNodeWithText(uiText(R.string.env_current)).assertIsEnabled()
        }
    }

    @Test fun keyFieldsAreHiddenUntilCustomIsSelected() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openPage(scenario, R.id.nav_map_keys)
            val builtIn = compose.onNode(hasText(uiText(R.string.map_builtin)) and hasClickAction())
            val custom = compose.onNode(hasText(uiText(R.string.map_custom)) and hasClickAction())
            builtIn.performClick().assertIsSelected()
            compose.onNodeWithText(uiText(R.string.map_apply_key)).assertDoesNotExist()
            compose.onNode(hasSetTextAction()).assertDoesNotExist()
            captureUi("portal-key-source")
            custom.performClick().assertIsSelected()
            compose.scrollToText(uiText(R.string.map_apply_key)).assertIsDisplayed()
            compose.onNode(hasSetTextAction()).assertExists()
            builtIn.performClick()
            compose.onNode(hasSetTextAction()).assertDoesNotExist()
        }
    }

    @Test fun editingAnExistingListCanAddAnotherContentType() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = context.routingJson
        val policy = AppListPolicy(true, setOf("dev.portal.fixture"))
        try {
            context.routingJson = Json.encodeToString(RoutingConfig.serializer(),
                RoutingConfig().withPolicies(setOf(RouteContent.LOCATION), policy))
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openPage(scenario, R.id.nav_settings_apps)
                compose.scrollToText(uiText(R.string.policy_count, uiText(R.string.policy_allow), 1)).performClick()
                compose.onNodeWithText(uiText(R.string.policy_wifi)).performClick()
                captureUi("portal-routing")
                compose.onNode(hasText(uiText(R.string.nav_choose_app)) and hasAnyAncestor(isDialog())).performClick()
                compose.waitUntil(10_000) {
                    compose.onAllNodes(hasText(uiText(R.string.app_list_save, 1)) and isEnabled()).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText(uiText(R.string.app_list_save, 1)).performClick()
                compose.waitUntil(5_000) { readRoutingSettings(context.routingJson).policies.size == 2 }
                val saved = readRoutingSettings(context.routingJson)
                assertEquals(policy, saved.policies[RouteContent.LOCATION])
                assertEquals(policy, saved.policies[RouteContent.WIFI])
            }
        } finally { context.routingJson = original }
    }
}
