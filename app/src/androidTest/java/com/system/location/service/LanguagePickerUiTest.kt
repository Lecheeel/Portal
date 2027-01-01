package com.system.location.service

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.debug.LanguageTestActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LanguagePickerUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun switchLanguagesAndRestoreSystemOnNarrowScreen() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(LanguageTestActivity::class.java).use { scenario ->
            val original = AppCompatDelegate.getApplicationLocales()
            try {
                InstrumentationRegistry.getArguments().getString("expectedLanguageTag")?.let { expected ->
                    compose.onNodeWithTag("language-$expected").assertIsSelected()
                    scenario.onActivity { activity ->
                        assertEquals(expected, com.system.location.service.ui.settings.pickerLanguage(
                            androidx.core.os.LocaleListCompat.wrap(activity.resources.configuration.locales)))
                    }
                }
                for ((tag, heading) in listOf(
                    "en" to "App language", "ja" to "アプリの言語",
                    "zh-Hant" to "應用程式語言", "zh-Hans" to "应用语言",
                )) {
                    val chip = compose.onNodeWithTag("language-$tag")
                    chip.assertIsDisplayed().performClick()
                    compose.waitUntil(10_000) {
                        compose.onAllNodesWithText(heading).fetchSemanticsNodes().isNotEmpty()
                    }
                    chip.assertIsSelected()
                    assertEquals(tag, AppCompatDelegate.getApplicationLocales().toLanguageTags())
                    scenario.recreate()
                    compose.onNodeWithText(heading).assertIsDisplayed()
                    chip.assertIsSelected()
                    for (label in listOf(heading, "简体中文", "繁體中文", "日本語", "English")) {
                        assertFullText(tag, label)
                    }
                    val titles = mutableListOf<String>()
                    scenario.onActivity { activity ->
                        activity.showSatellitePolicy = true
                        for (id in listOf(R.string.sat_mode, R.string.sat_policy, R.string.sat_environment)) {
                            titles += activity.getString(id)
                        }
                    }
                    for (label in titles) {
                        compose.onNodeWithText(label, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
                        assertFullText(tag, label)
                    }
                    scenario.onActivity { it.showSatellitePolicy = false }
                    compose.waitForIdle()
                }
                compose.onNodeWithTag("language-system").performClick()
                compose.waitUntil(10_000) { AppCompatDelegate.getApplicationLocales().isEmpty }
                compose.onNodeWithTag("language-system").assertIsSelected()
            } finally {
                try {
                    // AppCompat needs a live delegate to reach LocaleManager on Android 13+.
                    instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(original) }
                    compose.waitUntil(10_000) { AppCompatDelegate.getApplicationLocales() == original }
                    compose.waitForIdle()
                } finally {
                    // Finish directly: MIUI can block ActivityScenario's helper Activity.
                    scenario.onActivity { it.finish() }
                    compose.waitUntil(5_000) { scenario.state == androidx.lifecycle.Lifecycle.State.DESTROYED }
                }
            }
        }
    }

    private fun assertFullText(tag: String, label: String) {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(label, useUnmergedTree = true)
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) {
                it(results)
            }
        val layout = results.single()
        // The paragraph can be wider than the content-sized node. Check actual line bounds.
        assertEquals(label.length, layout.getLineEnd(layout.lineCount - 1))
        for (line in 0 until layout.lineCount) {
            assertFalse("$tag: $label", layout.isLineEllipsized(line) ||
                layout.getLineLeft(line) < -1f || layout.getLineRight(line) > layout.size.width + 1f ||
                layout.getLineBottom(line) > layout.size.height + 1f)
        }
    }
}
