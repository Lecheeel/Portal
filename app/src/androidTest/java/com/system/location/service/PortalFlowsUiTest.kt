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
            compose.onNodeWithText("在地图上选择目标位置后查看目标基站").assertIsDisplayed().assertHasNoClickAction()
        }
    }

    @Test fun dashboardShowsServingCellAndExpandsAppliedNeighbors() {
        val area = NearbyCellArea.at(Wgs84(35.0, 139.0))
        val towers = (101L..104L).map { CellTower(CellType.LTE, 440, 10, 144, it, rsrp = -95, mncDigits = 2) }
        val state = NearbyCellsController.UiState(mode = NearbyCellsController.Mode.AUTO,
            delivery = NearbyCellsController.Delivery.APPLIED,
            applied = NearbyCellSnapshot.select(area, towers.first(), towers))
        withStations(state) {
            compose.onNodeWithText("已应用（4 个）").assertIsDisplayed().assertHasNoClickAction()
            compose.onNode(hasText("主基站") and hasText("ID 101")).assertIsDisplayed().assertHasNoClickAction()
            compose.onNodeWithText("ID 104").assertDoesNotExist()
            compose.onNodeWithText("查看全部 4 个基站").performClick()
            compose.onNode(hasText("邻区") and hasText("ID 104")).assertIsDisplayed()
            compose.onNodeWithText("收起").performClick()
            compose.onNodeWithText("ID 104").assertDoesNotExist()
        }
    }

    @Test fun overviewAndSettingsExposeStatusAndModeSeparately() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openPage(scenario, R.id.nav_runtime)
            compose.onNodeWithText("设备与授权").assertIsDisplayed()
            compose.onNodeWithText("模拟配置").assertDoesNotExist()
            compose.onNodeWithText("蓝点表示已配置").assertDoesNotExist()
            compose.onNodeWithText("等待位置样本").assertIsDisplayed()
            compose.scrollToText("步频").assertIsDisplayed().assertHasNoClickAction()
            compose.scrollToText("无线环境").assertIsDisplayed().assertHasNoClickAction()
            captureUi("dashboard-full")
            compose.scrollToText("卫星分布（实时）").assertIsDisplayed()
            compose.scrollToText("目标基站").assertIsDisplayed()
            compose.onNodeWithTag("dashboard-sky").assertIsDisplayed()
            compose.onNodeWithText("模拟目标天空").assertDoesNotExist()
            captureUi("portal-overview")
            scenario.onActivity { it.openDrawer() }
            compose.onNodeWithTag("drawer-mode").assertTextEquals("System").assertHasNoClickAction()
            captureUi("portal-drawer")
            scenario.onActivity { it.systemBackForUiTest() }
            compose.openPage(scenario, R.id.nav_settings)
            compose.scrollToText("选择运行模式").performClick()
            compose.onNodeWithTag("setup-mode-SYSTEM").assertIsSelected()
            compose.onNodeWithTag("setup-mode-APP").assertIsNotSelected()
            captureUi("portal-modes")
        }
    }

    @Test fun multiSelectDoesNotStartScanningUntilConfirmed() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openPage(scenario, R.id.nav_route_gallery)
            compose.onNodeWithText("地点与路线").assertIsSelected()
            compose.onNodeWithText("场景").assertDoesNotExist()
            compose.onNodeWithText("环境").performClick()
            compose.onNodeWithText("采集当前环境").performClick()
            val selectAll = compose.onAllNodes(hasText("全选") and hasAnyAncestor(isDialog()))
            if (selectAll.fetchSemanticsNodes().isNotEmpty()) selectAll[0].performClick()
            compose.onNode(hasText("清空") and hasAnyAncestor(isDialog())).performClick()
            compose.onNodeWithText("开始采集").assertIsNotEnabled()
            compose.onNodeWithText("基站").performClick().assertIsOn()
            compose.onNodeWithText("Wi-Fi").performClick().assertIsOn()
            scenario.recreate()
            compose.onNodeWithText("基站").assertIsOn()
            compose.onNodeWithText("Wi-Fi").assertIsOn()
            compose.onNodeWithText("开始采集").assertIsEnabled()
            captureUi("portal-capture")
            compose.onNodeWithText("取消").performClick()
            compose.onNodeWithText("采集当前环境").assertIsEnabled()
        }
    }

    @Test fun keyFieldsAreHiddenUntilCustomIsSelected() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openPage(scenario, R.id.nav_map_keys)
            val builtIn = compose.onNode(hasText("内置 Key") and hasClickAction())
            val custom = compose.onNode(hasText("自定义 Key") and hasClickAction())
            builtIn.performClick().assertIsSelected()
            compose.onNodeWithText("申请 Key").assertDoesNotExist()
            compose.onNode(hasSetTextAction()).assertDoesNotExist()
            captureUi("portal-key-source")
            custom.performClick().assertIsSelected()
            compose.scrollToText("申请 Key").assertIsDisplayed()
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
                compose.scrollToText("白名单 · 1 个应用").performClick()
                compose.onNodeWithText("环境 · Wi-Fi").performClick()
                captureUi("portal-routing")
                compose.onNode(hasText("选择应用") and hasAnyAncestor(isDialog())).performClick()
                compose.waitUntil(10_000) {
                    compose.onAllNodes(hasText("保存选择（1）") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithText("保存选择（1）").performClick()
                compose.waitUntil(5_000) { readRoutingSettings(context.routingJson).policies.size == 2 }
                val saved = readRoutingSettings(context.routingJson)
                assertEquals(policy, saved.policies[RouteContent.LOCATION])
                assertEquals(policy, saved.policies[RouteContent.WIFI])
            }
        } finally { context.routingJson = original }
    }
}
