package com.system.location.service.gnss

import android.content.Context
import com.system.location.service.R
import com.system.location.service.core.gnss.CaptureIssue
import com.system.location.service.core.gnss.GnssCaptureValidator

internal fun Context.captureIssue(issue: CaptureIssue): String = when (issue) {
    CaptureIssue.WAITING -> getString(R.string.capture_waiting)
    CaptureIssue.FRAMES -> getString(R.string.capture_frames, GnssCaptureValidator.MIN_FRAMES)
    CaptureIssue.WINDOW -> getString(R.string.capture_window)
    CaptureIssue.EXPIRED -> getString(R.string.capture_expired)
    CaptureIssue.OBSERVER -> getString(R.string.capture_observer)
    CaptureIssue.SYNC -> getString(R.string.capture_sync)
    CaptureIssue.HORIZON -> getString(R.string.capture_horizon)
}
