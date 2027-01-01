package com.system.location.service

import android.content.Intent
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.ui.settings.LauncherIcon
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LauncherIconUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun iconDraftCancelApplyRecreateAndLauncherEntryStayConsistent() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.packageManager
        val original = LauncherIcon.current(context)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
        fun assertEntry(icon: LauncherIcon) {
            val entries = manager.queryIntentActivities(intent, 0)
            assertEquals("Exactly one desktop entry", 1, entries.size)
            val activity = entries.single().activityInfo
            assertEquals(icon, LauncherIcon.current(context))
            assertEquals(icon.component(context).className, activity.name)
            assertTrue(context.getDrawable(activity.iconResource) is AdaptiveIconDrawable)
        }
        try {
            val resources = LauncherIcon.entries.map { icon ->
                LauncherIcon.select(context, icon)
                assertEntry(icon)
                manager.getActivityInfo(icon.component(context), 0).iconResource
            }
            assertEquals(
                "Each choice uses a distinct launcher resource",
                LauncherIcon.entries.size,
                resources.toSet().size,
            )
            LauncherIcon.select(context, LauncherIcon.STANDARD)
            acceptSelectedMapForUiTest()
            grantUiPermissions()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.openPage(scenario, R.id.nav_settings_updates)
                compose.onNodeWithText(context.getString(R.string.icon_title)).performClick()
                compose.onNode(hasText(context.getString(LauncherIcon.NEON.labelRes)) and isSelectable()).performScrollTo().performClick()
                scenario.recreate()
                compose.onNode(hasText(context.getString(R.string.icon_neon)) and isSelectable()).assertIsSelected()
                compose.onNodeWithText(context.getString(R.string.common_cancel)).performClick()
                assertEntry(LauncherIcon.STANDARD)
                compose.onNodeWithText(context.getString(R.string.icon_title)).performClick()
                compose.onNode(hasText(context.getString(LauncherIcon.NEON.labelRes)) and isSelectable()).performScrollTo().performClick()
                compose.onNode(hasText(context.getString(R.string.icon_neon)) and isSelectable()).assertIsSelected()
                android.os.SystemClock.sleep(350)
                captureUi("launcher-icon-picker")
                compose.onNodeWithText(context.getString(R.string.action_apply_color), useUnmergedTree = true).performClick()
                compose.waitForIdle()
                assertEntry(LauncherIcon.NEON)
                scenario.recreate()
                compose.onNodeWithText(context.getString(R.string.icon_neon)).assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.icon_title)).performClick()
                compose.onNode(hasText(context.getString(LauncherIcon.STANDARD.labelRes)) and isSelectable()).performScrollTo().performClick()
                compose.onNodeWithText(context.getString(R.string.action_apply_color), useUnmergedTree = true).performClick()
                compose.waitForIdle()
                assertEntry(LauncherIcon.STANDARD)
                scenario.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
                compose.waitUntil(5_000) {
                    var landscape = false
                    scenario.onActivity { landscape = it.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE }
                    landscape
                }
                compose.onNodeWithText(context.getString(R.string.icon_title)).performScrollTo().performClick()
                compose.onNode(hasText(context.getString(LauncherIcon.G4.labelRes)) and isSelectable()).performScrollTo().performClick()
                compose.onNodeWithText(context.getString(R.string.action_apply_color), useUnmergedTree = true).assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.common_cancel)).assertIsDisplayed().performClick()
                assertEntry(LauncherIcon.STANDARD)
                scenario.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            }
            // Launch the enabled alias, not only the explicit MainActivity test entry.
            LauncherIcon.select(context, LauncherIcon.NEON)
            ActivityScenario.launch<MainActivity>(Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER).setComponent(LauncherIcon.NEON.component(context))).use {
                compose.onNodeWithText(context.getString(R.string.home_start)).assertIsDisplayed()
            }
        } finally { LauncherIcon.select(context, original) }
    }
}
