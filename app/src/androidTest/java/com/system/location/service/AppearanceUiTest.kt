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
                compose.scrollToText("主题").performClick()
                compose.waitForPage(scenario, R.id.nav_settings_theme)
                compose.scrollToText("默认绿").assertIsSelected()
                fun brightness(label: String, light: Boolean) {
                    compose.scrollToText(label).performClick().assertIsSelected()
                    scenario.onActivity {
                        val bars = WindowInsetsControllerCompat(it.window, it.window.decorView)
                        assertEquals(light, bars.isAppearanceLightStatusBars)
                        assertEquals(light, bars.isAppearanceLightNavigationBars)
                    }
                }
                brightness("浅色", true)
                compose.scrollToText("经典蓝").performClick().assertIsSelected()
                if (PortalAppearance.dynamicAvailable) {
                    compose.scrollToText("动态取色").performClick().assertIsSelected()
                    captureUi("theme-dynamic")
                } else compose.scrollToText("动态取色").assertIsNotEnabled()
                compose.scrollToText("自定义").performClick()
                compose.scrollToText("主题色").performClick()
                compose.onNode(hasSetTextAction()).performTextReplacement("abc")
                compose.onNodeWithText("应用").assertIsNotEnabled()
                compose.onNode(hasSetTextAction()).performTextReplacement("#4758ec")
                compose.onNodeWithText("应用").performClick()
                compose.scrollToText("强调色").performClick()
                compose.onNodeWithContentDescription("#B34B16").performClick()
                compose.onNodeWithText("应用").performClick()
                brightness("深色", false)
                scenario.recreate()
                compose.scrollToText("深色").assertIsSelected()
                compose.scrollToText("自定义").assertIsSelected()
                compose.scrollToText("#4758EC").assertIsDisplayed()
                compose.scrollToText("#B34B16").assertIsDisplayed()
                compose.scrollToText("配色预览")
                captureUi("theme-custom")
                compose.scrollToText("恢复默认主题").performClick()
                compose.scrollToText("默认绿").assertIsSelected()
                compose.scrollTo(hasText("跟随系统") and !hasTestTag("language-system")).assertIsSelected()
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
