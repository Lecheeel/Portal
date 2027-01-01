package com.system.location.service.ui.settings

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.system.location.service.MainActivity
import com.system.location.service.R
import com.system.location.service.core.routing.RoutingConfig
import com.system.location.service.core.routing.withDeniedPackages
import com.system.location.service.core.routing.withPointAssignments
import com.system.location.service.core.routing.withPolicies
import com.system.location.service.core.routing.RouteContent
import com.system.location.service.core.routing.AppListPolicy
import com.system.location.service.core.runtime.RouteEndPosition
import com.system.location.service.designsystem.theme.PortalTheme
import com.system.location.service.ext.accuracy
import com.system.location.service.ext.altitude
import com.system.location.service.ext.batterySimulationLevel
import com.system.location.service.ext.batteryTargetPackages
import com.system.location.service.ext.minSatelliteCount
import com.system.location.service.ext.reportDuration
import com.system.location.service.ext.routeEndPosition
import com.system.location.service.ext.routingJson
import com.system.location.service.ext.sensorTargetPackages
import com.system.location.service.ext.speed
import com.system.location.service.maps.mapProvider
import com.system.location.service.privacy.SdkPrivacy
import com.system.location.service.runtime.ScenarioRuntime
import com.system.location.service.runtime.XposedServiceBridge
import com.system.location.service.ui.PortalDialog
import com.system.location.service.ui.PortalDialogContent
import com.system.location.service.ui.navigation.setPortalPageContent
import com.system.location.service.ui.showPortalChoiceDialog
import com.system.location.service.ui.viewmodel.GnssCaptureViewModel
import com.system.location.service.update.UpdateChannel
import com.system.location.service.update.UpdateChecker
import com.system.location.service.update.UpdateDialogFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** Settings presentation; preference writes continue through the existing configuration API. */
class SettingsComposeFragment : Fragment() {
    private val captureModel by activityViewModels<GnssCaptureViewModel>()
    private val revision = MutableStateFlow(0)
    private var updateRequest = 0L
    private val exportDiagnostics = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val appContext = context
        if (uri != null && appContext != null) lifecycleScope.launch {
            runCatching {
                val report = ScenarioRuntime.diagnosticReport()
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(report) }
                        ?: error(appContext.getString(R.string.dialog_write_failed))
                }
                Toast.makeText(appContext, appContext.getString(R.string.dialog_export_ok), Toast.LENGTH_SHORT).show()
            }.onFailure { Toast.makeText(appContext, it.message ?: appContext.getString(R.string.dialog_export_failed), Toast.LENGTH_LONG).show() }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        parentFragmentManager.setFragmentResultListener(AppSelectionFragment.RESULT, this) { _, result ->
            val selected = result.getStringArrayList("selected")?.toSet() ?: return@setFragmentResultListener
            val context = requireContext()
            when (result.getString("purpose")) {
                "sensors" -> {
                    if (selected.size > 128) { showToast(getString(R.string.dialog_app_limit)); return@setFragmentResultListener }
                    context.sensorTargetPackages = selected
                }
                "battery" -> {
                    if (selected.size > 128) { showToast(getString(R.string.dialog_app_limit)); return@setFragmentResultListener }
                    context.batteryTargetPackages = selected
                }
                "policy", "excluded", "point" -> {
                    val existing = runCatching {
                        readRoutingSettings(context.routingJson)
                    }.getOrElse { showToast(getString(R.string.dialog_read_rules)); return@setFragmentResultListener }
                    val next = runCatching {
                        when (result.getString("purpose")) {
                            "policy" -> existing.withPolicies(
                                result.getStringArrayList("contents").orEmpty().map(RouteContent::valueOf).toSet(),
                                if (selected.isEmpty()) null else AppListPolicy(result.getBoolean("allowOnly"), selected))
                            "excluded" -> existing.withDeniedPackages(selected)
                            else -> existing.withPointAssignments(
                                com.system.location.service.core.geo.Wgs84(result.getDouble("latitude"), result.getDouble("longitude")), selected)
                        }
                    }.getOrElse { showToast(getString(R.string.dialog_invalid_rules)); return@setFragmentResultListener }
                    context.routingJson = Json.encodeToString(RoutingConfig.serializer(), next)
                }
                else -> return@setFragmentResultListener
            }
            refresh()
            applyConfigNowWithToast()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setPortalPageContent(this@SettingsComposeFragment) {
            val revisionState = revision.collectAsStateWithLifecycle()
            var numberSetting by rememberSaveable { mutableStateOf<NumberSetting?>(null) }
            var choosingMode by rememberSaveable { mutableStateOf(false) }
            PortalTheme {
                if (choosingMode) {
                    com.system.location.service.ui.startup.StartupModeSetup(
                        activity = requireActivity(), current = ScenarioRuntime.state.collectAsStateWithLifecycle().value.backend,
                        onBack = { choosingMode = false },
                        onComplete = { mode ->
                            ScenarioRuntime.saveMode(mode).also { if (it) choosingMode = false }
                        },
                    )
                    return@PortalTheme
                }
                SettingsScreen(
                    onOpenTools = { findNavController().navigate(it) },
                    onMode = { choosingMode = true },
                    category = arguments?.getString("category")?.let(SettingsCategory::valueOf),
                    onCategory = { findNavController().navigate(it.destination) },
                    captureModel = captureModel,
                    revision = revisionState.value,
                    onMapProvider = ::showMapProvider,
                    onMapKeys = { findNavController().navigate(R.id.nav_map_keys) },
                    onCarrierIdentity = { findNavController().navigate(R.id.nav_carrier_identity) },
                    onEditAltitude = { numberSetting = NumberSetting.ALTITUDE },
                    onEditAccuracy = { numberSetting = NumberSetting.ACCURACY },
                    onEditReportInterval = { numberSetting = NumberSetting.INTERVAL },
                    onEditSpeed = { numberSetting = NumberSetting.SPEED },
                    onEditSatelliteCount = { numberSetting = NumberSetting.SATELLITES },
                    onEditBatteryLevel = { numberSetting = NumberSetting.BATTERY_LEVEL },
                    onBatteryTargets = {
                        val context = requireContext()
                        openAppSelection(
                            "battery",
                            getString(R.string.settings_battery_targets),
                            context.batteryTargetPackages,
                        )
                    },
                    onRequestBatteryScope = ::requestBatteryScope,
                    onRequestSensorScope = ::requestSensorScope,
                    onRouteEndPosition = ::showRouteEndPosition,
                    onAppRouting = ::showAppRouting,
                    onPolicy = { contents, allow, packages ->
                        openAppSelection("policy", if (allow) getString(R.string.policy_allow) else getString(R.string.policy_deny), packages, Bundle().apply {
                            putStringArrayList("contents", ArrayList(contents.map { it.name }))
                            putBoolean("allowOnly", allow)
                        })
                    },
                    onSensorTargets = {
                        val context = requireContext()
                        openAppSelection("sensors", getString(R.string.dialog_sensor_targets), context.sensorTargetPackages)
                    },
                    onEditSensorPackages = {
                        findNavController().navigate(R.id.nav_sensor_packages, Bundle().apply {
                            putStringArrayList("selected", ArrayList(requireContext().sensorTargetPackages.sorted()))
                        })
                    },
                    onAppPoint = ::showAppPoint,
                    onBackgroundGuidance = { com.system.location.service.runtime.BackgroundGuidance.show(requireContext()) },
                    onCrashReporting = { enabled -> setCrashReporting(enabled) },
                    onUpdateChannel = ::showUpdateChannel,
                    onCheckUpdate = ::checkForUpdate,
                    onExportDiagnostics = { exportDiagnostics.launch("location-diagnostics.txt") },
                    onOpenProbe = {
                        startActivity(Intent(requireContext(), com.system.location.service.ui.diagnostics.LocationProbeActivity::class.java))
                    },
                    onConfigChanged = ::applyConfigNowWithToast,
                    onRestartRequired = { showToast(getString(R.string.dialog_restart)) },
                    refresh = ::refresh,
                )
                numberSetting?.let { setting ->
                    val initial = when (setting) {
                        NumberSetting.ALTITUDE -> context.altitude.toString()
                        NumberSetting.ACCURACY -> context.accuracy.toString()
                        NumberSetting.INTERVAL -> context.reportDuration.toString()
                        NumberSetting.SPEED -> context.speed.toString()
                        NumberSetting.SATELLITES -> context.minSatelliteCount.toString()
                        NumberSetting.BATTERY_LEVEL -> context.batterySimulationLevel.toString()
                    }
                    NumberSettingDialog(setting, initial, onDismiss = { numberSetting = null },
                        onSave = { raw -> saveNumber(setting, raw) })
                }
            }
        }
    }

    private fun refresh() {
        revision.value += 1
    }

    private fun showToast(message: String) {
        if (!isAdded) return
        Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }

    private fun saveNumber(setting: NumberSetting, raw: String): String? = runCatching {
        val context = requireContext()
        when (setting) {
            NumberSetting.ALTITUDE -> {
                val value = raw.toDoubleOrNull() ?: error(getString(R.string.dialog_altitude_invalid))
                require(value in 0.0..10_000.0) { getString(R.string.dialog_altitude_limit) }
                context.altitude = value
                refresh()
            }
            NumberSetting.ACCURACY -> {
                val value = raw.toFloatOrNull() ?: error(getString(R.string.dialog_accuracy_invalid))
                require(value > 0f && value <= 1_000f) { getString(R.string.dialog_accuracy_limit) }
                context.accuracy = value
                refresh()
            }
            NumberSetting.INTERVAL -> {
                val value = raw.toIntOrNull() ?: error(getString(R.string.dialog_interval_invalid))
                require(value in 50..1_000) { getString(R.string.dialog_interval_limit) }
                context.reportDuration = value
                refresh()
            }
            NumberSetting.SPEED -> {
                val value = raw.toDoubleOrNull() ?: error(getString(R.string.dialog_speed_invalid))
                require(value in 0.0..com.system.location.service.core.location.LocationSanitizer.MAX_SPEED_MPS) {
                    getString(R.string.dialog_speed_limit)
                }
                lifecycleScope.launch {
                    val accepted = ScenarioRuntime.setSpeed(value).await()
                    showToast(if (accepted) getString(R.string.dialog_speed_updated) else getString(R.string.dialog_speed_failed))
                }
            }
            NumberSetting.SATELLITES -> {
                val value = raw.toIntOrNull() ?: error(getString(R.string.dialog_count_invalid))
                require(value in 0..128) { getString(R.string.dialog_count_limit) }
                context.minSatelliteCount = value
                refresh()
                applyConfigNowWithToast()
            }
            NumberSetting.BATTERY_LEVEL -> {
                val value = raw.toIntOrNull() ?: error(getString(R.string.dialog_level_invalid))
                require(value in 0..100) { getString(R.string.dialog_level_limit) }
                context.batterySimulationLevel = value
                refresh()
                applyConfigNowWithToast()
            }
        }
    }.exceptionOrNull()?.let { it.message ?: getString(R.string.dialog_invalid) }

    private fun requestBatteryScope() = requestAppScope(requireContext().batteryTargetPackages)

    private fun requestSensorScope() = requestAppScope(requireContext().sensorTargetPackages)

    private fun requestAppScope(packages: Set<String>) {
        if (packages.isEmpty()) {
            showToast(getString(R.string.settings_scope_empty))
            return
        }
        lifecycleScope.launch {
            runCatching {
                withContext(Dispatchers.IO) { XposedServiceBridge.requestAppScope(packages) }
            }
                .onSuccess { approved ->
                    val remaining = packages - approved
                    showToast(if (remaining.isEmpty()) {
                        getString(R.string.settings_scope_approved, approved.size)
                    } else {
                        getString(R.string.settings_scope_partial, approved.size, remaining.size)
                    })
                }
                .onFailure { error ->
                    showToast(getString(R.string.settings_scope_failed, error.message ?: "unknown"))
                }
        }
    }

    private fun showMapProvider() {
        val context = requireContext()
        val selected = context.mapProvider
        showPortalChoiceDialog(context, getString(R.string.setup_maps),
            com.system.location.service.maps.MapProvider.entries.map { getString(it.labelRes) }, selected.ordinal) { which ->
            val next = com.system.location.service.maps.MapProvider.entries[which]
            if (next != selected) {
                val dialog = PortalDialog(context)
                dialog.content {
                    PortalDialogContent(getString(R.string.map_switch_to, getString(next.labelRes)), getString(
                        if (next == com.system.location.service.maps.MapProvider.TENCENT) R.string.tencent_privacy_message
                        else R.string.map_privacy_message), buttons = {
                        TextButton(onClick = {
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(next.privacyPolicyUrl))) }
                        }) { Text(getString(R.string.map_privacy_policy)) }
                        TextButton(onClick = { dialog.dismiss() }) { Text(getString(R.string.common_cancel)) }
                        TextButton(onClick = {
                            runCatching {
                                if (next == com.system.location.service.maps.MapProvider.TENCENT)
                                    com.system.location.service.privacy.TencentPrivacy.accept(context)
                                else SdkPrivacy.acceptMaps()
                                context.mapProvider = next
                                dialog.dismiss()
                                requireActivity().recreate()
                            }.onFailure { showToast(it.message ?: getString(R.string.dialog_switch_failed)) }
                        }) { Text(getString(R.string.dialog_switch)) }
                    })
                }.show()
            }
        }
    }

    private fun showAppRouting() {
        val context = requireContext()
        val existing = runCatching {
            readRoutingSettings(context.routingJson)
        }.getOrNull()
        if (existing == null) { showToast(getString(R.string.dialog_read_rules)); return }
        openAppSelection("excluded", getString(R.string.dialog_exclude), existing.deniedPackages)
    }

    private fun showAppPoint() {
        findNavController().navigate(R.id.nav_point_selection)
    }

    private fun openAppSelection(purpose: String, title: String, selected: Set<String>, extra: Bundle = Bundle()) {
        findNavController().navigate(R.id.nav_app_selection, extra.apply {
            putString("purpose", purpose)
            putString("title", title)
            putStringArrayList("selected", ArrayList(selected.sorted()))
        })
    }

    private fun setCrashReporting(enabled: Boolean) {
        runCatching { SdkPrivacy.setCrashReporting(enabled) }
            .onSuccess {
                refresh()
                showToast(when {
                    SdkPrivacy.crashReportingPendingRestart -> getString(R.string.dialog_reporting_restart)
                    enabled -> getString(R.string.dialog_reporting_on)
                    else -> getString(R.string.dialog_reporting_off)
                })
            }
            .onFailure { showToast(it.message ?: getString(R.string.dialog_reporting_failed)) }
    }

    private fun showUpdateChannel() {
        val current = UpdateChecker.currentChannel()
        val options = arrayOf(getString(R.string.update_channel_stable), getString(R.string.update_channel_beta))
        showPortalChoiceDialog(requireContext(), getString(R.string.update_channel_label), options.toList(),
            if (current == UpdateChannel.BETA) 1 else 0) { which ->
            val next = if (which == 1) UpdateChannel.BETA else UpdateChannel.STABLE
            runCatching { UpdateChecker.setChannel(next) }
                .onSuccess {
                    refresh()
                    showToast(getString(R.string.dialog_channel_changed))
                    (activity as? MainActivity)?.onUpdateChannelChanged()
                }.onFailure { showToast(it.message ?: getString(R.string.dialog_channel_failed)) }
        }
    }

    private fun showRouteEndPosition() {
        val context = requireContext()
        val options = RouteEndPosition.entries
        showPortalChoiceDialog(context, getString(R.string.pref_end), options.map { getString(routeEndPositionLabel(it)) },
            options.indexOf(context.routeEndPosition).coerceAtLeast(0)) { which ->
            context.routeEndPosition = options[which]
            refresh()
        }
    }

    private fun checkForUpdate() {
        val request = ++updateRequest
        val channel = UpdateChecker.currentChannel()
        lifecycleScope.launch {
            val result = UpdateChecker.check(channel)
            if (!isAdded || request != updateRequest) return@launch
            when (result) {
                is UpdateChecker.Result.UpdateAvailable -> UpdateDialogFragment.show(requireActivity().supportFragmentManager, result.info)
                is UpdateChecker.Result.UpToDate -> showToast(getString(R.string.dialog_current))
                is UpdateChecker.Result.Error -> showToast(getString(R.string.dialog_update_failed, result.message))
            }
        }
    }

    private fun applyConfigNowWithToast() {
        lifecycleScope.launch {
            val applied = withContext(Dispatchers.IO) { ScenarioRuntime.applyConfigNow() }
            showToast(if (applied) getString(R.string.dialog_applied) else getString(R.string.dialog_saved))
        }
    }
}
