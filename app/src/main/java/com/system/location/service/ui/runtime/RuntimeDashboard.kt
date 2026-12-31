package com.system.location.service.ui.runtime

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.system.location.service.R
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.location.LocationSample
import com.system.location.service.core.runtime.RuntimePhase
import com.system.location.service.core.runtime.RuntimeState
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.ui.displayLabel

internal enum class Signal { ACTIVE, WAITING, FAILED, IDLE, CONFIGURED }

@Composable
internal fun RuntimeDeviceIndicators(backend: BackendType, env: RuntimeEnvironment) {
    val checks = buildList {
        if (backend == BackendType.MOCK_PROVIDER) {
            add("模拟应用" to env.mockAllowed)
        } else {
            add("Root 环境" to env.rootPresent)
            add("Xposed" to env.moduleConnected)
        }
        add("精确权限" to env.preciseLocation)
        add("系统定位" to env.locationEnabled)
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
                                if (ready) "正常" else "需要处理", Modifier.size(24.dp)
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
        Signal.CONFIGURED -> if (dark) Color(0xFF89C5FF) else Color(0xFF165FA7)
    }
    Box(Modifier.size(8.dp).background(tint, CircleShape))
}

@Composable
internal fun RuntimeStatusCard(state: RuntimeState, onPauseResume: () -> Unit, onStop: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val sample = state.sample.takeIf { state.isActive }
    val paused = state.phase == RuntimePhase.PAUSED
    PortalCard(Modifier.testTag("dashboard-motion"), contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusDot(when (state.phase) {
                RuntimePhase.RUNNING, RuntimePhase.HOLDING -> Signal.ACTIVE
                RuntimePhase.ERROR -> Signal.FAILED
                RuntimePhase.IDLE, RuntimePhase.STOPPED -> Signal.IDLE
                else -> Signal.WAITING
            })
            Text(state.displayLabel(), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(state.backend.displayLabel(), Modifier.background(colors.primaryContainer, CircleShape)
                .padding(horizontal = 12.dp, vertical = 3.dp), color = colors.onPrimaryContainer,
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
                        Metric("速度", sample?.let { "%.1f km/h".format(it.speed * 3.6) })
                        Metric("方向", sample?.let { "%.1f°".format(it.bearing) })
                    }
                    Row {
                        Metric("海拔", sample?.let { "%.1f m".format(it.altitude) })
                        Metric("精度", sample?.let { "±%.1f m".format(it.accuracy) })
                    }
                }
            }
            if (stack) metrics() else Row(verticalAlignment = Alignment.CenterVertically) {
                HeadingDial(sample?.bearing)
                Spacer(Modifier.width(16.dp))
                metrics()
            }
        }
        Row(Modifier.fillMaxWidth().background(colors.primary.copy(alpha = .09f), MaterialTheme.shapes.small).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(R.drawable.ic_home_coordinates), "模拟位置", Modifier.size(18.dp), tint = colors.primary)
            Text(sample?.coordinates() ?: "等待位置样本", style = MaterialTheme.typography.bodyMedium)
        }
        if (state.routeId != null && state.isActive) {
            val progress = state.progress.toFloat().coerceIn(0f, 1f)
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("路线进度", style = MaterialTheme.typography.labelMedium)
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
                    Text(if (paused) "继续" else "暂停")
                }
                OutlinedButton(onStop, Modifier.weight(1f), enabled = state.phase != RuntimePhase.STOPPING) {
                    Icon(painterResource(R.drawable.baseline_stop_24), null, Modifier.size(18.dp))
                    Text("停止")
                }
            }
        }
    }
}

private fun LocationSample.coordinates() = "%.6f, %.6f".format(java.util.Locale.ROOT, latitude, longitude)

@Composable
private fun RowScope.Metric(label: String, value: String?) {
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value ?: "—", style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
    }
}

@Composable
private fun HeadingDial(bearing: Float?) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.size(92.dp).background(colors.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            repeat(36) { tick ->
                rotate(tick * 10f) {
                    val major = tick % 9 == 0
                    drawLine(if (major) colors.primary else colors.outline, Offset(center.x, 3.dp.toPx()),
                        Offset(center.x, (if (major) 11 else 7).dp.toPx()), if (major) 2.dp.toPx() else 1.dp.toPx())
                }
            }
            if (bearing != null) rotate(bearing) {
                val tip = Offset(center.x, 13.dp.toPx())
                drawLine(colors.primary, center, tip, 3.dp.toPx())
                for (sign in listOf(-1, 1)) drawLine(colors.primary, tip, tip + Offset(sign * 6.dp.toPx(), 10.dp.toPx()), 3.dp.toPx())
                drawCircle(colors.primary, 5.dp.toPx())
            }
        }
        if (bearing == null) Icon(painterResource(R.drawable.ic_home_locate), null, tint = colors.outline)
    }
}
