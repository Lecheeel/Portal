package com.system.location.service.ui.mock

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import com.system.location.service.R
import com.system.location.service.android.widget.RockerView
import kotlin.math.ceil

@Composable
internal fun RockerPanel(minimized: Boolean, expanded: Boolean, status: String, speed: Double,
    route: Boolean, canMove: Boolean, targetsEnabled: Boolean, stepEnabled: Boolean, canToggleSteps: Boolean,
    stepFeedback: String?, rocker: RockerView,
    onMinimize: (Boolean) -> Unit, onExpand: () -> Unit, onSettings: () -> Unit, onTargets: () -> Unit,
    onSpeed: (Double) -> Unit, onCells: () -> Unit, onStepSimulation: (Boolean) -> Unit,
    onDrag: (Float, Float) -> Unit, onDragEnd: () -> Unit) {
    val drag = Modifier.pointerInput(Unit) {
        detectDragGestures(onDragEnd = onDragEnd, onDragCancel = onDragEnd) { change, delta ->
            change.consume()
            onDrag(delta.x, delta.y)
        }
    }
    val title = stringResource(if (route) R.string.overlay_route_speed else R.string.rocker_speed)
    var speedDraft by remember(expanded) { mutableStateOf<Float?>(null) }
    val visibleSpeed = speedDraft?.toDouble() ?: speed
    val shape = if (minimized) CircleShape else MaterialTheme.shapes.large
    Surface(Modifier.padding(5.dp).shadow(3.dp, shape,
        ambientColor = Color.Black.copy(alpha = .12f),
        spotColor = Color.Black.copy(alpha = .16f)).testTag("rocker_overlay"),
        shape = shape, border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)),
        color = if (minimized) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface) {
        if (minimized) IconButton(onClick = { onMinimize(false) },
            modifier = drag.size(48.dp).semantics { stateDescription = status }.testTag("rocker_expand")) {
            Icon(painterResource(R.drawable.rocker_minimized_e1), stringResource(R.string.overlay_expand),
                modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
        } else Column(Modifier.width(176.dp).padding(4.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.rocker_grip), stringResource(R.string.overlay_drag),
                    modifier = drag.weight(1f).height(48.dp).padding(8.dp).semantics { stateDescription = status })
                IconButton(onClick = onSettings, modifier = Modifier.size(44.dp).testTag("rocker_settings")) {
                    Icon(painterResource(R.drawable.baseline_settings_24), stringResource(R.string.overlay_settings))
                }
                IconButton(onClick = onTargets, enabled = targetsEnabled, modifier = Modifier.size(44.dp).testTag("rocker_targets")) {
                    Icon(painterResource(R.drawable.baseline_robot_24), stringResource(R.string.overlay_target_menu))
                }
                IconButton(onClick = { onMinimize(true) }, modifier = Modifier.size(44.dp)) {
                    Icon(painterResource(R.drawable.rocker_minimize), stringResource(R.string.overlay_minimize))
                }
            }
            AndroidView(factory = {
                (rocker.parent as? android.view.ViewGroup)?.removeView(rocker)
                rocker
            }, update = {
                it.isEnabled = canMove
                it.alpha = if (canMove) 1f else .55f
                ViewCompat.setStateDescription(it, status)
            },
                modifier = Modifier.size(124.dp).semantics { if (!canMove) disabled() }.testTag("rocker_direction"))
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                val expandedLabel = stringResource(if (expanded) R.string.overlay_expanded else R.string.overlay_collapsed)
                TextButton(onClick = onExpand, modifier = Modifier.weight(1f).testTag("rocker_speed_toggle")
                    .semantics { stateDescription = expandedLabel },
                    contentPadding = PaddingValues(horizontal = 1.dp)) {
                    Text(stringResource(R.string.overlay_speed_value, visibleSpeed),
                        style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                IconButton(onClick = onCells, modifier = Modifier.size(48.dp).testTag("rocker_nearby_cells")) {
                    Icon(painterResource(R.drawable.rocker_cell_tower), stringResource(R.string.nearby_cells_title))
                }
                FilledIconToggleButton(checked = stepEnabled, onCheckedChange = onStepSimulation,
                    enabled = canToggleSteps, modifier = Modifier.size(48.dp).testTag("rocker_step_simulation"),
                    colors = IconButtonDefaults.filledIconToggleButtonColors(
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        disabledContainerColor = if (stepEnabled) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    )) {
                    Icon(painterResource(R.drawable.rocker_walk), stringResource(R.string.step_simulation))
                }
            }
            if (expanded) {
                Slider(value = visibleSpeed.toFloat(), onValueChange = { speedDraft = it },
                    onValueChangeFinished = {
                        speedDraft?.let { onSpeed(it.toDouble()) }
                        speedDraft = null
                    },
                    valueRange = 0f..maxOf(50.0, ceil(speed / 10.0) * 10.0).toFloat(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                        .semantics { contentDescription = title }.testTag("rocker_speed_slider"))
            }
            if (stepFeedback != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 4.dp),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                ) {
                    Text(stepFeedback, Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
