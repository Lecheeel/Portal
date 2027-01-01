package com.system.location.service.gnss

import androidx.core.content.ContextCompat
import com.system.location.service.R
import android.content.Context
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.core.gnss.GnssCaptureStore
import com.system.location.service.core.gnss.GnssCaptureValidator
import com.system.location.service.android.root.RootEnvironmentProbe
import com.system.location.service.runtime.XposedServiceBridge
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Startup choices are separate from the live module's transient switches. */
var Context.gnssReplayOnStart: Boolean
    get() = sharedPrefs.getBoolean("gnssReplayOnStart", false)
    set(value) { sharedPrefs.edit().putBoolean("gnssReplayOnStart", value).apply() }

val Context.replayEnvironmentName: String
    get() = sharedPrefs.getString("replayEnvironmentName", "").orEmpty()

/** Called after the authenticated system-module handshake, before its full config is sent. */
internal suspend fun Context.applySatelliteStartupDefaults(systemModuleActive: Boolean) {
    if (!systemModuleActive || sharedPrefs.contains("gnssReplayOnStart") ||
        sharedPrefs.getString("gnssSimulationMode", null) == "OFF") return
    withContext(Dispatchers.IO) {
        val rooted = XposedServiceBridge.supportsSystemScope() || RootEnvironmentProbe.isAvailable()
        // Read after the probe so a manual choice made while checking Root wins.
        val additions = SatelliteStartupDefaults.additions(sharedPrefs.all, rooted, systemModuleActive)
        if (additions.isNotEmpty()) {
            check(sharedPrefs.edit().apply {
                additions.forEach { (key, value) -> when (value) {
                    is Boolean -> putBoolean(key, value)
                    is String -> putString(key, value)
                } }
            }.commit()) { ContextCompat.getString(this@applySatelliteStartupDefaults, R.string.capture_startup) }
        }
    }
}

/** Called off the main thread, including every start, since receiver evidence expires. */
internal fun Context.gnssReplayProblem(): String? {
    if (!gnssReplayOnStart || sharedPrefs.getString("gnssSimulationMode", "AUTONOMOUS") != "REPLAY") return null
    val localized = ContextCompat.getContextForLanguage(this)
    return try {
        val capture = GnssCaptureStore(File(noBackupFilesDir, "gnss/receiver-capture.json")).load()
            ?: return localized.getString(R.string.capture_choose)
        GnssCaptureValidator.validate(capture, System.currentTimeMillis()).takeUnless { it.eligible }
            ?.let { localized.getString(R.string.capture_unusable, it.issues.joinToString(transform = localized::captureIssue)) }
    } catch (_: Exception) { localized.getString(R.string.capture_unreadable) }
}
