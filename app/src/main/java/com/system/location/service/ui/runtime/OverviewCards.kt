package com.system.location.service.ui.runtime

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.environment.EnvironmentProfileCodec
import com.system.location.service.core.runtime.RuntimeState
import com.system.location.service.data.persistence.StepSimulationPreferences
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.designsystem.components.PortalSectionTitle
import com.system.location.service.environment.NearbyCellsController
import com.system.location.service.ext.environmentReplayJson
import com.system.location.service.ext.environmentSourceMode
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.ui.preferenceRevision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun OverviewCards(state: RuntimeState) {
    val context = LocalContext.current
    val revision = preferenceRevision()
    val steps = remember(revision) { StepSimulationPreferences.read(context.sharedPrefs.all) }
    val cells by NearbyCellsController.state.collectAsStateWithLifecycle()
    val lite = state.backend == BackendType.MOCK_PROVIDER
    val environment by produceState("读取中…", revision, lite) {
        value = if (lite) "需要 Full" else withContext(Dispatchers.Default) {
            when (context.environmentSourceMode) {
                "REPLAY" -> runCatching {
                    val profile = EnvironmentProfileCodec.decode(context.environmentReplayJson)
                    "回放 · 基站 ${profile.cells.size + profile.cdmaCells.size} · Wi-Fi ${profile.wifi.size} · BLE ${profile.ble.size}"
                }.getOrDefault("回放数据不可用")
                "PROCEDURAL" -> "自动生成"
                else -> "自动"
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        state.sample?.takeIf { state.isActive }?.let { sample ->
            PortalCard {
                PortalSectionTitle("模拟位置", "%.6f, %.6f".format(sample.latitude, sample.longitude))
                Text("%.1f km/h · 海拔 %.1f m · 精度 %.1f m · 方向 %.0f°".format(
                    sample.speed * 3.6, sample.altitude, sample.accuracy, sample.bearing))
                if (state.routeId != null) Text("路线进度 %.1f%%".format(100 * state.progress))
            }
        }
        PortalCard {
            PortalSectionTitle("模拟配置", "配置可能在下次启动时生效")
            val cadence = when {
                lite -> "需要 Full"
                !steps.enabled -> "未开启"
                steps.automatic -> "随速度调整"
                else -> "${steps.manualStepsPerMinute} 步/分钟"
            }
            Text("步频 · $cadence")
            Text("环境 · $environment")
            if (!lite) {
                val satellite = if (context.sharedPrefs.getBoolean("gnssReplayOnStart", false))
                    context.sharedPrefs.getString("gnssSimulationMode", "OFF") else "OFF"
                Text("卫星 · " + when (satellite) { "OFF" -> "未开启"; "REPLAY" -> "回放"; else -> "生成" })
                if (cells.mode != NearbyCellsController.Mode.DISABLED) {
                    val delivery = when (cells.delivery) {
                        NearbyCellsController.Delivery.APPLIED -> "已应用"
                        NearbyCellsController.Delivery.FAILED -> "应用失败"
                        NearbyCellsController.Delivery.CELL_MODE_DISABLED -> "当前基站模式不支持"
                        NearbyCellsController.Delivery.WAITING -> "等待确认"
                        NearbyCellsController.Delivery.PREVIEW -> "预览"
                    }
                    Text("附近基站 · ${cells.choices.size} 个 · $delivery", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
