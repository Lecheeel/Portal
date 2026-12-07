package com.system.location.service

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.core.environment.CellTower
import com.system.location.service.core.environment.CellType
import com.system.location.service.core.environment.NearbyCellArea
import com.system.location.service.core.environment.NearbyCellRecord
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.data.persistence.AtomicDocumentStore
import com.system.location.service.environment.NearbyCellCache
import com.system.location.service.environment.NearbyCellChoices
import com.system.location.service.environment.NearbyCellsController
import com.system.location.service.ui.mock.RockerOverlay
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NearbyCellsUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun settingsAndOverlayShareASelectionFromOfflineCache() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val point = Wgs84(35.683, 139.767)
        val area = NearbyCellArea.at(point)
        val directory = File(context.noBackupFilesDir, NearbyCellCache.DIRECTORY_NAME)
        val cacheFile = File(directory, "${area.row}-${area.column}.json")
        val savedCache = cacheFile.takeIf { it.isFile }?.readBytes()
        val settings = context.getSharedPreferences("nearby_cells", Context.MODE_PRIVATE)
        val previous = settings.all
        val overlay = context.getSharedPreferences("rocker_overlay", Context.MODE_PRIVATE)
        val overlayEnabled = overlay.all["enabled"] as? Boolean
        val packageName = context.packageName
        fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
            instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }
        val overlayMode = Regex("SYSTEM_ALERT_WINDOW: (allow|ignore|deny|default)")
            .find(shell("appops get $packageName SYSTEM_ALERT_WINDOW"))?.groupValues?.get(1) ?: "default"
        val lte = CellTower(CellType.LTE, 440, 10, 44, 55, rsrp = -90, mncDigits = 2)
        val records = listOf(NearbyCellRecord(lte, point, 4))
        val generated = NearbyCellChoices.list(area, point, records, true).first { it.modeled }
        val tag = "nearby_cell_${generated.id}"
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        try {
            check(directory.isDirectory || directory.mkdirs())
            AtomicDocumentStore(cacheFile).writeAtomically(Json.encodeToString(NearbyCellCache.Entry.serializer(),
                NearbyCellCache.Entry(System.currentTimeMillis(), records)))
            shell("appops set $packageName SYSTEM_ALERT_WINDOW allow")
            val activity = ActivityScenario.launch(MainActivity::class.java)
            try {
                compose.openPage(activity, R.id.nav_environment)
                activity.onActivity {
                    NearbyCellsController.chooseMode(NearbyCellsController.Mode.DISABLED)
                    NearbyCellsController.supplementNr(false)
                    NearbyCellsController.setTarget(point)
                }
                compose.scrollTo(hasTestTag("nearby_cells_settings")).performClick()
                compose.onNodeWithText(context.getString(R.string.nearby_cells_supplement)).performClick()
                compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag(tag).performScrollTo().performClick().assertIsSelected()
                compose.onNodeWithText(context.getString(android.R.string.ok)).performClick()
                activity.onActivity { check(RockerOverlay.setEnabled(true)) }
                compose.waitUntil(5_000) {
                    runCatching { compose.onNodeWithTag("rocker_expand").assertIsDisplayed(); true }.getOrDefault(false)
                }
                compose.onNodeWithTag("rocker_expand").performClick()
                compose.onNodeWithTag("rocker_nearby_cells").performClick()
                compose.onNodeWithTag("nearby_cells_serving_summary").assertTextContains(
                    context.getString(R.string.nearby_cells_status_manual), substring = true)
                compose.onNodeWithTag(tag).assertDoesNotExist()
                compose.onNodeWithTag("nearby_cells_manual_toggle").performScrollTo().performClick()
                compose.onNodeWithTag(tag).performScrollTo().assertIsSelected()
                compose.onNodeWithTag("nearby_cell_LTE:440:10:44:55").performScrollTo().performClick()
                compose.onNodeWithTag(tag).assertDoesNotExist()
                compose.onNodeWithTag("nearby_cells_serving_summary").assertTextContains("4G LTE", substring = true)
                compose.onNodeWithText(context.getString(R.string.nearby_cells_auto)).performScrollTo().performClick()
                compose.onNodeWithText(context.getString(R.string.nearby_cells_auto)).assertIsSelected()
                compose.onNodeWithTag("nearby_cells_serving_summary").assertTextContains(
                    context.getString(R.string.nearby_cells_status_auto), substring = true)
                compose.onNodeWithText(context.getString(android.R.string.ok)).performClick()
            } finally {
                activity.onActivity { it.finish() }
                compose.waitUntil(5_000) { activity.state == Lifecycle.State.DESTROYED }
                activity.close()
            }
        } finally {
            instrumentation.runOnMainSync {
                RockerOverlay.setEnabled(false)
                NearbyCellsController.chooseMode(NearbyCellsController.Mode.DISABLED)
                NearbyCellsController.setTarget(null)
            }
            overlay.edit().apply { if (overlayEnabled == null) remove("enabled") else putBoolean("enabled", overlayEnabled) }.commit()
            settings.edit().putString("mode", previous["mode"] as? String)
                .putString("manual_id", previous["manual_id"] as? String)
                .apply {
                    val old = previous["supplement_nr"] as? Boolean
                    if (old == null) remove("supplement_nr") else putBoolean("supplement_nr", old)
                }
                .commit()
            if (savedCache == null) cacheFile.delete() else cacheFile.writeBytes(savedCache)
            shell("appops set $packageName SYSTEM_ALERT_WINDOW $overlayMode")
        }
    }
}
