package com.system.location.service.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.R
import com.system.location.service.core.backend.BackendType
import com.system.location.service.ui.displayLabel
import com.system.location.service.maps.MapProvider
import com.system.location.service.maps.usesCustomKey
import com.system.location.service.core.runtime.RouteEndPosition
import com.system.location.service.designsystem.components.PortalActionRow
import com.system.location.service.designsystem.components.PortalSettingGroup
import com.system.location.service.designsystem.components.PortalSwitchRow
import com.system.location.service.ext.accuracy
import com.system.location.service.ext.altitude
import com.system.location.service.ext.batterySimulationEnabled
import com.system.location.service.ext.batterySimulationLevel
import com.system.location.service.ext.batteryTargetPackages
import com.system.location.service.ext.antiDetectEnabled
import com.system.location.service.ext.carrierIdentityEnabled
import com.system.location.service.ext.debug
import com.system.location.service.ext.disableFusedProvider
import com.system.location.service.ext.disableGetCurrentLocation
import com.system.location.service.ext.disableRegisterLocationListener
import com.system.location.service.ext.experimentalClearMockFlag
import com.system.location.service.ext.gmsMockEnabled
import com.system.location.service.ext.hideMock
import com.system.location.service.ext.loopBroadcastlocation
import com.system.location.service.ext.minSatelliteCount
import com.system.location.service.ext.mockWifiEnabled
import com.system.location.service.ext.needDowngradeToCdma
import com.system.location.service.ext.physicalNoise
import com.system.location.service.ext.platformFusedEnabled
import com.system.location.service.ext.reportDuration
import com.system.location.service.ext.routeEndPosition
import com.system.location.service.ext.routingJson
import com.system.location.service.ext.sensorTargetPackages
import com.system.location.service.ext.simReady
import com.system.location.service.ext.smoothRouteMotion
import com.system.location.service.ext.speed
import com.system.location.service.ext.stackTraceCleanEnabled
import com.system.location.service.ext.startupBurstEnabled
import com.system.location.service.maps.mapProvider
import com.system.location.service.privacy.SdkPrivacy
import com.system.location.service.runtime.ScenarioRuntime
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.ui.gnss.GnssCaptureStatus
import com.system.location.service.ui.gnss.GnssPolicyControls
import com.system.location.service.ui.mock.RockerOpacitySetting
import com.system.location.service.ui.preferenceRevision
import com.system.location.service.ui.viewmodel.GnssCaptureViewModel
import com.system.location.service.update.UpdateChannel
import com.system.location.service.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val NEXT_SCENE = "下次启动场景生效"
private const val APPLY_WHILE_RUNNING = "运行中尝试立即应用"

internal fun routeEndPositionLabel(value: RouteEndPosition) = when (value) {
    RouteEndPosition.START -> "起点"
    RouteEndPosition.END -> "终点"
    RouteEndPosition.REAL_LOCATION -> "真实定位"
}

private data class SettingsValues(
    val altitude: Double,
    val accuracy: Float,
    val reportDuration: Int,
    val speed: Double,
    val minSatelliteCount: Int,
    val mapProviderLabel: String,
    val updateChannelLabel: String,
    val smoothRouteMotion: Boolean,
    val routeEndPosition: RouteEndPosition,
    val physicalNoise: Boolean,
    val gmsMockEnabled: Boolean,
    val platformFusedEnabled: Boolean,
    val startupBurstEnabled: Boolean,
    val experimentalClearMockFlag: Boolean,
    val simReady: Boolean,
    val debug: Boolean,
    val disableGetCurrentLocation: Boolean,
    val disableRegisterLocationListener: Boolean,
    val disableFusedProvider: Boolean,
    val needDowngradeToCdma: Boolean,
    val hideMock: Boolean,
    val carrierIdentityEnabled: Boolean,
    val antiDetectEnabled: Boolean,
    val stackTraceCleanEnabled: Boolean,
    val mockWifiEnabled: Boolean,
    val loopBroadcastlocation: Boolean,
    val crashReporting: Boolean,
    val crashReportingEnabled: Boolean,
    val crashReportingPendingRestart: Boolean,
    val batterySimulationEnabled: Boolean,
    val batterySimulationLevel: Int,
    val batteryTargets: Set<String>,
)

