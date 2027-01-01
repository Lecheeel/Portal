package com.system.location.service

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.ext.sensorTargetPackages
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppSelectionUiTest {
    @get:Rule val compose = createEmptyComposeRule()
    @get:Rule val full = FullModeFixture()

    @Test fun packageEditorKeepsInvalidDraftAcrossRecreationAndSavesOnlyValidPackages() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = context.sensorTargetPackages
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        try {
            context.sensorTargetPackages = setOf("dev.portal.original")
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openPage(scenario, R.id.nav_settings_apps)
                compose.scrollToText(uiText(R.string.sensor_edit)).performClick()
                compose.onNode(hasSetTextAction()).performTextReplacement("invalid")
                compose.onNodeWithText(uiText(R.string.package_editor_save)).performClick()
                compose.onNodeWithText(uiText(R.string.package_editor_invalid)).assertIsDisplayed()
                assertEquals(setOf("dev.portal.original"), context.sensorTargetPackages)
                scenario.recreate()
                compose.onNode(hasSetTextAction()).assertTextContains("invalid")
                compose.onNode(hasSetTextAction()).performTextReplacement("dev.portal.first\ndev.portal.second")
                captureUi("settings-package-editor")
                compose.onNodeWithText(uiText(R.string.package_editor_save)).performClick()
                compose.scrollToText(uiText(R.string.sensor_edit)).assertIsDisplayed()
                assertEquals(setOf("dev.portal.first", "dev.portal.second"), context.sensorTargetPackages)
            }
        } finally { context.sensorTargetPackages = original }
    }

    @Test fun savedPackagesSurviveSearchRecreationAndCancelUntilExplicitSave() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = context.sensorTargetPackages
        val hiddenPackage = "dev.portal.saved.hidden"
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        try {
            context.sensorTargetPackages = setOf(hiddenPackage)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openPage(scenario, R.id.nav_settings_apps)
                compose.scrollToText(uiText(R.string.nav_choose_app)).performClick()
                compose.onNodeWithText(uiText(R.string.app_list_search)).performTextInput(hiddenPackage)
                compose.waitUntil(10_000) {
                    compose.onAllNodesWithText(hiddenPackage).fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNode(hasText(hiddenPackage) and isToggleable()).assertIsDisplayed()
                captureUi("settings-app-selector")
                compose.onNodeWithText(uiText(R.string.app_list_clear)).performClick()
                scenario.recreate()
                compose.onNodeWithText(uiText(R.string.app_list_save, 0)).assertIsDisplayed()
                assertEquals(setOf(hiddenPackage), context.sensorTargetPackages)
                scenario.onActivity { it.onSupportNavigateUp() }
                compose.scrollToText(uiText(R.string.nav_choose_app)).performClick()
                compose.onNodeWithText(uiText(R.string.app_list_save, 1)).assertIsDisplayed()
                compose.onNodeWithText(uiText(R.string.app_list_clear)).performClick()
                compose.waitUntil(10_000) {
                    runCatching { compose.onNodeWithText(uiText(R.string.app_list_save, 0)).assertIsEnabled(); true }.getOrDefault(false)
                }
                compose.onNodeWithText(uiText(R.string.app_list_save, 0)).performClick()
                compose.scrollToText(uiText(R.string.nav_choose_app)).assertIsDisplayed()
                assertEquals(emptySet<String>(), context.sensorTargetPackages)
            }
        } finally { context.sensorTargetPackages = original }
    }
}
