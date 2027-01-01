package com.system.location.service

import android.app.Notification
import android.app.NotificationManager
import android.location.LocationManager
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.backend.mock.AndroidMockProviderPort
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.backend.Capability
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.core.runtime.RuntimePhase
import com.system.location.service.core.scenario.Route
import com.system.location.service.core.scenario.Scenario
import com.system.location.service.data.repository.LibraryRepositories
import com.system.location.service.runtime.ScenarioRuntime
import com.system.location.service.runtime.ScenarioService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Requires a disposable emulator: playback writes the last scenario and changes system providers. */
@RunWith(AndroidJUnit4::class)
class RunningLanguageUiTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun changingLanguageKeepsLiveRouteAndSavedData() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("runningLanguageLab") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val runtime = ScenarioRuntime
        runBlocking { runtime.awaitInitialized() }
        check(!runtime.state.value.isActive && runtime.state.value.backend == BackendType.MOCK_PROVIDER)
        check(AndroidMockProviderPort(app).permissionGranted())
        acceptSelectedMapForUiTest()
        grantUiPermissions()
        val locations = app.getSystemService(LocationManager::class.java)
        val notifications = app.getSystemService(NotificationManager::class.java)
        val id = UUID.randomUUID().toString()
        val route = Route("route-$id", "東京 · 路線 100%", listOf(Wgs84(35.0, 139.0), Wgs84(35.0, 139.1)))
        val scene = Scenario(id, "模拟 · テスト %1\$s", route = route)
        val library = LibraryRepositories.scenarios
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            val original = AppCompatDelegate.getApplicationLocales()
            compose.openPage(activity, R.id.nav_settings_theme)
            val previous = library.list()
            library.create(scene)
            try {
                assertTrue(runBlocking { runtime.start(scene).await() })
                runtime.mockWirelessReminder.value?.let(runtime::dismissMockWirelessReminder)
                compose.waitUntil(10_000) { runtime.state.value.progress > 0.0 }
                val start = runtime.state.value
                for (tag in listOf("ja", "zh-Hant", "en", "zh-Hans", "system")) {
                    val paused = tag == "system"
                    if (paused) assertTrue(runBlocking { runtime.pause().await() })
                    val before = runtime.state.value
                    val chip = compose.onNodeWithTag("language-$tag")
                    chip.performScrollTo().performClick()
                    compose.waitUntil(10_000) {
                        AppCompatDelegate.getApplicationLocales().toLanguageTags() == (if (paused) "" else tag) &&
                            compose.onAllNodesWithText(uiText(R.string.appearance_language)).fetchSemanticsNodes().isNotEmpty()
                    }
                    chip.assertIsSelected()
                    if (!paused) compose.waitUntil(10_000) {
                        val gps = locations.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                        gps != null && gps.elapsedRealtimeNanos > before.sample!!.elapsedNanos &&
                            gps.longitude in 139.0..139.1 && runtime.state.value.progress > before.progress
                    }
                    val after = runtime.state.value
                    assertEquals(if (paused) RuntimePhase.PAUSED else RuntimePhase.RUNNING, after.phase)
                    assertEquals(start.startedAt, after.startedAt)
                    assertEquals(scene.id, after.scenarioId)
                    assertEquals(scene.name, after.scenarioName)
                    assertEquals(route.id, after.routeId)
                    assertEquals(BackendType.MOCK_PROVIDER, after.backend)
                    assertEquals(start.capabilities.mapValues { it.value.availability },
                        after.capabilities.mapValues { it.value.availability })
                    assertNull(after.error)
                    if (paused) assertEquals(before.progress, after.progress, 0.0)
                    else assertTrue(after.submissionHealth.count > before.submissionHealth.count)
                    assertEquals(previous + scene, library.list())
                    val title = uiText(R.string.notify_scenario)
                    compose.waitUntil(10_000) {
                        val capabilities = runtime.state.value.capabilities
                        capabilities[Capability.STANDARD_MOCK]?.reason == uiText(R.string.provider_standard) &&
                            capabilities[Capability.BACKGROUND_PLAYBACK]?.reason == uiText(R.string.provider_foreground) &&
                            capabilities[Capability.GMS_FUSED]?.reason == uiText(R.string.gms_optional)
                    }
                    compose.waitUntil(10_000) {
                        val notification = notifications.activeNotifications.singleOrNull {
                            it.id == ScenarioService.NOTIFICATION_ID
                        }?.notification
                        notification?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString() == title &&
                            notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() == uiText(R.string.notify_detail) &&
                            notification.actions.single().title.toString() == uiText(R.string.notify_stop)
                    }
                    Log.i("PortalLocale", "$tag ${after.phase} ${after.backend} progress=${after.progress} submissions=${after.submissionHealth.count} title=$title")
                }
                val frozen = runtime.state.value.progress
                assertTrue(runBlocking { runtime.resume().await() })
                compose.waitUntil(10_000) { runtime.state.value.progress > frozen }
                assertEquals(start.startedAt, runtime.state.value.startedAt)
                assertEquals(RuntimePhase.RUNNING, runtime.state.value.phase)
            } finally {
                try {
                    runBlocking { assertTrue(runtime.stop().await()) }
                } finally {
                    library.delete(id)
                    instrumentation.runOnMainSync { AppCompatDelegate.setApplicationLocales(original) }
                    compose.waitForIdle()
                }
            }
            assertEquals(previous, library.list())
            assertFalse(runtime.state.value.isActive)
            compose.waitUntil(10_000) { notifications.activeNotifications.none { it.id == ScenarioService.NOTIFICATION_ID } }
        }
    }
}
