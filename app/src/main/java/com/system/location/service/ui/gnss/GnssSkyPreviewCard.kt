package com.system.location.service.ui.gnss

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.HorizontalDivider
import com.system.location.service.ui.viewmodel.GnssSkyPreviewViewModel

@Composable
internal fun GnssSkyPreviewCard(model: GnssSkyPreviewViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val frame = state.frame ?: return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Text("卫星分布（预测）", style = MaterialTheme.typography.titleSmall)
        SkyPlot(frame)
        Text(frame.satellites.groupingBy { it.constellation }.eachCount().entries
            .joinToString("    ") { "${it.key} ${it.value}" }.ifEmpty { "当前无可见卫星" },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                Text("● 在用 $used", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Text("○ 未参与定位 ${points.size - used}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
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