@Composable
internal fun SettingsScreen(
    onOpenTools: (Int) -> Unit,
    onMode: () -> Unit,
    category: SettingsCategory?,
    onCategory: (SettingsCategory) -> Unit,
    captureModel: GnssCaptureViewModel,
    revision: Int,
    onMapProvider: () -> Unit,
    onMapKeys: () -> Unit,
    onCarrierIdentity: () -> Unit,
    onEditAltitude: () -> Unit,
    onEditAccuracy: () -> Unit,
    onEditReportInterval: () -> Unit,
    onEditSpeed: () -> Unit,
    onEditSatelliteCount: () -> Unit,
    onEditBatteryLevel: () -> Unit,
    onBatteryTargets: () -> Unit,
    onRequestBatteryScope: () -> Unit,
    onRequestSensorScope: () -> Unit,
    onRouteEndPosition: () -> Unit,
    onAppRouting: () -> Unit,
    onPolicy: (Set<com.system.location.service.core.routing.RouteContent>, Boolean, Set<String>) -> Unit,
    onSensorTargets: () -> Unit,
    onEditSensorPackages: () -> Unit,
    onAppPoint: () -> Unit,
    onBackgroundGuidance: () -> Unit,
    onCrashReporting: (Boolean) -> Unit,
    onUpdateChannel: () -> Unit,
    onCheckUpdate: () -> Unit,
    onExportDiagnostics: () -> Unit,
    onOpenProbe: () -> Unit,
    onConfigChanged: () -> Unit,
    onRestartRequired: () -> Unit,
    refresh: () -> Unit,
) {
    if (category == SettingsCategory.THEME) {
        AppearanceScreen()
        return
    }
    if (category == SettingsCategory.TOOLS) {
        com.system.location.service.ui.runtime.RuntimeToolsSettings(onExportDiagnostics, onOpenProbe)
        return
    }
    val context = LocalContext.current
    // Lazy item lambdas are memoized. Capture immutable values that change with the
    // revision, rather than reading non-observable preferences inside skipped items.
    val preferencesRevision = preferenceRevision()
    val values = remember(context, revision, preferencesRevision) {
        SettingsValues(
            altitude = context.altitude,
            accuracy = context.accuracy,
            reportDuration = context.reportDuration,
            speed = context.speed,
            minSatelliteCount = context.minSatelliteCount,
            mapProviderLabel = context.getString(context.mapProvider.labelRes),
            updateChannelLabel = if (UpdateChecker.currentChannel() == UpdateChannel.BETA) "Beta" else "正式版",
            smoothRouteMotion = context.smoothRouteMotion,
            routeEndPosition = context.routeEndPosition,
            physicalNoise = context.physicalNoise,
            gmsMockEnabled = context.gmsMockEnabled,
            platformFusedEnabled = context.platformFusedEnabled,
            startupBurstEnabled = context.startupBurstEnabled,
            experimentalClearMockFlag = context.experimentalClearMockFlag,
            simReady = context.simReady,
            debug = context.debug,
            disableGetCurrentLocation = context.disableGetCurrentLocation,
            disableRegisterLocationListener = context.disableRegisterLocationListener,
            disableFusedProvider = context.disableFusedProvider,
            needDowngradeToCdma = context.needDowngradeToCdma,
            hideMock = context.hideMock,
            carrierIdentityEnabled = context.carrierIdentityEnabled,
            antiDetectEnabled = context.antiDetectEnabled,
            stackTraceCleanEnabled = context.stackTraceCleanEnabled,
            mockWifiEnabled = context.mockWifiEnabled,
            loopBroadcastlocation = context.loopBroadcastlocation,
            crashReporting = SdkPrivacy.crashReportingRequested,
            crashReportingEnabled = SdkPrivacy.crashReportingEnabled,
            crashReportingPendingRestart = SdkPrivacy.crashReportingPendingRestart,
            batterySimulationEnabled = context.batterySimulationEnabled,
            batterySimulationLevel = context.batterySimulationLevel,
            batteryTargets = context.batteryTargetPackages,
        )
    }
    val runtime by ScenarioRuntime.state.collectAsStateWithLifecycle()
    val backend = runtime.backend
    val sensorTargets = remember(context, revision, preferencesRevision) { context.sensorTargetPackages }
    val routingSummary by produceState("正在读取应用规则" to "正在读取应用规则", preferencesRevision, category) {
        if (category == SettingsCategory.APPS) value = withContext(Dispatchers.IO) {
            runCatching { readRoutingSettings(context.routingJson) }.fold(
                onSuccess = { rules ->
                    "已排除 ${rules.deniedPackages.size} 个应用" to
                        "已固定 ${rules.routes.count { it.point != null }} 个应用"
                },
                onFailure = { "无法读取已有规则" to "无法读取已有规则" },
            )
        }
    }
    val hooksEnabled = backend != BackendType.MOCK_PROVIDER
    fun hookAction(block: (Boolean) -> Unit): ((Boolean) -> Unit)? = if (hooksEnabled) {
        { checked -> block(checked); refresh(); onConfigChanged() }
    } else null

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(20.dp, 16.dp, 20.dp, 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (category == null) {
                    item(key = "mode") {
                        PortalSettingGroup("运行模式", 1) { _, row ->
                            PortalActionRow("选择运行模式", backend.displayLabel(), onMode, modifier = row,
                                enabled = !runtime.isActive,
                                status = if (runtime.isActive) "停止模拟后可切换" else null)
                        }
                    }
                    item(key = "directory") {
                        SettingsDirectory(onCategory = onCategory, hooksEnabled = hooksEnabled,
                            mapProvider = values.mapProviderLabel, updateChannel = values.updateChannelLabel)
                    }
                }
                if (category == SettingsCategory.LOCATION) {
                    item(key = "maps") {
                        PortalSettingGroup("地图服务", 2) { index, rowModifier ->
                            if (index == 0) PortalActionRow("地图提供方", values.mapProviderLabel, onMapProvider, modifier = rowModifier, status = "切换后重建地图")
                            else PortalActionRow("地图 Key", runCatching {
                                val amap = if (MapProvider.AMAP.usesCustomKey(context)) com.system.location.service.maps.AMapKeySettings.customKey(context) else null
                                val tencent = if (MapProvider.TENCENT.usesCustomKey(context)) com.system.location.service.maps.TencentKeySettings.customKey(context) else null
                                when {
                                    amap != null && tencent != null -> "高德、腾讯均使用自定义 Key"
                                    amap != null -> "高德使用自定义 Key"
                                    tencent != null -> "腾讯使用自定义 Key"
                                    else -> "使用内置 Key"
                                }
                            }.getOrElse { "Key 读取失败" }, onMapKeys, modifier = rowModifier)
                        }
                    }
                    item(key = "location") {
                        val parameters = listOf(
                            Triple("定位海拔", "%.2f 米".format(values.altitude), onEditAltitude),
                            Triple("定位精度", "%.2f 米".format(values.accuracy), onEditAccuracy),
                            Triple("位置上报间隔", "${values.reportDuration} ms", onEditReportInterval),
                        )
                        Column {
                            PortalSettingGroup("定位参数", parameters.size) { index, rowModifier ->
                                val (title, value, edit) = parameters[index]
                                PortalActionRow(title, value, edit, modifier = rowModifier, status = NEXT_SCENE)
                            }
                        }
                    }
                }
                if (category == SettingsCategory.MOTION) {
                    item(key = "motion") {
                        PortalSettingGroup("运动与摇杆", 5) { index, rowModifier ->
                            when (index) {
                                0 -> PortalActionRow("摇杆速度", "%.2f 米/秒".format(values.speed), onEditSpeed, status = "保存后立即更新",
                                    modifier = rowModifier,
                                )
                                1 -> PortalSwitchRow(
                                    title = "路线平滑运动",
                                    status = NEXT_SCENE,
                                    subtitle = "弯道减速、平滑加减速。",
                                    checked = values.smoothRouteMotion,
                                    onCheckedChange = { context.smoothRouteMotion = it; refresh() },
                                    modifier = rowModifier,
                                )
                                2 -> PortalActionRow(
                                    title = "路线结束后停留位置",
                                    status = routeEndPositionLabel(values.routeEndPosition),
                                    onClick = onRouteEndPosition,
                                    modifier = rowModifier,
                                )
                                3 -> PortalSwitchRow(
                                    title = "物理漂移噪声",
                                    status = APPLY_WHILE_RUNNING,
                                    subtitle = "仅 System：为位置、海拔和精度添加有界微漂移。",
                                    checked = values.physicalNoise,
                                    onCheckedChange = hookAction { context.physicalNoise = it },
                                    modifier = rowModifier,
                                )
                                4 -> RockerOpacitySetting(rowModifier)
                            }
                        }
                    }
                    item(key = "step-simulation") {
                        StepSimulationControls(preferencesRevision, onConfigChanged, hooksEnabled)
                    }
                }
                if (category == SettingsCategory.ADVANCED) {
                    item(key = "channels") {
                        PortalSettingGroup("定位通道与实验", 4) { index, rowModifier ->
                            when (index) {
                                0 -> PortalSwitchRow(
                                    title = "Google 融合定位",
                                    status = NEXT_SCENE,
                                    subtitle = "需 Google Play 服务；失败时继续使用 GPS/Network。",
                                    checked = values.gmsMockEnabled,
                                    onCheckedChange = { context.gmsMockEnabled = it; onRestartRequired(); refresh() },
                                    modifier = rowModifier,
                                )
                                1 -> PortalSwitchRow(
                                    title = "系统 Fused 通道",
                                    status = NEXT_SCENE,
                                    subtitle = "额外注册系统 fused 模拟 Provider。",
                                    checked = values.platformFusedEnabled,
                                    onCheckedChange = { context.platformFusedEnabled = it; onRestartRequired(); refresh() },
                                    modifier = rowModifier,
                                )
                                2 -> PortalSwitchRow(
                                    title = "启动突发",
                                    status = NEXT_SCENE,
                                    subtitle = "启动时密集上报定位，适用于当前后端。",
                                    checked = values.startupBurstEnabled,
                                    onCheckedChange = { context.startupBurstEnabled = it; refresh() },
                                    modifier = rowModifier,
                                )
                                3 -> PortalSwitchRow(
                                    title = "提交前反射清除模拟标记",
                                    status = NEXT_SCENE,
                                    subtitle = "仅标准 Mock 模式；系统可能重新标记。",
                                    checked = values.experimentalClearMockFlag,
                                    onCheckedChange = { context.experimentalClearMockFlag = it; refresh() },
                                    modifier = rowModifier,
                                )
                            }
                        }
                    }
                }
                if (category == SettingsCategory.APPS) {
                    item(key = "policies") {
                        RoutingPolicies(remember(preferencesRevision) { context.routingJson }, hooksEnabled, onPolicy)
                    }
                    item(key = "app-scope-guidance") {
                        Text(
                            stringResource(R.string.settings_app_scope_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    item(key = "battery") {
                        PortalSettingGroup(stringResource(R.string.settings_battery_group), 4) { index, rowModifier ->
                            when (index) {
                                0 -> PortalSwitchRow(
                                    title = stringResource(R.string.settings_battery_enabled),
                                    subtitle = stringResource(R.string.settings_battery_enabled_summary),
                                    status = APPLY_WHILE_RUNNING,
                                    checked = values.batterySimulationEnabled,
                                    onCheckedChange = if (hooksEnabled) {
                                        { enabled ->
                                            context.batterySimulationEnabled = enabled
                                            refresh()
                                            onConfigChanged()
                                        }
                                    } else null,
                                    modifier = rowModifier,
                                )
                                1 -> PortalActionRow(
                                    title = stringResource(R.string.settings_battery_level),
                                    subtitle = stringResource(
                                        R.string.settings_battery_level_value,
                                        values.batterySimulationLevel,
                                    ),
                                    onClick = onEditBatteryLevel,
                                    enabled = hooksEnabled,
                                    modifier = rowModifier,
                                )
                                2 -> PortalActionRow(
                                    title = stringResource(R.string.settings_battery_targets),
                                    subtitle = stringResource(
                                        R.string.settings_battery_targets_count,
                                        values.batteryTargets.size,
                                    ),
                                    onClick = onBatteryTargets,
                                    enabled = hooksEnabled,
                                    modifier = rowModifier,
                                )
                                3 -> PortalActionRow(
                                    title = stringResource(R.string.settings_battery_scope),
                                    subtitle = stringResource(R.string.settings_battery_scope_summary),
                                    onClick = onRequestBatteryScope,
                                    enabled = hooksEnabled && values.batteryTargets.isNotEmpty(),
                                    modifier = rowModifier,
                                )
                            }
                        }
                    }
                    item(key = "sensors") {
                        SensorSettingsControls(sensorTargets, onSensorTargets, onEditSensorPackages, hooksEnabled)
                    }
                    item(key = "sensor-app-scope") {
                        PortalSettingGroup(stringResource(R.string.settings_sensor_scope_title), 1) { _, rowModifier ->
                            PortalActionRow(
                                title = stringResource(R.string.settings_sensor_scope_action),
                                subtitle = stringResource(R.string.settings_battery_scope_summary),
                                onClick = onRequestSensorScope,
                                enabled = hooksEnabled && sensorTargets.isNotEmpty(),
                                modifier = rowModifier,
                            )
                        }
                    }
                }
                if (category == SettingsCategory.SYSTEM) {
                    item(key = "environment-settings") {
                        val key = com.system.location.service.ui.home.CELL_SUGGESTIONS
                        PortalSwitchRow("启动时查询附近基站", "向 OpenCelliD 查询目标区域，有数据时询问是否使用。",
                            status = if (!context.sharedPrefs.contains(key)) "首次启动时询问" else null,
                            checked = context.sharedPrefs.getBoolean(key, false),
                            onCheckedChange = if (hooksEnabled) { checked ->
                                context.sharedPrefs.edit().putBoolean(key, checked).apply(); refresh()
                            } else null)
                        PortalActionRow("环境与回放", "数据来源、附近基站和无线环境", { onOpenTools(R.id.nav_environment) },
                            enabled = hooksEnabled, status = if (hooksEnabled) null else "需要 System")
                    }
                    item(key = "system-hooks") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("仅 System 模式有效；未运行或应用失败时，下次启动场景生效。", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            PortalSettingGroup("运营商身份", 2) { index, rowModifier ->
                                if (index == 0) {
                                    PortalSwitchRow(
                                        title = "运营商身份",
                                        status = APPLY_WHILE_RUNNING,
                                        subtitle = "默认关闭；开启后默认全局，可切换为分应用。",
                                        checked = values.carrierIdentityEnabled,
                                        onCheckedChange = hookAction { context.carrierIdentityEnabled = it },
                                        modifier = rowModifier,
                                    )
                                } else {
                                    PortalActionRow(
                                        title = "编辑运营商身份",
                                        subtitle = "双卡、国家/运营商、全局与分应用路由",
                                        onClick = onCarrierIdentity, enabled = hooksEnabled,
                                        modifier = rowModifier,
                                    )
                                }
                            }
                            val controls: List<@Composable (Modifier) -> Unit> = listOf(
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = "SIM 就绪",
                                        status = APPLY_WHILE_RUNNING,
                                        subtitle = "关闭时模拟无 SIM / 仅 Wi-Fi。",
                                        checked = values.simReady,
                                        onCheckedChange = hookAction { context.simReady = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = "网络降级为 CDMA",
                                        status = APPLY_WHILE_RUNNING,
                                        checked = values.needDowngradeToCdma,
                                        onCheckedChange = hookAction { context.needDowngradeToCdma = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = "模拟 Wi-Fi 环境",
                                        status = APPLY_WHILE_RUNNING,
                                        subtitle = "向第三方应用提供模拟的扫描结果与连接信息。",
                                        checked = values.mockWifiEnabled,
                                        onCheckedChange = hookAction { context.mockWifiEnabled = it },
                                        modifier = rowModifier,
                                    )
                                },
                            )
                            PortalSettingGroup(stringResource(category.title), controls.size) { index, rowModifier ->
                                controls[index](rowModifier)
                            }
                        }
                    }
                }
                if (category == SettingsCategory.ADVANCED) {
                    item(key = "advanced-hooks") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("仅 System 模式有效；未运行或应用失败时，下次启动场景生效。", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val controls: List<@Composable (Modifier) -> Unit> = listOf(
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = "调试模式",
                                        status = APPLY_WHILE_RUNNING,
                                        checked = values.debug,
                                        onCheckedChange = hookAction { context.debug = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = "允许单次定位请求",
                                        status = APPLY_WHILE_RUNNING,
                                        checked = !values.disableGetCurrentLocation,
                                        onCheckedChange = hookAction { context.disableGetCurrentLocation = !it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = "允许注册位置监听器",
                                        status = APPLY_WHILE_RUNNING,
                                        checked = !values.disableRegisterLocationListener,
                                        onCheckedChange = hookAction { context.disableRegisterLocationListener = !it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = "禁用融合定位",
                                        status = APPLY_WHILE_RUNNING,
                                        checked = values.disableFusedProvider,
                                        onCheckedChange = hookAction { context.disableFusedProvider = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = "隐藏模拟标记",
                                        status = APPLY_WHILE_RUNNING,
                                        subtitle = "开启后不向应用暴露 isMock。",
                                        checked = values.hideMock,
                                        onCheckedChange = hookAction { context.hideMock = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = "增强性反检测（原生路径改写）",
                                        status = "需重启目标应用",
                                        subtitle = "仅在已选择的应用进程内改写 /proc、su 等敏感路径，需重启目标应用。",
                                        checked = values.antiDetectEnabled,
                                        onCheckedChange = hookAction { context.antiDetectEnabled = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = "堆栈清洗（实验性）",
                                        status = APPLY_WHILE_RUNNING,
                                        subtitle = "从 getStackTrace 中剔除本模块与框架帧。",
                                        checked = values.stackTraceCleanEnabled,
                                        onCheckedChange = hookAction { context.stackTraceCleanEnabled = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = "按设定间隔广播",
                                        status = APPLY_WHILE_RUNNING,
                                        subtitle = "仅 System：开启时采用设定间隔，关闭时广播间隔至少为 500 ms。",
                                        checked = values.loopBroadcastlocation,
                                        onCheckedChange = hookAction { context.loopBroadcastlocation = it },
                                        modifier = rowModifier,
                                    )
                                },
                            )
                            PortalSettingGroup(stringResource(category.title), controls.size) { index, rowModifier ->
                                controls[index](rowModifier)
                            }
                        }
                    }
                }
                if (category == SettingsCategory.GNSS) {
                    item(key = "satellite-settings") {
                        PortalActionRow("卫星观测与回放", "查看设备观测和卫星回放选项", { onOpenTools(R.id.nav_satellite_settings) })
                    }
                    item(key = "gnss-policy") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("仅 System 模式有效；未运行或应用失败时，下次启动场景生效。", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            GnssPolicyControls(enabled = hooksEnabled, onChanged = { refresh(); onConfigChanged() })
                            PortalSettingGroup("卫星数量", 1) { _, rowModifier ->
                                PortalActionRow(
                                    title = "最少卫星数",
                                    status = APPLY_WHILE_RUNNING,
                                    subtitle = if (values.minSatelliteCount == 0) "自动数量：按所选模式和目标天空生成"
                                        else "可见卫星下限 ${values.minSatelliteCount} 颗；按所选数量策略处理不足",
                                    onClick = onEditSatelliteCount,
                                    enabled = hooksEnabled,
                                    modifier = rowModifier,
                                )
                            }
                            GnssCaptureStatus(captureModel, values.minSatelliteCount)
                        }
                    }
                }
                if (category == SettingsCategory.APPS) {
                    item(key = "apps") {
                        PortalSettingGroup("全局排除与固定点", 2) { index, rowModifier ->
                            when (index) {
                                0 -> PortalActionRow("全局排除", "${routingSummary.first}\n仅 System：选择不接收模拟定位的应用。", onAppRouting, enabled = hooksEnabled, status = APPLY_WHILE_RUNNING,
                                    modifier = rowModifier,
                                )
                                1 -> PortalActionRow("分应用固定点", "${routingSummary.second}\n仅 System：为选定应用指定已保存位置。", onAppPoint, enabled = hooksEnabled, status = APPLY_WHILE_RUNNING,
                                    modifier = rowModifier,
                                )
                            }
                        }
                    }
                }
                if (category == SettingsCategory.PRIVACY) {
                    item(key = "privacy") {
                        PortalSettingGroup("后台与隐私", 2) { index, rowModifier ->
                            when (index) {
                                0 -> PortalSwitchRow(
                                    title = "发送崩溃报告",
                                    status = when {
                                        values.crashReportingPendingRestart -> "等待重启 Portal 后开启"
                                        values.crashReportingEnabled -> "已开启"
                                        values.crashReporting -> "已保存开启选择"
                                        else -> "已关闭"
                                    },
                                    subtitle = "默认关闭；通过 Bugly 发送崩溃堆栈。关闭后重新开启需重启，不撤回已发送或待上传的报告。",
                                    checked = values.crashReporting,
                                    onCheckedChange = onCrashReporting,
                                    modifier = rowModifier,
                                )
                                1 -> PortalActionRow("后台运行", "权限与电池优化检查", onBackgroundGuidance,
                                    modifier = rowModifier,
                                )
                            }
                        }
                    }
                }
                if (category == SettingsCategory.UPDATES) {
                    item(key = "appearance") {
                        PortalSettingGroup("外观", 1) { _, rowModifier ->
                            LauncherIconSetting(rowModifier)
                        }
                    }
                    item(key = "updates") {
                        PortalSettingGroup("版本更新 · ${UpdateChecker.parseLocalVersion().versionName}", 2) { index, rowModifier ->
                            when (index) {
                                0 -> PortalActionRow("检查更新", onClick = onCheckUpdate,
                                    modifier = rowModifier,
                                )
                                1 -> PortalActionRow("更新通道", values.updateChannelLabel, onUpdateChannel, status = "立即用于后续更新检查",
                                    modifier = rowModifier,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
