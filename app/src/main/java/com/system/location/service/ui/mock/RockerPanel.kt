package com.system.location.service.ui.mock

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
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
    route: Boolean, canMove: Boolean, targetsEnabled: Boolean, stepEnabled: Boolean, canToggleSteps: Boolean, rocker: RockerView,
    onMinimize: (Boolean) -> Unit, onExpand: () -> Unit, onTargets: () -> Unit,
    onSpeed: (Double) -> Unit, onEditSpeed: () -> Unit, onCells: () -> Unit, onStepSimulation: (Boolean) -> Unit,
    onDrag: (Float, Float) -> Unit, onDragEnd: () -> Unit) {
    val drag = Modifier.pointerInput(Unit) {
        detectDragGestures(onDragEnd = onDragEnd, onDragCancel = onDragEnd) { change, delta ->
            change.consume()
            onDrag(delta.x, delta.y)
        }
    }
    val title = stringResource(if (route) R.string.overlay_route_speed else R.string.rocker_speed)
    val shape = if (minimized) CircleShape else MaterialTheme.shapes.large
    Surface(Modifier.padding(8.dp).shadow(3.dp, shape,
        ambientColor = Color.Black.copy(alpha = .12f),
        spotColor = Color.Black.copy(alpha = .16f)).testTag("rocker_overlay"),
        shape = shape, border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .08f)),
        color = MaterialTheme.colorScheme.surface) {
        if (minimized) IconButton(onClick = { onMinimize(false) },
            modifier = drag.size(48.dp).semantics { stateDescription = status }.testTag("rocker_expand")) {
            Icon(painterResource(R.drawable.ic_home_rocker), stringResource(R.string.overlay_expand),
                tint = MaterialTheme.colorScheme.primary)
        } else Column(Modifier.width(184.dp).padding(8.dp)) {
            Row {
                Icon(painterResource(R.drawable.rocker_grip), stringResource(R.string.overlay_drag),
                    modifier = drag.weight(1f).height(48.dp).padding(12.dp).semantics { stateDescription = status })
                IconButton(onClick = onTargets, enabled = targetsEnabled, modifier = Modifier.size(48.dp).testTag("rocker_targets")) {
                    Icon(painterResource(R.drawable.baseline_robot_24), stringResource(R.string.overlay_target_menu))
                }
                IconButton(onClick = { onMinimize(true) }, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(R.drawable.baseline_close_24), stringResource(R.string.overlay_minimize))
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
                modifier = Modifier.fillMaxWidth().height(152.dp).semantics { if (!canMove) disabled() }.testTag("rocker_direction"))
            TextButton(onClick = onExpand, modifier = Modifier.fillMaxWidth().testTag("rocker_speed_toggle")) {
                Text(stringResource(R.string.overlay_speed_value, speed))
            }
            if (expanded) {
                var draft by remember { mutableStateOf<Float?>(null) }
                val visibleSpeed = draft?.toDouble() ?: speed
                val editSpeedLabel = stringResource(R.string.overlay_speed_edit)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    IconButton(onClick = { onSpeed(speed - .1) }, enabled = speed > 0,
                        modifier = Modifier.testTag("rocker_speed_down")) { Text("−") }
                    TextButton(onClick = onEditSpeed, modifier = Modifier.weight(1f)
                        .semantics { contentDescription = editSpeedLabel }
                        .testTag("rocker_speed_edit"), contentPadding = PaddingValues(horizontal = 2.dp)) {
                        Text(stringResource(R.string.overlay_speed_number, visibleSpeed), maxLines = 1)
                    }
                    IconButton(onClick = { onSpeed(speed + .1) }, enabled = speed < 1000,
                        modifier = Modifier.testTag("rocker_speed_up")) { Text("+") }
                }
                Text(stringResource(R.string.speed_kmh, visibleSpeed * 3.6), style = MaterialTheme.typography.bodySmall)
                Slider(value = visibleSpeed.toFloat(), onValueChange = { draft = it },
                    onValueChangeFinished = {
                        draft?.let { onSpeed(it.toDouble()) }
                        draft = null
                    },
                    valueRange = 0f..maxOf(50.0, ceil(speed / 10.0) * 10.0).toFloat(),
                    modifier = Modifier.semantics { contentDescription = title }.testTag("rocker_speed_slider"))
            }
            TextButton(onClick = onCells, modifier = Modifier.fillMaxWidth().testTag("rocker_nearby_cells")) {
                Text(stringResource(R.string.nearby_cells_title))
            }
            Row(Modifier.fillMaxWidth().testTag("rocker_step_simulation")
                .toggleable(stepEnabled, enabled = canToggleSteps, role = Role.Switch, onValueChange = onStepSimulation)
                .heightIn(min = 48.dp).padding(horizontal = 4.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(stringResource(R.string.step_simulation), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium)
                Switch(checked = stepEnabled, onCheckedChange = null, enabled = canToggleSteps)
            }
        }
    }
}
