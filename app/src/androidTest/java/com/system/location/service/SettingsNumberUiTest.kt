package com.system.location.service

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.ext.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsNumberUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun invalidInputCanBeCorrectedAndSavedValueAppearsWithoutNavigation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = context.altitude
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openPage(scenario, R.id.nav_settings_location)
                compose.scrollToText(uiText(R.string.altitude)).performClick()
                compose.waitForIdle()
                val editor = compose.onNode(hasSetTextAction())
                editor.performTextReplacement("10001")
                compose.onNodeWithText(uiText(R.string.common_save)).performClick()
                editor.assertIsDisplayed()
                compose.onNodeWithText(uiText(R.string.dialog_altitude_limit)).assertIsDisplayed()
                scenario.recreate()
                editor.assertTextContains("10001")
                compose.onNodeWithText(uiText(R.string.dialog_altitude_limit)).assertIsDisplayed()
                assertEquals(original, context.altitude, 0.001)
                editor.performTextReplacement("1234.5")
                compose.onNodeWithText(uiText(R.string.common_save)).performClick()
                compose.onNodeWithText(uiText(R.string.pref_meters, 1234.5)).assertIsDisplayed()
                assertEquals(1234.5, context.altitude, 0.001)
                scenario.recreate()
                compose.scrollToText(uiText(R.string.altitude))
                compose.onNodeWithText(uiText(R.string.pref_meters, 1234.5)).assertIsDisplayed()
                // Also cover writes from another UI (for example the rocker overlay).
                scenario.onActivity { it.altitude = 4321.0 }
                compose.onNodeWithText(uiText(R.string.pref_meters, 4321.0)).assertIsDisplayed()
            }
        } finally { context.altitude = original }
    }


    @Test fun decimalAccuracyAndIntegerIntervalValidateAndCancelWithoutWriting() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val accuracy = context.accuracy
        val interval = context.reportDuration
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openPage(scenario, R.id.nav_settings_location)
                compose.scrollToText(uiText(R.string.accuracy)).performClick()
                compose.onNodeWithText(uiText(R.string.number_accuracy_hint)).assertIsDisplayed()
                compose.onNode(hasSetTextAction()).performTextReplacement("0")
                compose.onNodeWithText(uiText(R.string.common_save)).performClick()
                compose.onNodeWithText(uiText(R.string.dialog_accuracy_limit)).assertIsDisplayed()
                assertEquals(accuracy, context.accuracy, 0f)
                compose.onNode(hasSetTextAction()).performTextReplacement("12.5")
                scenario.recreate()
                compose.onNode(hasSetTextAction()).assertTextContains("12.5")
                compose.onNodeWithText(uiText(R.string.common_cancel)).performClick()
                assertEquals(accuracy, context.accuracy, 0f)
                compose.scrollToText(uiText(R.string.accuracy)).performClick()
                compose.onNode(hasSetTextAction()).assertTextContains(accuracy.toString())
                compose.onNode(hasSetTextAction()).performTextReplacement("12.5")
                compose.onNodeWithText(uiText(R.string.common_save)).performClick()
                assertEquals(12.5f, context.accuracy, 0f)

                compose.scrollToText(uiText(R.string.item_report_duration_title)).performClick()
                compose.onNodeWithText(uiText(R.string.number_interval_hint)).assertIsDisplayed()
                compose.onNode(hasSetTextAction()).performTextReplacement("50.5")
                compose.onNodeWithText(uiText(R.string.common_save)).performClick()
                compose.onNodeWithText(uiText(R.string.dialog_interval_invalid)).assertIsDisplayed()
                assertEquals(interval, context.reportDuration)
                compose.onNode(hasSetTextAction()).performTextReplacement("1000")
                compose.onNodeWithText(uiText(R.string.common_save)).performClick()
                assertEquals(1000, context.reportDuration)
                compose.scrollToText(uiText(R.string.item_report_duration_title)).performClick()
                compose.onNode(hasSetTextAction()).performTextReplacement("999")
                compose.onNodeWithText(uiText(R.string.common_cancel)).performClick()
                assertEquals(1000, context.reportDuration)
            }
        } finally { context.accuracy = accuracy; context.reportDuration = interval }
    }

    @Test fun speedAndSatelliteEditorsKeepExistingWritePaths() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val speed = context.speed
        val satellites = context.minSatelliteCount
        val runtime = com.system.location.service.runtime.ScenarioRuntime
        val backend = runtime.state.value.backend
        org.junit.Assert.assertFalse("This test only edits idle configuration", runtime.state.value.isActive)
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        try {
            // Selection only; no backend preparation, scene start or Native hooks.
            org.junit.Assert.assertTrue(kotlinx.coroutines.runBlocking {
                runtime.selectBackend(com.system.location.service.core.backend.BackendType.XPOSED).await()
            })
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openPage(scenario, R.id.nav_settings_motion)
                compose.scrollToText(uiText(R.string.rocker_speed)).performClick()
                compose.onNode(hasSetTextAction()).performTextReplacement("NaN")
                compose.onNodeWithText(uiText(R.string.common_save)).performClick()
                compose.onNodeWithText(uiText(R.string.dialog_speed_limit)).assertIsDisplayed()
                compose.onNode(hasSetTextAction()).performTextReplacement("3.5")
                compose.onNodeWithText(uiText(R.string.common_save)).performClick()
                compose.waitUntil(5_000) { context.speed == 3.5 }
                compose.openPage(scenario, R.id.nav_settings_gnss)
                compose.scrollToText(uiText(R.string.pref_min_satellites)).performClick()
                compose.onNode(hasSetTextAction()).performTextReplacement("129")
                compose.onNodeWithText(uiText(R.string.common_save)).performClick()
                compose.onNodeWithText(uiText(R.string.dialog_count_limit)).assertIsDisplayed()
                assertEquals(satellites, context.minSatelliteCount)
                compose.onNode(hasSetTextAction()).performTextReplacement("0")
                scenario.recreate()
                compose.onNode(hasSetTextAction()).assertTextContains("0")
                captureUi("number-setting-satellites")
                compose.onNodeWithText(uiText(R.string.common_save)).performClick()
                assertEquals(0, context.minSatelliteCount)
                compose.scrollToText(uiText(R.string.pref_min_satellites)).performClick()
                compose.onNode(hasSetTextAction()).performTextReplacement("20")
                compose.onNodeWithText(uiText(R.string.common_cancel)).performClick()
                assertEquals(0, context.minSatelliteCount)
            }
        } finally {
            context.speed = speed
            context.minSatelliteCount = satellites
            org.junit.Assert.assertTrue(kotlinx.coroutines.runBlocking { runtime.selectBackend(backend).await() })
        }
    }
}
