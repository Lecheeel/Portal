package com.system.location.service.ui.runtime

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.environment.EnvironmentProfileCodec
import com.system.location.service.R
import com.system.location.service.data.persistence.StepSimulationPreferences
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.environment.NearbyCellsController
import com.system.location.service.ext.environmentReplayJson
import com.system.location.service.ext.environmentSourceMode
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.ui.preferenceRevision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun OverviewCards(backend: BackendType, device: RuntimeEnvironment?) {
    val context = LocalContext.current
    val revision = preferenceRevision()
    val steps = remember(revision) { StepSimulationPreferences.read(context.sharedPrefs.all) }
    val cells by NearbyCellsController.state.collectAsStateWithLifecycle()
    val lite = backend == BackendType.MOCK_PROVIDER
    val replay by produceState<Result<RadioCounts>?>(null, revision, lite) {
        value = null
        if (!lite && context.environmentSourceMode == "REPLAY") value = withContext(Dispatchers.Default) {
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
    val nearby = cells.mode != NearbyCellsController.Mode.DISABLED
    val delivery = when (cells.delivery) {
        NearbyCellsController.Delivery.APPLIED -> "已应用" to Signal.ACTIVE
        NearbyCellsController.Delivery.FAILED -> "应用失败" to Signal.FAILED
        NearbyCellsController.Delivery.CELL_MODE_DISABLED -> "制式不支持" to Signal.WAITING
        NearbyCellsController.Delivery.WAITING -> "等待确认" to Signal.WAITING
        NearbyCellsController.Delivery.PREVIEW -> "预览" to Signal.CONFIGURED
    }
    PortalCard(contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("模拟配置", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(if (lite) "需要 System" else "蓝点表示已配置", style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(10.dp))
        if (lite) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(painterResource(R.drawable.baseline_lock_24), null, Modifier.size(16.dp))
                Text("步频 · 卫星 · 无线环境 · 附近基站", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = when {
                maxWidth >= 600.dp * LocalDensity.current.fontScale -> 4
                maxWidth >= 264.dp * LocalDensity.current.fontScale -> 2
                else -> 1
            }
            val tiles = listOf(
                Tile(R.drawable.rocker_walk, "步频", cadence, if (steps.enabled) Signal.CONFIGURED else Signal.IDLE),
                Tile(R.drawable.ic_portal_satellite, "卫星", when (satellite) {
                    "OFF" -> "未开启"; "REPLAY" -> "回放"; else -> "生成"
                }, if (satellite == "OFF") Signal.IDLE else Signal.CONFIGURED),
                Tile(R.drawable.ic_home_layers, "无线环境", source,
                    if (replay?.isFailure == true) Signal.FAILED else Signal.CONFIGURED),
                Tile(R.drawable.rocker_cell_tower, "附近基站", if (nearby) "${cells.choices.size} · ${delivery.first}" else "未启用",
                    if (nearby) delivery.second else Signal.IDLE),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tiles.chunked(columns).forEach { group ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        group.forEach { tile ->
                            Column(Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLowest,
                                MaterialTheme.shapes.medium).padding(10.dp).semantics(mergeDescendants = true) {}) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(painterResource(tile.icon), null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text(tile.name, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                                    StatusDot(tile.signal)
                                }
                                Text(tile.value, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }
        }
        if (!lite && counts != null) Text("回放 · 基站 ${counts.cells}  /  Wi-Fi ${counts.wifi}  /  BLE ${counts.ble}",
            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
        HorizontalDivider(Modifier.padding(vertical = 10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Health("定位", device?.locationEnabled, "已关闭")
            Health("精确权限", device?.preciseLocation, "未授权")
            if (lite) Health("模拟应用", device?.mockAllowed, "未设置") else {
                Health("su", device?.rootPresent, "未检测到")
                Health("Xposed", device?.moduleConnected, "未连接")
            }
        }
    }
}

private data class RadioCounts(val cells: Int, val wifi: Int, val ble: Int)
private data class Tile(val icon: Int, val name: String, val value: String, val signal: Signal)

@Composable
private fun Health(label: String, ok: Boolean?, issue: String) {
    Row(Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        StatusDot(when (ok) { true -> Signal.ACTIVE; false -> Signal.FAILED; null -> Signal.IDLE })
        Text("$label ${when (ok) { true -> "✓"; false -> issue; null -> "…" }}", style = MaterialTheme.typography.labelMedium)
    }
}
