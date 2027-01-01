package com.system.location.service

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.navigation.findNavController
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.runtime.ScenarioRuntime
import com.system.location.service.ui.viewmodel.AMapViewModel
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class MapUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    @Before fun fixture() {
        acceptSelectedMapForUiTest()
        grantUiPermissions()
    }

    @Test fun homeHidesCrosshairAndRequiresExplicitLocationConfirmation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertEquals(0, instrumentation.targetContext.resources.getIdentifier("ivCrosshair", "id", instrumentation.targetContext.packageName))
            compose.onNodeWithText(uiText(R.string.home_start)).assertIsNotEnabled()
            scenario.onActivity { activity ->
                val model = ViewModelProvider(activity)[AMapViewModel::class.java]
                assertNull(model.markedLoc)
                assertFalse(ScenarioRuntime.state.value.isActive)
                model.rememberOriginalLocation(39.9 to 116.4, isMock = false, simulationActive = false)
            }
            scenario.recreate()
            scenario.onActivity { activity -> assertNotNull(ViewModelProvider(activity)[AMapViewModel::class.java].originalLocation) }
            compose.onNodeWithText(uiText(R.string.home_start)).assertIsNotEnabled()
            captureUi("home")
        }
    }

    @Test fun overviewAndSettingsKeepToolsSeparate() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            compose.openPage(scenario, R.id.nav_runtime)
            compose.onNodeWithText("应用模式").assertDoesNotExist()
            compose.onNodeWithText("模拟配置").assertDoesNotExist()
            compose.onNodeWithText("模拟目标天空").assertDoesNotExist()
            compose.onNodeWithText(uiText(R.string.pref_system_required)).assertDoesNotExist()
            compose.onNodeWithText(uiText(R.string.runtime_root_absent)).assertDoesNotExist()
            compose.scrollToText(uiText(R.string.radio_device)).assertIsDisplayed()
            compose.onNodeWithText("恢复并启动上次场景").assertDoesNotExist()
            compose.onNodeWithText(uiText(R.string.diagnostic_logs)).assertDoesNotExist()
            compose.onNodeWithText(uiText(R.string.runtime_developer_title)).assertDoesNotExist()
            captureUi("runtime-overview")
            compose.openPage(scenario, R.id.nav_settings)
            compose.scrollToText(uiText(R.string.category_tools)).performClick()
            compose.waitForPage(scenario, R.id.nav_settings_tools)
            compose.onNodeWithTag("runtime-log-console").assertIsDisplayed()
            compose.onNodeWithText(uiText(R.string.diagnostic_errors)).performClick().assertIsSelected()
            compose.onNodeWithText(uiText(R.string.diagnostic_clear)).performClick()
            compose.onNodeWithText(uiText(R.string.diagnostic_wait)).assertIsDisplayed()
            compose.onNodeWithText(uiText(R.string.runtime_developer_title)).performClick()
            compose.scrollToText(uiText(R.string.probe_title)).assertIsDisplayed()
            scenario.recreate()
            compose.onNodeWithText(uiText(R.string.runtime_developer_title)).assertIsSelected()
            compose.onNodeWithText(uiText(R.string.diagnostic_logs)).performClick()
            compose.onNodeWithText(uiText(R.string.diagnostic_errors)).assertIsSelected()
            compose.onNodeWithText(uiText(R.string.diagnostic_export)).assertIsDisplayed()
            captureUi("runtime-logs")
        }
    }

    @Test fun manualModesRenderAndFreehandCanBeUndone() {
        val draft = File(instrumentation.targetContext.filesDir, "route_draft.json")
        val original = draft.takeIf { it.exists() }?.readBytes()
        try {
            draft.delete()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openPage(scenario, R.id.nav_route_edit)
                compose.onNodeWithText(uiText(R.string.editor_freehand)).performClick().assertIsSelected()
                compose.onNodeWithText(uiText(R.string.editor_draw_hint), substring = true).assertIsDisplayed()
                compose.onNodeWithText(uiText(R.string.editor_save)).assertIsNotEnabled()
                compose.onNodeWithText(uiText(R.string.editor_undo)).assertIsNotEnabled()
                compose.onNodeWithText(uiText(R.string.editor_add)).performClick().assertIsSelected()
                compose.onNodeWithText(uiText(R.string.editor_points_hint), substring = true).assertIsDisplayed()
                captureUi("route-points")
            }
        } finally {
            if (original == null) draft.delete() else draft.writeBytes(original)
        }
    }

    @Test fun routeEditorKeepsMapUsableInLargeTextLandscape() {
        val resolver = instrumentation.targetContext.contentResolver
        val oldScale = android.provider.Settings.System.getFloat(resolver, "font_scale", 1f)
        fun fontScale(value: Float) {
            android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(
                "settings put system font_scale $value")).use { it.readBytes() }
        }
        try {
            fontScale(1.3f)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity {
                    it.findNavController(R.id.nav_host_fragment_content_main).navigate(R.id.nav_route_edit)
                }
                compose.onNodeWithText(uiText(R.string.home_search)).assertIsDisplayed()
                lateinit var originalMap: com.system.location.service.maps.PortalMapView
                scenario.onActivity {
                    originalMap = it.window.decorView.descendantsOfType<com.system.location.service.maps.PortalMapView>()
                        .single { map -> map.isAttachedToWindow }
                    it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                }
                compose.waitUntil(10_000) {
                    var ready = false
                    scenario.onActivity { ready = it.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE }
                    ready
                }
                compose.onNodeWithText(uiText(R.string.home_search)).assertIsDisplayed()
                compose.onNodeWithText(uiText(R.string.editor_save)).performScrollTo().assertIsDisplayed()
                scenario.onActivity { activity ->
                    val map = activity.window.decorView.descendantsOfType<com.system.location.service.maps.PortalMapView>()
                        .single { it.isAttachedToWindow }
                    assertSame("Changing layout must move the existing map", originalMap, map)
                    val density = activity.resources.displayMetrics.density
                    assertTrue("Map must retain at least 200dp height", map.height >= 200 * density)
                    assertTrue("Map must retain at least 240dp width", map.width >= 240 * density)
                }
                android.os.SystemClock.sleep(600)
                captureUi("route-editor-large-text-landscape")
                scenario.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                compose.waitUntil(10_000) {
                    var ready = false
                    scenario.onActivity { ready = it.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT }
                    ready
                }
                compose.onNodeWithText(uiText(R.string.editor_save)).assertIsDisplayed()
                compose.onNodeWithText(uiText(R.string.home_search)).assertIsDisplayed()
                scenario.onActivity {
                    assertSame(originalMap, it.window.decorView.descendantsOfType<com.system.location.service.maps.PortalMapView>()
                        .single { map -> map.isAttachedToWindow })
                }
            }
        } finally { fontScale(oldScale) }
    }
}
