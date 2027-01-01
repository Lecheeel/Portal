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
import androidx.compose.ui.platform.LocalResources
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

@androidx.annotation.StringRes
internal fun routeEndPositionLabel(value: RouteEndPosition) = when (value) {
    RouteEndPosition.START -> R.string.end_start
    RouteEndPosition.END -> R.string.end_finish
    RouteEndPosition.REAL_LOCATION -> R.string.end_real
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
    val strings = LocalResources.current
    val nextScene = stringResource(R.string.pref_next)
    val applyWhileRunning = stringResource(R.string.pref_live)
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
            mapProviderLabel = strings.getString(context.mapProvider.labelRes),
            updateChannelLabel = if (UpdateChecker.currentChannel() == UpdateChannel.BETA) "Beta" else strings.getString(R.string.update_channel_stable),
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
    val routingSummary by produceState(strings.getString(R.string.pref_loading_rules) to strings.getString(R.string.pref_loading_rules), preferencesRevision, category) {
        if (category == SettingsCategory.APPS) value = withContext(Dispatchers.IO) {
            runCatching { readRoutingSettings(context.routingJson) }.fold(
                onSuccess = { rules ->
                    strings.getString(R.string.pref_excluded_count, rules.deniedPackages.size) to
                        strings.getString(R.string.pref_fixed_count, rules.routes.count { it.point != null })
                },
                onFailure = { strings.getString(R.string.pref_read_rules_failed) to strings.getString(R.string.pref_read_rules_failed) },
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
                        PortalSettingGroup(strings.getString(R.string.runtime_mode_title), 1) { _, row ->
                            PortalActionRow(strings.getString(R.string.setup_modes_title), backend.displayLabel(), onMode, modifier = row,
                                enabled = !runtime.isActive,
                                status = if (runtime.isActive) strings.getString(R.string.pref_stop_first) else null)
                        }
                    }
                    item(key = "directory") {
                        SettingsDirectory(onCategory = onCategory, hooksEnabled = hooksEnabled,
                            mapProvider = values.mapProviderLabel, updateChannel = values.updateChannelLabel)
                    }
                }
                if (category == SettingsCategory.LOCATION) {
                    item(key = "maps") {
                        PortalSettingGroup(strings.getString(R.string.setup_maps), 2) { index, rowModifier ->
                            if (index == 0) PortalActionRow(strings.getString(R.string.pref_map_provider), values.mapProviderLabel, onMapProvider, modifier = rowModifier, status = strings.getString(R.string.pref_map_reload))
                            else PortalActionRow(strings.getString(R.string.nav_map_key), runCatching {
                                val amap = if (MapProvider.AMAP.usesCustomKey(context)) com.system.location.service.maps.AMapKeySettings.customKey(context) else null
                                val tencent = if (MapProvider.TENCENT.usesCustomKey(context)) com.system.location.service.maps.TencentKeySettings.customKey(context) else null
                                when {
                                    amap != null && tencent != null -> strings.getString(R.string.pref_both_keys)
                                    amap != null -> strings.getString(R.string.pref_amap_key)
                                    tencent != null -> strings.getString(R.string.pref_tencent_key)
                                    else -> strings.getString(R.string.pref_default_keys)
                                }
                            }.getOrElse { strings.getString(R.string.pref_key_error) }, onMapKeys, modifier = rowModifier)
                        }
                    }
                    item(key = "location") {
                        val parameters = listOf(
                            Triple(strings.getString(R.string.altitude), strings.getString(R.string.pref_meters, values.altitude), onEditAltitude),
                            Triple(strings.getString(R.string.accuracy), strings.getString(R.string.pref_meters, values.accuracy), onEditAccuracy),
                            Triple(strings.getString(R.string.item_report_duration_title), "${values.reportDuration} ms", onEditReportInterval),
                        )
                        Column {
                            PortalSettingGroup(strings.getString(R.string.ui_settings_basic), parameters.size) { index, rowModifier ->
                                val (title, value, edit) = parameters[index]
                                PortalActionRow(title, value, edit, modifier = rowModifier, status = nextScene)
                            }
                        }
                    }
                }
                if (category == SettingsCategory.MOTION) {
                    item(key = "motion") {
                        PortalSettingGroup(strings.getString(R.string.ui_settings_motion), 5) { index, rowModifier ->
                            when (index) {
                                0 -> PortalActionRow(strings.getString(R.string.rocker_speed), strings.getString(R.string.pref_mps, values.speed), onEditSpeed, status = strings.getString(R.string.pref_on_save),
                                    modifier = rowModifier,
                                )
                                1 -> PortalSwitchRow(
                                    title = strings.getString(R.string.smooth_route_motion),
                                    status = nextScene,
                                    subtitle = strings.getString(R.string.pref_smooth_hint),
                                    checked = values.smoothRouteMotion,
                                    onCheckedChange = { context.smoothRouteMotion = it; refresh() },
                                    modifier = rowModifier,
                                )
                                2 -> PortalActionRow(
                                    title = strings.getString(R.string.pref_end),
                                    status = stringResource(routeEndPositionLabel(values.routeEndPosition)),
                                    onClick = onRouteEndPosition,
                                    modifier = rowModifier,
                                )
                                3 -> PortalSwitchRow(
                                    title = strings.getString(R.string.physical_noise),
                                    status = applyWhileRunning,
                                    subtitle = strings.getString(R.string.pref_drift_hint),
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
                        PortalSettingGroup(strings.getString(R.string.ui_settings_channels), 4) { index, rowModifier ->
                            when (index) {
                                0 -> PortalSwitchRow(
                                    title = strings.getString(R.string.capability_google),
                                    status = nextScene,
                                    subtitle = strings.getString(R.string.pref_google_hint),
                                    checked = values.gmsMockEnabled,
                                    onCheckedChange = { context.gmsMockEnabled = it; onRestartRequired(); refresh() },
                                    modifier = rowModifier,
                                )
                                1 -> PortalSwitchRow(
                                    title = strings.getString(R.string.pref_fused),
                                    status = nextScene,
                                    subtitle = strings.getString(R.string.pref_fused_hint),
                                    checked = values.platformFusedEnabled,
                                    onCheckedChange = { context.platformFusedEnabled = it; onRestartRequired(); refresh() },
                                    modifier = rowModifier,
                                )
                                2 -> PortalSwitchRow(
                                    title = strings.getString(R.string.pref_burst),
                                    status = nextScene,
                                    subtitle = strings.getString(R.string.pref_burst_hint),
                                    checked = values.startupBurstEnabled,
                                    onCheckedChange = { context.startupBurstEnabled = it; refresh() },
                                    modifier = rowModifier,
                                )
                                3 -> PortalSwitchRow(
                                    title = strings.getString(R.string.pref_local_flag),
                                    status = nextScene,
                                    subtitle = strings.getString(R.string.pref_local_flag_hint),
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
                                    status = applyWhileRunning,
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
                        PortalSwitchRow(strings.getString(R.string.pref_cells), strings.getString(R.string.pref_cells_hint),
                            status = if (!context.sharedPrefs.contains(key)) strings.getString(R.string.pref_first_start) else null,
                            checked = context.sharedPrefs.getBoolean(key, false),
                            onCheckedChange = if (hooksEnabled) { checked ->
                                context.sharedPrefs.edit().putBoolean(key, checked).apply(); refresh()
                            } else null)
                        PortalActionRow(strings.getString(R.string.pref_environment), strings.getString(R.string.pref_environment_hint), { onOpenTools(R.id.nav_environment) },
                            enabled = hooksEnabled, status = if (hooksEnabled) null else strings.getString(R.string.pref_system_required))
                    }
                    item(key = "system-hooks") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(strings.getString(R.string.pref_system_hint), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            PortalSettingGroup(strings.getString(R.string.nav_carrier), 2) { index, rowModifier ->
                                if (index == 0) {
                                    PortalSwitchRow(
                                        title = strings.getString(R.string.nav_carrier),
                                        status = applyWhileRunning,
                                        subtitle = strings.getString(R.string.pref_carrier_hint),
                                        checked = values.carrierIdentityEnabled,
                                        onCheckedChange = hookAction { context.carrierIdentityEnabled = it },
                                        modifier = rowModifier,
                                    )
                                } else {
                                    PortalActionRow(
                                        title = strings.getString(R.string.pref_edit_carrier),
                                        subtitle = strings.getString(R.string.pref_edit_carrier_hint),
                                        onClick = onCarrierIdentity, enabled = hooksEnabled,
                                        modifier = rowModifier,
                                    )
                                }
                            }
                            val controls: List<@Composable (Modifier) -> Unit> = listOf(
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = strings.getString(R.string.pref_sim_ready),
                                        status = applyWhileRunning,
                                        subtitle = strings.getString(R.string.pref_sim_hint),
                                        checked = values.simReady,
                                        onCheckedChange = hookAction { context.simReady = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = strings.getString(R.string.pref_cdma),
                                        status = applyWhileRunning,
                                        checked = values.needDowngradeToCdma,
                                        onCheckedChange = hookAction { context.needDowngradeToCdma = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = strings.getString(R.string.pref_wifi),
                                        status = applyWhileRunning,
                                        subtitle = strings.getString(R.string.pref_wifi_hint),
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
                            Text(strings.getString(R.string.pref_system_hint), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val controls: List<@Composable (Modifier) -> Unit> = listOf(
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = strings.getString(R.string.debug),
                                        status = applyWhileRunning,
                                        checked = values.debug,
                                        onCheckedChange = hookAction { context.debug = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = strings.getString(R.string.pref_single),
                                        status = applyWhileRunning,
                                        checked = !values.disableGetCurrentLocation,
                                        onCheckedChange = hookAction { context.disableGetCurrentLocation = !it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = strings.getString(R.string.rll),
                                        status = applyWhileRunning,
                                        checked = !values.disableRegisterLocationListener,
                                        onCheckedChange = hookAction { context.disableRegisterLocationListener = !it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = strings.getString(R.string.dfused),
                                        status = applyWhileRunning,
                                        checked = values.disableFusedProvider,
                                        onCheckedChange = hookAction { context.disableFusedProvider = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = strings.getString(R.string.pref_mock_flag),
                                        status = applyWhileRunning,
                                        subtitle = strings.getString(R.string.pref_mock_flag_hint),
                                        checked = values.hideMock,
                                        onCheckedChange = hookAction { context.hideMock = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = strings.getString(R.string.pref_paths),
                                        status = strings.getString(R.string.pref_restart_target),
                                        subtitle = strings.getString(R.string.pref_paths_hint),
                                        checked = values.antiDetectEnabled,
                                        onCheckedChange = hookAction { context.antiDetectEnabled = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = strings.getString(R.string.pref_stack),
                                        status = applyWhileRunning,
                                        subtitle = strings.getString(R.string.pref_stack_hint),
                                        checked = values.stackTraceCleanEnabled,
                                        onCheckedChange = hookAction { context.stackTraceCleanEnabled = it },
                                        modifier = rowModifier,
                                    )
                                },
                                { rowModifier ->
                                    PortalSwitchRow(
                                        title = strings.getString(R.string.pref_interval),
                                        status = applyWhileRunning,
                                        subtitle = strings.getString(R.string.pref_interval_hint),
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
                        PortalActionRow(strings.getString(R.string.nav_satellites), strings.getString(R.string.pref_satellite_hint), { onOpenTools(R.id.nav_satellite_settings) })
                    }
                    item(key = "gnss-policy") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(strings.getString(R.string.pref_system_hint), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            GnssPolicyControls(enabled = hooksEnabled, onChanged = { refresh(); onConfigChanged() })
                            PortalSettingGroup(strings.getString(R.string.pref_satellites), 1) { _, rowModifier ->
                                PortalActionRow(
                                    title = strings.getString(R.string.pref_min_satellites),
                                    status = applyWhileRunning,
                                    subtitle = if (values.minSatelliteCount == 0) strings.getString(R.string.pref_satellite_auto)
                                        else strings.getString(R.string.pref_satellite_limit, values.minSatelliteCount),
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
                        PortalSettingGroup(strings.getString(R.string.pref_global_rules), 2) { index, rowModifier ->
                            when (index) {
                                0 -> PortalActionRow(strings.getString(R.string.pref_exclusions), strings.getString(R.string.pref_exclusions_hint, routingSummary.first), onAppRouting, enabled = hooksEnabled, status = applyWhileRunning,
                                    modifier = rowModifier,
                                )
                                1 -> PortalActionRow(strings.getString(R.string.pref_fixed), strings.getString(R.string.pref_fixed_hint, routingSummary.second), onAppPoint, enabled = hooksEnabled, status = applyWhileRunning,
                                    modifier = rowModifier,
                                )
                            }
                        }
                    }
                }
                if (category == SettingsCategory.PRIVACY) {
                    item(key = "privacy") {
                        PortalSettingGroup(strings.getString(R.string.settings_background_privacy), 2) { index, rowModifier ->
                            when (index) {
                                0 -> PortalSwitchRow(
                                    title = strings.getString(R.string.crash_reporting_title),
                                    status = when {
                                        values.crashReportingPendingRestart -> strings.getString(R.string.pref_restart_portal)
                                        values.crashReportingEnabled -> strings.getString(R.string.permission_granted)
                                        values.crashReporting -> strings.getString(R.string.pref_enable_saved)
                                        else -> strings.getString(R.string.runtime_disabled)
                                    },
                                    subtitle = strings.getString(R.string.pref_crash_hint),
                                    checked = values.crashReporting,
                                    onCheckedChange = onCrashReporting,
                                    modifier = rowModifier,
                                )
                                1 -> PortalActionRow(strings.getString(R.string.setup_background), strings.getString(R.string.pref_background_hint), onBackgroundGuidance,
                                    modifier = rowModifier,
                                )
                            }
                        }
                    }
                }
                if (category == SettingsCategory.UPDATES) {
                    item(key = "appearance") {
                        PortalSettingGroup(strings.getString(R.string.appearance_title), 1) { _, rowModifier ->
                            LauncherIconSetting(rowModifier)
                        }
                    }
                    item(key = "updates") {
                        PortalSettingGroup(strings.getString(R.string.pref_version, UpdateChecker.parseLocalVersion().versionName), 2) { index, rowModifier ->
                            when (index) {
                                0 -> PortalActionRow(strings.getString(R.string.pref_check_updates), onClick = onCheckUpdate,
                                    modifier = rowModifier,
                                )
                                1 -> PortalActionRow(strings.getString(R.string.update_channel_label), values.updateChannelLabel, onUpdateChannel, status = strings.getString(R.string.pref_update_hint),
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
