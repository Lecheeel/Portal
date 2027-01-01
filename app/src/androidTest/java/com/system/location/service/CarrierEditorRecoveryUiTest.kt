package com.system.location.service

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.core.carrier.CarrierAppRoute
import com.system.location.service.core.carrier.CarrierIdentityConfig
import com.system.location.service.core.carrier.SimCarrierProfile
import com.system.location.service.debug.CarrierEditorTestActivity
import com.system.location.service.ext.sharedPrefs
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CarrierEditorRecoveryUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun editorText(text: String): SemanticsNodeInteraction {
        compose.onNode(hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(
            androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasText(text))
        return compose.onNodeWithText(text)
    }

    @Test(timeout = 120_000)
    fun dualSimDraftsAndAppSelectionsSurviveNavigationAndRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.sharedPrefs
        val keys = listOf("carrierIdentityEnabled", "carrierIdentityJson")
        val snapshot = preferences.all
        val selectedPackage = "com.example.saved.carrier.target"
        val config = CarrierIdentityConfig(sims = listOf(
            SimCarrierProfile(1, countryIso = "US", mcc = 310, mnc = 260, carrierName = "Saved one"),
            SimCarrierProfile(2, countryIso = "CN", mcc = 460, mnc = 0, mncDigits = 2, carrierName = "Saved two"),
        ), appRoutes = listOf(CarrierAppRoute(selectedPackage)))
        try {
            assertTrue(preferences.edit().putBoolean("carrierIdentityEnabled", false)
                .putString("carrierIdentityJson", Json.encodeToString(CarrierIdentityConfig.serializer(), config)).commit())
            ActivityScenario.launch(CarrierEditorTestActivity::class.java).use { scenario ->
                editorText(uiText(R.string.carrier_saved)).assertIsDisplayed()
                editorText("SIM 1 · Saved one").assertIsDisplayed()
                editorText("SIM 2 · Saved two").assertIsDisplayed()
                editorText(uiText(R.string.carrier_name)).performTextReplacement("Unsaved one")
                // Finish text entry before scrolling to the summary. The IME's focused-field
                // bring-into-view otherwise competes with the LazyColumn scroll on API 35.
                androidx.test.espresso.Espresso.closeSoftKeyboard()
                editorText(uiText(R.string.carrier_unsaved)).assertIsDisplayed()
                editorText(uiText(R.string.carrier_apps)).performClick()
                editorText("SIM 2").performClick()
                editorText(uiText(R.string.carrier_name)).performTextReplacement("Unsaved two")
                scenario.onActivity { activity ->
                    activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                        .hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
                }
                editorText(uiText(R.string.carrier_add)).performClick()
                compose.onNodeWithText(uiText(R.string.app_list_search)).performTextInput(selectedPackage)
                scenario.onActivity { activity ->
                    activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                        .hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
                }
                val selectedPackageRow = compose.onNode(hasText(selectedPackage) and isToggleable())
                selectedPackageRow.assertIsOn().performClick().assertIsOff()
                selectedPackageRow.performClick().assertIsOn()
                compose.onNodeWithText(uiText(R.string.app_list_save, 1)).performClick()
                editorText(uiText(R.string.carrier_name))
                compose.onNode(hasSetTextAction() and hasText("Unsaved two")).assertIsDisplayed()
                scenario.recreate()
                editorText(uiText(R.string.carrier_unsaved)).assertIsDisplayed()
                editorText("SIM 1 · Unsaved one").assertIsDisplayed()
                editorText("SIM 2 · Unsaved two").assertIsDisplayed()
                editorText(uiText(R.string.carrier_apps)).assertIsSelected()
                editorText(uiText(R.string.carrier_name))
                compose.onNode(hasSetTextAction() and hasText("Unsaved two")).assertIsDisplayed()
                editorText("SIM 1").performClick()
                editorText(uiText(R.string.carrier_name))
                compose.onNode(hasSetTextAction() and hasText("Unsaved one")).assertIsDisplayed()
                editorText(selectedPackage).assertIsDisplayed()
            }
        } finally {
            val edit = preferences.edit()
            keys.forEach { key -> when (val value = snapshot[key]) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
                else -> edit.remove(key)
            } }
            check(edit.commit())
        }
    }
}
