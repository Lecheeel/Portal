package com.system.location.service.ui.runtime

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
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
    val cells by NearbyCellsController.state.collectAsStateWithLifecycle()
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
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricPair(R.drawable.rocker_walk, "步频", cadence, Modifier.weight(1f))
            MetricPair(R.drawable.ic_portal_satellite, "卫星", when (satellite) {
                "OFF" -> "未开启"
                "REPLAY" -> "回放"
                else -> "生成"
            }, Modifier.weight(1f))
        }
        HorizontalDivider()
        MetricPair(R.drawable.ic_home_layers, "无线环境", source)
        val wifi = if (context.wifiFingerprintEnabled) "开启" else "关闭"
        Text("基站模式：${cellModeLabel(context.cellMode)}    Wi-Fi 指纹：$wifi",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (counts != null) {
            Text("回放记录：基站 ${counts.cells}    Wi-Fi ${counts.wifi}    BLE ${counts.ble}",
                style = MaterialTheme.typography.bodyMedium)
        } else if (context.environmentSourceMode != "REPLAY") {
            Text("每格 Wi-Fi 热点：${context.environmentApCount}", style = MaterialTheme.typography.bodyMedium)
        }
        HorizontalDivider()
        NearbyStations(cells)
    }
}

@Composable
private fun MetricPair(icon: Int, label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(painterResource(icon), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Text(value, Modifier.weight(1.4f), textAlign = androidx.compose.ui.text.style.TextAlign.End,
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
        state.target == null -> "等待目标位置"
        state.choices.isEmpty() -> if (state.issue == null) "未找到基站" else "查询失败"
        else -> "候选（${state.choices.size} 个）"
    }
    MetricPair(R.drawable.rocker_cell_tower, "附近基站", status)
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
