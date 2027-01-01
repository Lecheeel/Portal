package com.system.location.service.ui.gnss

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.system.location.service.R
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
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
internal fun GnssSkyPreviewCard(model: GnssSkyPreviewViewModel, active: Boolean, system: Boolean) {
    val context = LocalContext.current
    val strings = LocalResources.current
    val predict = active && system
    val frame = if (predict) model.state.collectAsStateWithLifecycle().value.frame else null
    val observation = if (predict) null else observeSatellites(active)
    val points = remember(frame, observation) {
        frame?.satellites?.map { SkyPoint(it.azimuthDeg, it.elevationDeg, it.usedInFix, it.constellation.toString()) }
            ?: observation?.satellites.orEmpty().map {
                SkyPoint(it.azimuth, it.elevation, it.usedInFix, constellationName(context, it.constellationType))
            }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Text(if (predict) strings.getString(R.string.sat_predicted) else strings.getString(R.string.sat_live), style = MaterialTheme.typography.titleSmall)
        SkyPlot(points, if (predict) strings.getString(R.string.sat_tracking, frame?.trackedSatelliteCount ?: strings.getString(R.string.field_unknown)) else null,
            frame?.geometry?.dop?.let { "HDOP %.2f".format(it.hdop) })
        Text(points.groupingBy { it.constellation }.eachCount().entries
            .joinToString("    ") { "${it.key} ${it.value}" }.ifEmpty {
                observation?.message ?: if (frame == null) strings.getString(R.string.sat_prediction_missing) else strings.getString(R.string.sat_not_visible)
            },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private data class SkyPoint(val azimuthDeg: Float, val elevationDeg: Float, val usedInFix: Boolean, val constellation: String)

@Composable
private fun SkyPlot(satellites: List<SkyPoint>, tracking: String?, accuracy: String?) {
    val colors = MaterialTheme.colorScheme
    val strings = LocalResources.current
    val points = remember(satellites) { satellites.sortedBy { it.usedInFix } }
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
                Text(listOfNotNull(strings.getString(R.string.sat_visible, points.size), tracking).joinToString("  ·  "), style = MaterialTheme.typography.titleSmall)
                Text(strings.getString(R.string.sat_fix, used), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                Text(strings.getString(R.string.sat_unused, points.size - used), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                accuracy?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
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
