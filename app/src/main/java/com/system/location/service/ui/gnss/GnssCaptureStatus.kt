package com.system.location.service.ui.gnss

import com.system.location.service.gnss.captureIssue
import androidx.compose.ui.platform.LocalContext
import com.system.location.service.R
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.core.gnss.GnssCapturePlaybackState
import com.system.location.service.core.gnss.ReceiverGnssSource
import com.system.location.service.ui.viewmodel.GnssCaptureViewModel

/** The preview is local evidence, not a claim about a third-party receiver's current callbacks. */
@Composable
internal fun GnssCaptureStatus(model: GnssCaptureViewModel, minimumSatellites: Int) {
    val context = LocalContext.current
    val flow = remember(model, minimumSatellites) { model.preview(minimumSatellites) }
    val preview by flow.collectAsStateWithLifecycle(initialValue = null)
    Column {
        val current = preview
        if (current == null) {
            Text(context.getString(R.string.capture_loading), style = MaterialTheme.typography.bodySmall)
        } else when (current.state) {
            GnssCapturePlaybackState.WAITING_FOR_CAPTURE -> Unit
            GnssCapturePlaybackState.INVALID_CAPTURE -> {
                Text(context.getString(R.string.capture_missing), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error)
                current.issues.forEach { Text(context.captureIssue(it), style = MaterialTheme.typography.bodySmall) }
            }
            GnssCapturePlaybackState.READY -> current.frame?.let { frame ->
                val sourceLabel = when (frame.source) {
                    ReceiverGnssSource.STATISTICAL_REPLAY -> context.getString(R.string.capture_stat)
                    ReceiverGnssSource.BROADCAST_EPHEMERIS -> context.getString(R.string.capture_orbit)
                    ReceiverGnssSource.HYBRID_BROADCAST_REPLAY -> context.getString(R.string.capture_hybrid)
                    ReceiverGnssSource.AUTONOMOUS -> context.getString(R.string.capture_sky)
                }
                Text(context.getString(R.string.capture_reference, sourceLabel, frame.availableSatelliteCapacity, frame.satellites.size),
                    style = MaterialTheme.typography.bodySmall)
                Text(if (minimumSatellites == 0) {
                    if (frame.source == ReceiverGnssSource.STATISTICAL_REPLAY) context.getString(R.string.capture_dist)
                    else context.getString(R.string.capture_geometry)
                }
                    else context.getString(if (frame.satellites.size >= minimumSatellites) R.string.capture_met else R.string.capture_under, minimumSatellites),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (frame.satellites.size < minimumSatellites) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant)
                frame.diagnostics.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
