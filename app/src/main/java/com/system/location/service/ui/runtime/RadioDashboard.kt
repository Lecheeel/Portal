package com.system.location.service.ui.runtime

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.core.environment.EnvironmentProfileCodec
import com.system.location.service.R
import com.system.location.service.data.persistence.StepSimulationPreferences
import com.system.location.service.ext.cellMode
import com.system.location.service.ext.environmentApCount
import com.system.location.service.ext.wifiFingerprintEnabled
import com.system.location.service.ui.environment.cellModeLabel
import com.system.location.service.environment.NearbyCellsController
import com.system.location.service.ext.environmentReplayJson
import com.system.location.service.ext.environmentSourceMode
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.ui.preferenceRevision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun RadioDashboard() {
    val context = LocalContext.current
    val revision = preferenceRevision()
    val steps = remember(revision) { StepSimulationPreferences.read(context.sharedPrefs.all) }
    val replay by produceState<Result<RadioCounts>?>(null, revision) {
        value = null
        if (context.environmentSourceMode == "REPLAY") value = withContext(Dispatchers.Default) {
            runCatching {
                val profile = EnvironmentProfileCodec.decode(context.environmentReplayJson)
                RadioCounts(profile.cells.size + profile.cdmaCells.size, profile.wifi.size, profile.ble.size)
            }
        }
    }
    val counts = replay?.getOrNull()
    val satellite = if (context.sharedPrefs.getBoolean("gnssReplayOnStart", false))
        context.sharedPrefs.getString("gnssSimulationMode", "OFF") else "OFF"
    val cadence = when {
        !steps.enabled -> "未开启"
        steps.automatic -> "随速度调整"
        else -> "${steps.manualStepsPerMinute} 步/分钟"
    }
    val source = when (context.environmentSourceMode) {
        "REPLAY" -> when {
            replay == null -> "读取中…"
            counts == null -> "回放不可用"
            else -> "回放"
        }
        "PROCEDURAL" -> "自动生成"
        else -> "自动"
    }
    val satelliteMode = when (satellite) {
        "OFF" -> "未开启"
        "REPLAY" -> "回放"
        else -> "生成"
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 270.dp * LocalDensity.current.fontScale) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Reading(R.drawable.rocker_walk, "步频", cadence)
                    Reading(R.drawable.ic_portal_satellite, "卫星", satelliteMode)
                }
            } else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Reading(R.drawable.rocker_walk, "步频", cadence, Modifier.weight(1f))
                VerticalDivider()
                Reading(R.drawable.ic_portal_satellite, "卫星", satelliteMode, Modifier.weight(1f))
            }
        }
        HorizontalDivider()
        SectionHeading(R.drawable.ic_home_layers, "无线环境", source)
        val wifi = if (context.wifiFingerprintEnabled) "开启" else "关闭"
        Column(Modifier.padding(start = 24.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Detail("基站模式", cellModeLabel(context.cellMode))
            Detail("Wi-Fi 指纹", wifi)
            if (counts != null) {
                Detail("回放记录", "基站 ${counts.cells}  ·  Wi-Fi ${counts.wifi}  ·  BLE ${counts.ble}")
            } else if (context.environmentSourceMode != "REPLAY") {
                Detail("每格 Wi-Fi 热点", "${context.environmentApCount} 个")
            }
        }
    }
}

@Composable
internal fun StationDashboard() {
    val cells by NearbyCellsController.state.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider()
        NearbyStations(cells)
    }
}

@Composable
private fun Reading(icon: Int, label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(painterResource(icon), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(value, Modifier.padding(start = 24.dp), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1.5f), textAlign = androidx.compose.ui.text.style.TextAlign.End,
            style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SectionHeading(icon: Int, label: String, value: String?) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(painterResource(icon), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (value != null) Text(value, Modifier.weight(1.4f), textAlign = androidx.compose.ui.text.style.TextAlign.End,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun NearbyStations(state: NearbyCellsController.UiState) {
    val stations = state.applied?.cells.orEmpty()
    val status = when {
        state.mode == NearbyCellsController.Mode.DISABLED -> "未启用"
        stations.isNotEmpty() -> "已应用（${stations.size} 个）"
        state.delivery == NearbyCellsController.Delivery.CELL_MODE_DISABLED -> "制式不支持"
        state.delivery == NearbyCellsController.Delivery.FAILED -> "应用失败"
        state.delivery == NearbyCellsController.Delivery.WAITING -> "等待确认"
        state.loading -> "查询中…"
        state.target == null -> null
        state.choices.isEmpty() -> if (state.issue == null) "未找到基站" else "查询失败"
        else -> "候选（${state.choices.size} 个）"
    }
    SectionHeading(R.drawable.rocker_cell_tower, "目标基站", status)
    if (status == null) Text("在地图上选择目标位置后查看目标基站", Modifier.padding(start = 24.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val serving = stations.firstOrNull() ?: return
    val operator = serving.operatorName ?: serving.operatorNumeric ?: "${serving.mcc}/${serving.mnc}"
    val source = if (state.choices.any { it.id == state.selected && it.modeled }) " · 模拟补充" else ""
    Text("$operator · ${serving.type}$source", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    var expanded by remember(stations) { mutableStateOf(false) }
    stations.take(if (expanded) stations.size else 3).forEach { tower ->
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (tower.registered) "主基站" else "邻区", Modifier.weight(1f),
                color = if (tower.registered) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium)
            Text("ID ${tower.cellId}", Modifier.weight(2f), style = MaterialTheme.typography.bodySmall)
            Text("TAC ${tower.areaCode}", Modifier.weight(1.5f), style = MaterialTheme.typography.bodySmall)
        }
    }
    if (stations.size > 3) TextButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "收起" else "查看全部 ${stations.size} 个基站")
        Icon(painterResource(if (expanded) R.drawable.baseline_keyboard_arrow_up_24
            else R.drawable.baseline_keyboard_arrow_down_24), null, Modifier.size(20.dp))
    }
}

private data class RadioCounts(val cells: Int, val wifi: Int, val ble: Int)
