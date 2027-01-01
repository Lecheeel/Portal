package com.system.location.service

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.system.location.service.core.backend.BackendType
import com.system.location.service.runtime.ScenarioRuntime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DrawerModeUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun settingsShowsAppAndSystemWithoutChangingBackend() {
        acceptSelectedMapForUiTest()
        val original = ScenarioRuntime.state.value.backend
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openPage(scenario, R.id.nav_settings)
            compose.scrollToText(uiText(R.string.setup_modes_title)).performClick()
            val app = compose.onNodeWithTag("setup-mode-APP").assertTextContains("APP")
            val system = compose.onNodeWithTag("setup-mode-SYSTEM").assertTextContains("System")
            if (original == BackendType.MOCK_PROVIDER) app.assertIsSelected() else system.assertIsSelected()
            captureUi("app-system-modes")
            scenario.onActivity { it.systemBackForUiTest() }
            compose.onNodeWithTag("setup-mode-APP").assertDoesNotExist()
            org.junit.Assert.assertEquals(original, ScenarioRuntime.state.value.backend)
        }
    }

    @Test fun drawerShowsReadOnlyMode() {
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.openDrawer() }
            val expected = if (ScenarioRuntime.state.value.backend == BackendType.MOCK_PROVIDER) "APP" else "System"
            compose.onNodeWithTag("drawer-mode").assertIsDisplayed().assertTextEquals(expected).assertHasNoClickAction()
            compose.onNodeWithTag("drawer-mode-slider").assertDoesNotExist()
        }
    }
}
