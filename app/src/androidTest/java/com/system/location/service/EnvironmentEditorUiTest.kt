package com.system.location.service

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import android.Manifest
import com.system.location.service.environment.EnvironmentStore
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EnvironmentEditorUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val store get() = EnvironmentStore(InstrumentationRegistry.getInstrumentation().targetContext)

    @Before fun prepare() { acceptSelectedMapForUiTest(); grantUiPermissions() }

    @Test fun manualEnvironmentPersistsAllRadioKindsAndDraftAcrossRecreation() {
        val name = "ui-manual-${UUID.randomUUID()}"
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openPage(scenario, R.id.nav_route_gallery)
                compose.onNodeWithText(uiText(R.string.environment_tools_title)).performClick()
                compose.onNodeWithText(uiText(R.string.env_new)).performClick()
                compose.waitForPage(scenario, R.id.nav_environment_editor)
                compose.scrollToText(uiText(R.string.env_name)).performTextReplacement(name)
                compose.scrollToText(uiText(R.string.env_lat)).performTextReplacement("30.0")
                compose.scrollToText(uiText(R.string.env_lng)).performTextReplacement("120.0")
                compose.scrollToText(uiText(R.string.env_accuracy)).performTextReplacement("10")
                compose.scrollToText(uiText(R.string.env_add_kind, uiText(R.string.env_wifi))).performClick()
                compose.scrollToText("SSID").performTextInput("manual-ap")
                compose.scrollToText("BSSID").performTextInput("A4:50:46:12:34:56")
                scenario.recreate()
                compose.waitForPage(scenario, R.id.nav_environment_editor)
                compose.scrollToText("SSID").assertTextContains("manual-ap")
                androidx.test.espresso.Espresso.closeSoftKeyboard()
                compose.onNodeWithText(uiText(R.string.field_wifi_save)).performClick()
                compose.waitUntil(10_000) { compose.onNodeWithText(uiText(R.string.env_save)).isDisplayed() }
                compose.scrollToText(uiText(R.string.env_bt)).performClick()
                compose.scrollToText(uiText(R.string.env_add_kind, uiText(R.string.env_bt))).performClick()
                compose.scrollToText(uiText(R.string.field_address)).performTextReplacement("C4:50:46:12:34:56")
                androidx.test.espresso.Espresso.closeSoftKeyboard()
                compose.onNodeWithText(uiText(R.string.field_ble_save)).performClick()
                compose.waitUntil(10_000) { compose.onNodeWithText(uiText(R.string.env_save)).isDisplayed() }
                compose.scrollToText(uiText(R.string.env_cell)).performClick()
                compose.scrollToText(uiText(R.string.env_add_kind, uiText(R.string.env_cell))).performClick()
                androidx.test.espresso.Espresso.closeSoftKeyboard()
                compose.onNodeWithText(uiText(R.string.field_cell_save)).performClick()
                compose.waitUntil(10_000) { compose.onNodeWithText(uiText(R.string.env_save)).isDisplayed() }
                compose.scrollToText(uiText(R.string.env_cdma_kind)).performClick()
                compose.scrollToText(uiText(R.string.env_add_kind, uiText(R.string.env_cdma_kind))).performClick()
                androidx.test.espresso.Espresso.closeSoftKeyboard()
                compose.onNodeWithText(uiText(R.string.field_cdma_save)).performClick()
                captureUi("environment-manual-editor")
                compose.onNodeWithText(uiText(R.string.env_save)).performClick()
                compose.waitUntil(10_000) { name in store.list() }
                compose.waitUntil(5_000) { compose.onAllNodesWithText(uiText(R.string.env_search)).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(uiText(R.string.environment_tools_title)).assertIsSelected()
                val profile = store.load(name)
                assertEquals("manual-ap", profile.wifi.single().ssid)
                assertEquals(1, profile.ble.size)
                assertEquals(1, profile.cells.size)
                assertEquals(1, profile.cdmaCells.size)
                assertEquals(30.0, profile.origin!!.latitude, 0.0)
                assertEquals(10.0, profile.originAccuracyMeters!!, 0.0)
                scenario.recreate()
                compose.onNodeWithText(uiText(R.string.environment_tools_title)).assertIsSelected()
                compose.onNodeWithText(uiText(R.string.env_search)).performTextInput(name)
                // The IME can cover the first library row on smaller windows.
                androidx.test.espresso.Espresso.closeSoftKeyboard()
                compose.onNode(hasText(name) and hasClickAction() and hasSetTextAction().not())
                    .performScrollTo().assertIsDisplayed().performClick()
                compose.onNodeWithText(uiText(R.string.env_edit)).performClick()
                compose.waitForPage(scenario, R.id.nav_environment_editor)
                compose.scrollToText("manual-ap").assertIsDisplayed()
                compose.onNodeWithText(uiText(R.string.env_back)).performClick()
                assertEquals(profile, store.load(name))
            }
        } finally { store.delete(name) }
    }

    @Test fun duplicateApIsRejectedAndCancellingNewEnvironmentDoesNotCreateAFile() {
        val initial = store.list()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openPage(scenario, R.id.nav_mock)
            compose.scrollToText(uiText(R.string.env_new)).assertIsDisplayed().performClick()
            compose.waitForPage(scenario, R.id.nav_environment_editor)
            repeat(2) { index ->
                compose.scrollToText(uiText(R.string.env_add_kind, uiText(R.string.env_wifi))).performClick()
                compose.scrollToText("SSID").performTextInput("ap-$index")
                compose.scrollToText("BSSID").performTextInput("A4:50:46:12:34:56")
                androidx.test.espresso.Espresso.closeSoftKeyboard()
                compose.onNodeWithText(uiText(R.string.field_wifi_save)).performClick()
                if (index == 0) compose.waitUntil(10_000) {
                    compose.onNodeWithText(uiText(R.string.env_save)).isDisplayed()
                }
                if (index == 1) {
                    compose.scrollToText(uiText(R.string.env_bssid_exists)).assertIsDisplayed()
                    compose.onNodeWithText(uiText(R.string.common_cancel)).performClick()
                }
            }
            compose.onNodeWithText(uiText(R.string.env_back)).performClick()
            assertEquals(initial, store.list())
        }
    }

    @Test fun captureShowsProgressAndCanBeCancelledFromBothEntrances() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (instrumentation.targetContext.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            instrumentation.uiAutomation.grantRuntimePermission(instrumentation.targetContext.packageName, Manifest.permission.BLUETOOTH_SCAN)
        }
        val initial = store.list()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (destination in listOf(R.id.nav_mock, R.id.nav_route_gallery)) {
                compose.openPage(scenario, destination)
                if (destination == R.id.nav_route_gallery) compose.onNodeWithText(uiText(R.string.environment_tools_title)).performClick()
                compose.onNodeWithText(uiText(R.string.env_current)).performClick()
                compose.onNodeWithText(uiText(R.string.env_choose)).assertIsDisplayed()
                compose.onNodeWithText(uiText(R.string.env_begin)).performClick()
                compose.onNodeWithText(uiText(R.string.env_busy)).assertIsNotEnabled()
                compose.onNodeWithText(uiText(R.string.env_cancel)).performClick()
                compose.waitUntil(5_000) { compose.onAllNodesWithText(uiText(R.string.env_cancelled)).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(uiText(R.string.env_new)).assertIsEnabled()
            }
            assertEquals(initial, store.list())
        }
    }
}
