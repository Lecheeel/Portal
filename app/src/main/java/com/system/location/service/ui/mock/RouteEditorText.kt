package com.system.location.service.ui.mock

import android.content.Context
import com.system.location.service.R
import com.system.location.service.core.planning.DraftNotice
import com.system.location.service.core.planning.RouteDraft

internal fun RouteDraft.statusText(context: Context): String? =
    message?.let { context.draftMessage(it, route?.points?.size ?: 0) }

internal fun Exception.routeEditorMessage(context: Context): String =
    message?.let { context.draftMessage(it, 0) } ?: context.getString(R.string.editor_failed)

private fun Context.draftMessage(message: String, count: Int): String {
    val label = when (val notice = DraftNotice.fromMessage(message)) {
        DraftNotice.READ_FAILED, DraftNotice.WRITE_FAILED -> {
            val detail = notice.detail(message)
            val reason = if (DraftNotice.fromMessage(detail) == DraftNotice.FILE_TOO_LARGE) {
                getString(R.string.library_too_large)
            } else detail
            return getString(if (notice == DraftNotice.READ_FAILED) R.string.editor_read else R.string.editor_write, reason)
        }
        DraftNotice.FILE_TOO_LARGE -> R.string.library_too_large
        DraftNotice.INTERRUPTED -> R.string.editor_interrupted
        DraftNotice.DIFFERENT_ENDPOINTS -> R.string.editor_different
        DraftNotice.TOO_LONG -> R.string.editor_too_long
        DraftNotice.EMPTY_RESULT -> R.string.editor_empty
        DraftNotice.TOO_MANY_POINTS -> R.string.editor_too_many
        DraftNotice.MIN_POINTS -> R.string.editor_min_points
        DraftNotice.MANUAL_READY -> return getString(R.string.editor_point_count, count)
        DraftNotice.PLANNED -> R.string.editor_planned
        DraftNotice.PARSE_FAILED -> R.string.editor_parse
        DraftNotice.TIMEOUT -> R.string.editor_timeout
        DraftNotice.PLAN_FAILED -> R.string.editor_plan_failed
        null -> return message
    }
    return getString(label)
}
