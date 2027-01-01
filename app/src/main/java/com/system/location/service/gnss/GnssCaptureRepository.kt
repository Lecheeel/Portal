package com.system.location.service.gnss

import androidx.core.content.ContextCompat
import com.system.location.service.R
import android.content.Context
import com.system.location.service.core.gnss.GnssCapture
import com.system.location.service.core.gnss.GnssCaptureStore
import com.system.location.service.core.gnss.GnssCaptureValidator
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Receiver evidence stays local and is excluded from Android backup. */
class GnssCaptureRepository(context: Context) {
    private val app = context.applicationContext
    private val store = GnssCaptureStore(File(context.noBackupFilesDir, "gnss/receiver-capture.json"))
    private val rejected = GnssCaptureStore(File(context.noBackupFilesDir, "gnss/latest-rejected-capture.json"))

    suspend fun load(): GnssCapture? = withContext(Dispatchers.IO) { store.load() }

    suspend fun save(capture: GnssCapture) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val quality = GnssCaptureValidator.validate(capture, now)
        if (!quality.eligible) {
            // Keep receiver evidence for diagnosis without replacing the last playback source.
            rejected.save(capture)
            val localized = ContextCompat.getContextForLanguage(app)
            error(localized.getString(R.string.capture_rejected, quality.issues.joinToString(transform = localized::captureIssue)))
        }
        store.saveForPlayback(capture, now)
    }
}
