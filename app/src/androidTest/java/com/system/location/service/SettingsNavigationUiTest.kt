package com.system.location.service

import android.view.Menu
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.core.view.GravityCompat
import androidx.navigation.findNavController
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsNavigationUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun directoryOpensEachCategoryAndPreservesDetailAcrossRecreation() {
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openPage(scenario, R.id.nav_settings)
            compose.onNodeWithText(uiText(R.string.altitude)).assertDoesNotExist()
            captureUi("settings-directory-green")
            val categories = listOf(
                Triple(uiText(R.string.category_location), uiText(R.string.altitude), R.id.nav_settings_location),
                Triple(uiText(R.string.category_motion), uiText(R.string.smooth_route_motion), R.id.nav_settings_motion),
                Triple(uiText(R.string.category_gnss), uiText(R.string.pref_min_satellites), R.id.nav_settings_gnss),
                Triple(uiText(R.string.category_system), uiText(R.string.pref_sim_ready), R.id.nav_settings_system),
                Triple(uiText(R.string.category_advanced), uiText(R.string.pref_burst), R.id.nav_settings_advanced),
                Triple(uiText(R.string.category_theme), uiText(R.string.appearance_scheme), R.id.nav_settings_theme),
                Triple(uiText(R.string.category_privacy), uiText(R.string.setup_background), R.id.nav_settings_privacy),
                Triple(uiText(R.string.category_updates), uiText(R.string.pref_check_updates), R.id.nav_settings_updates),
            )
            categories.forEach { (title, marker, id) ->
                compose.scrollToText(title).performClick()
                compose.scrollToText(marker).assertIsDisplayed()
                scenario.onActivity { assertEquals(id, it.findNavController(R.id.nav_host_fragment_content_main).currentDestination?.id) }
                scenario.recreate()
                compose.scrollToText(marker).assertIsDisplayed()
                if (id == R.id.nav_settings_location) captureUi("settings-location-green")
                scenario.onActivity { it.onSupportNavigateUp() }
                compose.scrollToText(title).assertIsDisplayed()
                scenario.onActivity { assertEquals(R.id.nav_settings, it.findNavController(R.id.nav_host_fragment_content_main).currentDestination?.id) }
            }
        }
    }

    @Test fun groupedDrawerKeepsOnlyOneDestinationSelected() {
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            listOf(R.id.nav_settings, R.id.nav_settings_apps, R.id.nav_runtime, R.id.nav_home, R.id.nav_route_gallery).forEach { id ->
                scenario.onActivity { it.navigateFromDrawer(id) }
                compose.waitForIdle()
                scenario.onActivity {
                    assertEquals(id, it.findNavController(R.id.nav_host_fragment_content_main).currentDestination?.id)
                    assertEquals(id, it.selectedDrawerId)
                }
            }
            scenario.recreate()
            scenario.onActivity { it.openDrawer() }
            compose.waitForIdle()
            captureUi("drawer-green")
            scenario.onActivity { it.systemBackForUiTest() }
            compose.waitUntil(5_000) {
                var closed = false
                scenario.onActivity { closed = !it.drawerState.isOpen }
                closed
            }
            scenario.onActivity { assertFalse(it.drawerState.isOpen) }
        }
    }
}
