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

    @Test fun drawerShowsReadOnlyMode() {
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.openDrawer() }
            val expected = if (ScenarioRuntime.state.value.backend == BackendType.MOCK_PROVIDER) "Lite" else "Full"
            compose.onNodeWithTag("drawer-mode").assertIsDisplayed().assertTextEquals(expected).assertHasNoClickAction()
            compose.onNodeWithTag("drawer-mode-slider").assertDoesNotExist()
        }
    }
}
