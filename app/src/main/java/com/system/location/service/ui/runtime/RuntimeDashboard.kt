package com.system.location.service.ui.runtime

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.Canvas
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.text
import androidx.compose.ui.semantics.getTextLayoutResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.system.location.service.runtime.MotionQueue
import com.system.location.service.runtime.ScenarioRuntime
import com.system.location.service.ui.advanceHeading
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.flow.conflate
import androidx.compose.ui.text.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.system.location.service.R
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.location.LocationSample
import com.system.location.service.core.runtime.RuntimePhase
import com.system.location.service.core.runtime.RuntimeState
import com.system.location.service.ui.displayLabel
import com.system.location.service.ui.displayStates

internal enum class Signal { ACTIVE, WAITING, FAILED, IDLE }

@Composable
internal fun RuntimeDeviceIndicators(backend: BackendType, env: RuntimeEnvironment) {
    val checks = buildList {
        if (backend == BackendType.MOCK_PROVIDER) {
            add(stringResource(R.string.indicator_mock) to env.mockAllowed)
        } else {
            add(stringResource(R.string.runtime_root) to env.rootPresent)
            add("Xposed" to env.moduleConnected)
        }
        add(stringResource(R.string.indicator_precise) to env.preciseLocation)
        add(stringResource(R.string.runtime_location) to env.locationEnabled)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / (76.dp * LocalDensity.current.fontScale)).toInt().coerceIn(1, checks.size)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            checks.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { (label, ready) ->
                        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {},
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            val tint = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            Icon(painterResource(if (ready) R.drawable.ic_runtime_check else R.drawable.baseline_close_24),
                                if (ready) stringResource(R.string.indicator_ok) else stringResource(R.string.phase_error), Modifier.size(24.dp)
                                    .background(tint.copy(alpha = .12f), CircleShape).padding(3.dp), tint = tint)
                            Text(label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (row.size < columns) Spacer(Modifier.weight((columns - row.size).toFloat()))
                }
            }
        }
    }
}

@Composable
internal fun StatusDot(signal: Signal) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .5f
    val tint = when (signal) {
        Signal.ACTIVE -> if (dark) Color(0xFF6CDFAC) else Color(0xFF00794D)
        Signal.WAITING -> if (dark) Color(0xFFFFC765) else Color(0xFF965900)
        Signal.FAILED -> colors.error
        Signal.IDLE -> colors.outline
    }
    Box(Modifier.size(8.dp).background(tint, CircleShape))
}

