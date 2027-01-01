package com.system.location.service

import android.os.Bundle
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.navigation.NavDeepLinkBuilder
import androidx.navigation.findNavController
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationCompatibilityUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun drawerShowsCoreDestinations() {
        acceptSelectedMapForUiTest()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(listOf(R.string.menu_home, R.string.ui_runtime_title, R.string.menu_route_mock,
                    R.string.nav_rules, R.string.menu_setting),
                    com.system.location.service.ui.navigation.portalDestinations.map { it.label })
            }
        }
    }

    @Test fun savedLocationFragmentRestoresAsTheEnvironmentTab() {
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.supportFragmentManager.registerFragmentLifecycleCallbacks(
                    object : androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                        override fun onFragmentPreAttached(manager: androidx.fragment.app.FragmentManager,
                            fragment: androidx.fragment.app.Fragment, context: android.content.Context) {
                            if (fragment is com.system.location.service.ui.mock.SimulationComposeFragment) {
                                fragment.childFragmentManager.fragmentFactory = object : androidx.fragment.app.FragmentFactory() {
                                    override fun instantiate(loader: ClassLoader, name: String): androidx.fragment.app.Fragment =
                                        super.instantiate(loader, if (name == com.system.location.service.ui.environment.EnvironmentComposeFragment::class.java.name)
                                            "com.system.location.service.ui.mock.MockComposeFragment" else name)
                                }
                            }
                        }
                    }, true)
            }
            compose.openPage(scenario, R.id.nav_mock)
            scenario.onActivity { activity ->
                val host = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment_content_main)!!
                val tabs = host.childFragmentManager.primaryNavigationFragment!!.childFragmentManager
                assertTrue(tabs.fragments.any { it.javaClass.name.endsWith(".MockComposeFragment") })
            }
            scenario.recreate()
            compose.onNodeWithText(uiText(R.string.environment_tools_title)).assertIsSelected()
            compose.onNodeWithText(uiText(R.string.env_new)).assertIsDisplayed()
            scenario.onActivity { activity ->
                val host = activity.supportFragmentManager.findFragmentById(R.id.nav_host_fragment_content_main)!!
                val tabs = host.childFragmentManager.primaryNavigationFragment!!.childFragmentManager
                assertEquals(1, tabs.fragments.count { it is com.system.location.service.ui.environment.EnvironmentComposeFragment })
            }
        }
    }

    @Test fun explicitLinksKeepLegacySatelliteAndSettingsDestinations() {
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val cases = listOf(
            Triple(R.id.nav_gnss_mock, uiText(R.string.sat_chart), R.id.nav_settings),
            Triple(R.id.nav_settings_system, uiText(R.string.pref_sim_ready), R.id.nav_settings),
            Triple(R.id.nav_route_edit, uiText(R.string.editor_save), R.id.nav_route_gallery),
        )
        for ((destination, marker, drawerItem) in cases) {
            val intent = NavDeepLinkBuilder(context)
                .setComponentName(MainActivity::class.java)
                .setGraph(R.navigation.mobile_navigation)
                .setDestination(destination)
                .createTaskStackBuilder().intents.last()
            ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                if (destination == R.id.nav_settings_system) compose.scrollToText(marker).assertIsDisplayed()
                else compose.onNodeWithText(marker).assertIsDisplayed()
                scenario.recreate()
                compose.waitForIdle()
                scenario.onActivity {
                    assertEquals(destination, it.findNavController(R.id.nav_host_fragment_content_main).currentDestination?.id)
                    assertTrue("Explicit link must select its drawer section", (it.selectedDrawerId == drawerItem))
                }
                if (destination == R.id.nav_gnss_mock) compose.onNodeWithText(uiText(R.string.simulation_satellite_tab)).assertIsSelected()
            }
        }
    }

    @Test fun settingsChildPagesKeepSettingsSelectedAndReturnToTheirParent() {
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openPage(scenario, R.id.nav_settings_apps)
            for (destination in listOf(R.id.nav_sensor_packages, R.id.nav_point_selection, R.id.nav_app_selection)) {
                scenario.onActivity {
                    it.findNavController(R.id.nav_host_fragment_content_main).navigate(destination, Bundle().apply {
                        putString("purpose", "excluded")
                        putString("title", uiText(R.string.nav_choose_app))
                        putStringArrayList("selected", arrayListOf())
                    })
                }
                compose.waitForIdle()
                scenario.onActivity {
                    assertEquals(destination, it.findNavController(R.id.nav_host_fragment_content_main).currentDestination?.id)
                    assertEquals(R.id.nav_settings_apps, it.selectedDrawerId)
                    it.onSupportNavigateUp()
                }
                compose.scrollToText(uiText(R.string.pref_exclusions)).assertIsDisplayed()
            }
        }
    }
}
