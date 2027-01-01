package com.system.location.service

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.core.view.WindowInsetsControllerCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.designsystem.theme.PortalAppearance
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppearanceUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun themeChangesLiveAndRetainsBothSeedsAcrossRecreation() {
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("portal_appearance", 0)
        val original = prefs.all
        try {
            PortalAppearance().save(context)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openPage(scenario, R.id.nav_settings)
                compose.scrollToText(uiText(R.string.category_theme)).performClick()
                compose.waitForPage(scenario, R.id.nav_settings_theme)
                compose.scrollToText(uiText(R.string.appearance_green)).assertIsSelected()
                fun brightness(label: String, light: Boolean) {
                    compose.scrollToText(label).performClick().assertIsSelected()
                    scenario.onActivity {
                        val bars = WindowInsetsControllerCompat(it.window, it.window.decorView)
                        assertEquals(light, bars.isAppearanceLightStatusBars)
                        assertEquals(light, bars.isAppearanceLightNavigationBars)
                    }
                }
                brightness(uiText(R.string.appearance_light), true)
                compose.scrollToText(uiText(R.string.appearance_blue)).performClick().assertIsSelected()
                if (PortalAppearance.dynamicAvailable) {
                    compose.scrollToText(uiText(R.string.appearance_dynamic)).performClick().assertIsSelected()
                    captureUi("theme-dynamic")
                } else compose.scrollToText(uiText(R.string.appearance_dynamic)).assertIsNotEnabled()
                compose.scrollToText(uiText(R.string.appearance_custom)).performClick()
                compose.scrollToText(uiText(R.string.appearance_theme_color)).performClick()
                compose.onNode(hasSetTextAction()).performTextReplacement("abc")
                compose.onNodeWithText(uiText(R.string.action_apply_color)).assertIsNotEnabled()
                compose.onNode(hasSetTextAction()).performTextReplacement("#4758ec")
                compose.onNodeWithText(uiText(R.string.action_apply_color)).performClick()
                compose.scrollToText(uiText(R.string.appearance_accent_color)).performClick()
                compose.onNodeWithContentDescription("#B34B16").performClick()
                compose.onNodeWithText(uiText(R.string.action_apply_color)).performClick()
                brightness(uiText(R.string.appearance_dark), false)
                scenario.recreate()
                compose.scrollToText(uiText(R.string.appearance_dark)).assertIsSelected()
                compose.scrollToText(uiText(R.string.appearance_custom)).assertIsSelected()
                compose.scrollToText("#4758EC").assertIsDisplayed()
                compose.scrollToText("#B34B16").assertIsDisplayed()
                compose.scrollToText(uiText(R.string.appearance_preview))
                captureUi("theme-custom")
                compose.scrollToText(uiText(R.string.appearance_reset)).performClick()
                compose.scrollToText(uiText(R.string.appearance_green)).assertIsSelected()
                compose.scrollTo(hasText(uiText(R.string.appearance_system)) and !hasTestTag("language-system")).assertIsSelected()
            }
        } finally {
            prefs.edit().clear().apply {
                original.forEach { (key, value) -> when (value) {
                    is String -> putString(key, value)
                    is Int -> putInt(key, value)
                } }
            }.apply()
        }
    }
}