@Composable
internal fun MotionDashboard(state: RuntimeState, onPauseResume: () -> Unit, onStop: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val readings = rememberReadings(state)
    val paused = state.phase == RuntimePhase.PAUSED
    Column(Modifier.fillMaxWidth().testTag("dashboard-motion")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusDot(when (state.phase) {
                RuntimePhase.RUNNING, RuntimePhase.HOLDING -> Signal.ACTIVE
                RuntimePhase.ERROR -> Signal.FAILED
                RuntimePhase.IDLE, RuntimePhase.STOPPED -> Signal.IDLE
                else -> Signal.WAITING
            })
            Text(state.displayLabel(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(state.backend.displayLabel(), Modifier.background(colors.surfaceContainerHigh, CircleShape)
                .padding(horizontal = 12.dp, vertical = 3.dp), color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge)
        }
        state.scenarioName?.let {
            Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            val stack = maxWidth < 280.dp * LocalDensity.current.fontScale
            val metrics: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row {
                        Metric(stringResource(R.string.metric_speed), readings.speed)
                        Metric(stringResource(R.string.metric_bearing), readings.bearing)
                    }
                    Row {
                        Metric(stringResource(R.string.metric_altitude), readings.altitude)
                        Metric(stringResource(R.string.metric_accuracy), readings.accuracy)
                    }
                }
            }
            if (stack) metrics() else Row(verticalAlignment = Alignment.CenterVertically) {
                HeadingDial(readings.bearing, state.startedAt)
                Spacer(Modifier.width(16.dp))
                metrics()
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(R.drawable.ic_home_coordinates), stringResource(R.string.dashboard_mock), Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            Reading(readings.coordinates, MaterialTheme.typography.bodyMedium, stringResource(R.string.dashboard_wait))
        }
        if (state.routeId != null && state.isActive) {
            val progress = state.progress.toFloat().coerceIn(0f, 1f)
            val label = stringResource(R.string.dashboard_progress)
            // Expose one named progress indicator instead of three separate announcements.
            Row(Modifier.padding(top = 10.dp).clearAndSetSemantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
            }, verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(label, style = MaterialTheme.typography.labelMedium)
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.weight(1f))
                Text("%.1f%%".format(progress * 100), style = MaterialTheme.typography.labelLarge)
            }
        }
        state.error?.let {
            Text("${it.stage} · ${it.reason}", Modifier.padding(top = 8.dp), color = colors.error,
                style = MaterialTheme.typography.bodySmall)
        }
        if (state.isActive || state.phase == RuntimePhase.ERROR) {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton(onPauseResume, Modifier.weight(1f), enabled = paused || state.phase == RuntimePhase.RUNNING) {
                    Icon(painterResource(if (paused) R.drawable.rounded_play_arrow_24 else R.drawable.ic_portal_pause), null, Modifier.size(18.dp))
                    Text(if (paused) stringResource(R.string.dashboard_resume) else stringResource(R.string.dashboard_pause))
                }
                OutlinedButton(onStop, Modifier.weight(1f), enabled = state.phase != RuntimePhase.STOPPING) {
                    Icon(painterResource(R.drawable.baseline_stop_24), null, Modifier.size(18.dp))
                    Text(stringResource(R.string.notify_stop))
                }
            }
        }
    }
}

private data class ReadingText(val speed: String, val bearing: String, val altitude: String, val accuracy: String, val coordinates: String)

private fun LocationSample.formatReadings(locale: Locale) = ReadingText(
    "%.1f km/h".format(locale, speed * 3.6), "%.1f°".format(locale, bearing),
    "%.1f m".format(locale, altitude), "±%.1f m".format(locale, accuracy),
    "%.6f, %.6f".format(Locale.ROOT, latitude, longitude),
)

private class Readings {
    val speed = mutableStateOf<String?>(null)
    val bearing = mutableStateOf<String?>(null)
    val altitude = mutableStateOf<String?>(null)
    val accuracy = mutableStateOf<String?>(null)
    val coordinates = mutableStateOf<String?>(null)
}

@Composable
private fun rememberReadings(controls: RuntimeState): Readings {
    val locale = LocalConfiguration.current.locales[0]
    val readings = remember(controls.scenarioId, controls.startedAt, controls.isActive) { Readings() }
    val owner = LocalLifecycleOwner.current
    if (controls.isActive) LaunchedEffect(owner, readings, locale) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            ScenarioRuntime.state.displayStates()
                .map { it.sample?.formatReadings(locale) }
                .flowOn(Dispatchers.Default)
                .collect { values ->
                    readings.bearing.value = values?.bearing
                    readings.speed.value = values?.speed
                    readings.altitude.value = values?.altitude
                    readings.accuracy.value = values?.accuracy
                    readings.coordinates.value = values?.coordinates
                }
        }
    }
    return readings
}

