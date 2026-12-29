package com.system.location.service.ui.gnss

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.system.location.service.core.gnss.ReceiverGnssFrame
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.core.gnss.GnssOrbitSourceKind
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.designsystem.components.PortalSectionTitle
import com.system.location.service.designsystem.theme.PortalSpacing
import com.system.location.service.ui.viewmodel.GnssSkyPreviewViewModel
import java.text.DateFormat
import java.util.Date

@Composable
internal fun GnssSkyPreviewCard(model: GnssSkyPreviewViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val synchronization by model.navigationSync.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    var details by remember { mutableStateOf(false) }
    PortalCard(contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(PortalSpacing.sm)) {
            PortalSectionTitle("模拟目标天空")
            Text(state.message, style = MaterialTheme.typography.bodySmall)
            state.resourceWarning?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (synchronization.refreshing) Text("正在更新导航资源，当前天空继续使用已接受来源",
                style = MaterialTheme.typography.bodySmall)
            synchronization.problem?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            state.frame?.let { frame ->
                SkyPlot(frame)
                val sources = frame.orbitProvenance.values.groupingBy { it.kind }.eachCount()
                Text(sources.entries.joinToString(" · ") { (kind, count) -> "${kind.label()} $count" }
                    .ifEmpty { "暂无轨道输出" }, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { details = !details }) { Text(if (details) "收起来源与诊断" else "查看来源与诊断") }
                if (!details) return@let
                Text(String.format(locale, "目标：%.5f, %.5f · 高程 %.1f m",
                    frame.observer.latitude, frame.observer.longitude, frame.altitudeMeters),
                    style = MaterialTheme.typography.bodyMedium)
                Text("目标时间：${DateFormat.getDateTimeInstance().format(Date(frame.generatedAtMillis))}",
                    style = MaterialTheme.typography.bodySmall)
                val minimum = frame.requestedMinimumSatellites
                Text(if (minimum == 0) "数量：自动"
                    else "可见下限 $minimum：${if (frame.satellites.size >= minimum) "已达标" else "未达标"}",
                    style = MaterialTheme.typography.bodySmall)
                Text(frame.satellites.groupingBy { it.constellation }.eachCount().entries
                    .joinToString(" · ") { "${it.key} ${it.value}" }.ifEmpty { "当前目标无可见卫星" },
                    style = MaterialTheme.typography.bodySmall)
                Text(frame.geometry.dop?.let {
                    String.format(locale, "HDOP %.2f · VDOP %.2f · PDOP %.2f", it.hdop, it.vdop, it.pdop)
                } ?: "DOP：无有效定位解（${frame.geometry.reason ?: "观测不足"}）",
                    style = MaterialTheme.typography.bodySmall)
                Column(verticalArrangement = Arrangement.spacedBy(PortalSpacing.sm)) {
                    synchronization.acceptedAtMillis?.let { acceptedAt ->
                        Text("最近缓存更新：${DateFormat.getDateTimeInstance().format(Date(acceptedAt))}\n${synchronization.sourceUrl.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    // Resource-level provenance, not hundreds of duplicate per-spacecraft lines.
                    frame.orbitProvenance.values.distinct().forEach { source ->
                        Text("${source.kind.label()} · ${source.resourceId}\n${source.source}\n参考时刻：${DateFormat.getDateTimeInstance().format(Date(source.referenceEpochMillis))}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    val diagnostics = frame.diagnostics.distinct()
                    diagnostics.take(30).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (diagnostics.size > 30) Text("另有 ${diagnostics.size - 30} 条逐星诊断未展开",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun SkyPlot(frame: ReceiverGnssFrame) {
    val colors = MaterialTheme.colorScheme
    val points = remember(frame.satellites) { frame.satellites.sortedBy { it.usedInFix } }
    val used = points.count { it.usedInFix }
    BoxWithConstraints(Modifier.fillMaxWidth().testTag("dashboard-sky")) {
        val compact = maxWidth < 264.dp * LocalDensity.current.fontScale
        val plot: @Composable () -> Unit = {
            Box(Modifier.size(128.dp)) {
                Text("N", Modifier.align(Alignment.TopCenter), style = MaterialTheme.typography.labelSmall)
                Canvas(Modifier.fillMaxSize().padding(top = 18.dp)) {
                    // North is up. The horizon is the outer circle; zenith is at the center.
                    val radius = size.minDimension / 2 - 4.dp.toPx()
                    val grid = colors.outline.copy(alpha = .5f)
                    for (ring in 1..3) drawCircle(grid, radius * ring / 3, style = Stroke(1.dp.toPx()))
                    for (axis in listOf(Offset(radius, 0f), Offset(0f, radius))) drawLine(grid, center - axis, center + axis)
                    points.forEach { satellite ->
                        val angle = Math.toRadians(satellite.azimuthDeg.toDouble())
                        val distance = radius * (1 - satellite.elevationDeg.coerceIn(0f, 90f) / 90f)
                        val point = center + Offset(sin(angle).toFloat(), -cos(angle).toFloat()) * distance
                        if (satellite.usedInFix) drawCircle(colors.primary, 3.dp.toPx(), point)
                        else drawCircle(colors.onSurfaceVariant, 2.5.dp.toPx(), point, style = Stroke(1.dp.toPx()))
                    }
                }
            }
        }
        val summary: @Composable () -> Unit = {
            Column {
                Text("可见 ${points.size}  ·  跟踪 ${frame.trackedSatelliteCount ?: "未知"}", style = MaterialTheme.typography.titleSmall)
                Text("● 在用 $used", color = colors.primary, style = MaterialTheme.typography.bodyMedium)
                Text("○ 未参与定位 ${points.size - used}", style = MaterialTheme.typography.bodySmall)
                frame.geometry.dop?.let { Text("HDOP %.2f".format(it.hdop), style = MaterialTheme.typography.labelMedium) }
            }
        }
        if (compact) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                plot()
                summary()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                plot()
                summary()
            }
        }
    }
}

private fun GnssOrbitSourceKind.label(): String = when (this) {
    GnssOrbitSourceKind.BROADCAST_EPHEMERIS -> "广播星历"
    GnssOrbitSourceKind.ALMANAC -> "历书"
    GnssOrbitSourceKind.OFFLINE_ORBIT -> "离线轨道"
    GnssOrbitSourceKind.VIRTUAL -> "虚拟卫星"
}