// Measure the first value and constraint changes synchronously. Subsequent values use a
// separate measurer off main; only a height change (e.g. wrapping) needs another layout.
@Composable
private fun Reading(value: State<String?>, style: TextStyle, empty: String = "—") {
    val measurer = rememberTextMeasurer(cacheSize = 1)
    val worker = rememberTextMeasurer(cacheSize = 0)
    val color = LocalContentColor.current
    val bounds = remember(measurer, style) { mutableStateOf<Constraints?>(null) }
    val measured = remember(bounds, value, empty) { mutableStateOf<TextLayoutResult?>(null) }
    val size by remember(measured) { derivedStateOf(structuralEqualityPolicy()) { measured.value?.size } }
    LaunchedEffect(measured, worker) {
        snapshotFlow { bounds.value to (value.value ?: empty) }.conflate().map { (constraints, text) ->
            constraints?.let { worker.measure(text, style, constraints = it) }
        }.flowOn(Dispatchers.Default).collect { result ->
            if (result != null && result.layoutInput.constraints == bounds.value &&
                result.layoutInput.text.text == (value.value ?: empty)) measured.value = result
        }
    }
    Layout(content = {}, modifier = Modifier.fillMaxWidth().graphicsLayer().semantics {
        text = measured.value?.layoutInput?.text ?: AnnotatedString(empty)
        getTextLayoutResult { results -> measured.value?.let { results.add(it) } ?: false }
    }.drawBehind {
        measured.value?.let { drawText(it, color) }
    }) { _, constraints ->
        if (bounds.value != constraints || size == null) {
            measured.value = measurer.measure(value.value ?: empty, style, constraints = constraints)
            bounds.value = constraints
        }
        val current = checkNotNull(size)
        layout(current.width, current.height) {}
    }
}

@Composable
private fun RowScope.Metric(label: String, value: State<String?>) {
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Reading(value, MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
    }
}

private fun dialTarget(state: RuntimeState, input: MotionQueue.Input?): Float? =
    if (state.phase == RuntimePhase.RUNNING && state.routeId == null && input != null &&
        input.generation == ScenarioRuntime.controller.startGeneration) input.bearing.toFloat()
    else state.sample?.bearing

@Composable
private fun HeadingDial(bearing: State<String?>, startedAt: Long?) {
    val colors = MaterialTheme.colorScheme
    val owner = LocalLifecycleOwner.current
    val available by remember(bearing) { derivedStateOf(structuralEqualityPolicy()) { bearing.value != null } }
    val angle = remember(startedAt, available) { mutableFloatStateOf(ScenarioRuntime.state.value.sample?.bearing ?: 0f) }
    if (available) LaunchedEffect(owner, angle) {
        val runtime = ScenarioRuntime
        val targets = combine(runtime.state, runtime.motionPreview, ::dialTarget)
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                // Sleep when settled. During a turn, sample only the latest input once per frame.
                targets.first { it != null && it != angle.floatValue }
                var previous = 0L
                while (true) {
                    val now = withFrameNanos { it }
                    val state = runtime.state.value
                    val goal = dialTarget(state, runtime.motionPreview.value) ?: break
                    val elapsedMs = if (previous == 0L) 16f else (now - previous) / 1_000_000f
                    angle.floatValue = advanceHeading(angle.floatValue, goal, elapsedMs, manual = state.routeId == null)
                    if (angle.floatValue == goal) break
                    previous = now
                }
            }
        }
    }
    Box(Modifier.size(92.dp).background(colors.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            repeat(36) { tick ->
                rotate(tick * 10f) {
                    val major = tick % 9 == 0
                    drawLine(if (major) colors.primary else colors.outline, Offset(center.x, 3.dp.toPx()),
                        Offset(center.x, (if (major) 11 else 7).dp.toPx()), if (major) 2.dp.toPx() else 1.dp.toPx())
                }
            }
        }
        // Rotate the recorded pointer independently of the static scale and dashboard.
        if (available) {
            Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = angle.floatValue }) {
                val tip = Offset(center.x, 13.dp.toPx())
                drawLine(colors.primary, center, tip, 3.dp.toPx())
                drawLine(colors.primary, tip, tip + Offset(-6.dp.toPx(), 10.dp.toPx()), 3.dp.toPx())
                drawLine(colors.primary, tip, tip + Offset(6.dp.toPx(), 10.dp.toPx()), 3.dp.toPx())
                drawCircle(colors.primary, 5.dp.toPx())
            }
        } else Icon(painterResource(R.drawable.ic_home_locate), null, tint = colors.outline)
    }
}
