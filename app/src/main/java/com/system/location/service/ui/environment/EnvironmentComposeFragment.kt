package com.system.location.service.ui.environment

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import com.system.location.service.ui.preferenceRevision
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import com.system.location.service.ui.navigation.setPortalPageContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.system.location.service.R
import com.system.location.service.core.environment.EnvironmentProfile
import com.system.location.service.core.environment.EnvironmentProfileCodec
import com.system.location.service.core.environment.WifiFingerprintImporter
import com.system.location.service.designsystem.components.PortalActionRow
import com.system.location.service.designsystem.components.PortalSettingGroup
import com.system.location.service.designsystem.components.PortalSwitchRow
import com.system.location.service.designsystem.theme.PortalTheme
import com.system.location.service.environment.EnvironmentCollector
import com.system.location.service.environment.EnvironmentCaptureLocation
import com.system.location.service.environment.CaptureData
import com.system.location.service.runtime.ScenarioRuntime
import com.system.location.service.environment.EnvironmentStore
import com.system.location.service.ext.cellMode
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.ext.environmentApCount
import com.system.location.service.ext.environmentSourceMode
import com.system.location.service.ext.wifiFingerprintCatalogJson
import com.system.location.service.ext.wifiFingerprintEnabled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/**
 * Compose replacement for the environment tools leaf screen.
 *
 * SAF launchers stay in the Fragment and Compose owns presentation/state.
 */
open class EnvironmentComposeFragment : Fragment() {
    private val replayModel by activityViewModels<com.system.location.service.ui.viewmodel.QuickReplayViewModel>()
    private val library = MutableStateFlow(EnvironmentLibraryState())
    private var libraryJob: Job? = null
    private var captureJob: Job? = null
    private val satellite by activityViewModels<com.system.location.service.ui.viewmodel.GnssCaptureViewModel>()
    private val choices get() = requireContext().getSharedPreferences("environment_capture", 0)
    private fun selectedData(): Set<CaptureData> {
        val names = choices.getStringSet("types", null) ?: return CaptureData.wireless
        return CaptureData.entries.filter { it.name in names }.toSet().ifEmpty { CaptureData.wireless }
    }
    private val captureState = MutableStateFlow(EnvironmentCaptureState())
    private var pendingExport: Pair<String, EnvironmentProfile>? = null

    private val locationPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true) requestEnvironmentCapture()
        else showToast(getString(R.string.environment_capture_requires_location))
    }

    private val bleScanPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) showToast(getString(R.string.environment_ble_permission_denied))
        captureEnvironment()
    }

    private val createEnvironmentDocument = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val pending = pendingExport
        pendingExport = null
        if (uri == null || pending == null) return@registerForActivityResult
        runCatching {
            requireContext().contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(EnvironmentProfileCodec.encode(pending.second).toByteArray(Charsets.UTF_8))
            } ?: error(getString(R.string.env_write_error))
        }.onSuccess {
            showToast(getString(R.string.environment_export_success))
        }.onFailure { error ->
            showToast(getString(R.string.environment_export_failed, error.message ?: "unknown"))
        }
    }

    private val importEnvironmentDocument = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val appContext = requireContext().applicationContext
        val strings = resources
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = appContext.contentResolver.openInputStream(uri)?.use {
                        readUtf8Document(strings, it, EnvironmentProfileCodec.MAX_PROFILE_BYTES, strings.getString(R.string.env_profile))
                    }
                        ?: error(strings.getString(R.string.library_read_error))
                    val profile = EnvironmentProfileCodec.decode(raw)
                    val name = "import-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    EnvironmentStore(appContext).saveNew(name, profile)
                }
            }
            result.onSuccess { name ->
                refreshNames()
                showToast(getString(R.string.environment_import_success, name))
            }.onFailure { error ->
                showToast(getString(R.string.environment_import_failed, error.message ?: "unknown"))
            }
        }
    }

    private val importWifiFingerprintDocument = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        val appContext = requireContext().applicationContext
        val strings = resources
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = appContext.contentResolver.openInputStream(uri)?.use {
                        readUtf8Document(strings, it, WifiFingerprintImporter.MAX_CATALOG_BYTES, strings.getString(R.string.env_catalog))
                    }
                        ?: error(strings.getString(R.string.library_read_error))
                    val imported = WifiFingerprintImporter.importJson(raw)
                    appContext.wifiFingerprintCatalogJson =
                        WifiFingerprintImporter.encodeJson(imported.catalog)
                    imported
                }
            }
            result.onSuccess { imported ->
                showToast(getString(R.string.settings_wifi_imported, imported.imported))
            }.onFailure { error ->
                showToast(getString(R.string.settings_wifi_import_failed, error.message ?: "unknown"))
            }
        }
    }

    private fun readUtf8Document(resources: android.content.res.Resources, input: java.io.InputStream, maxBytes: Int, label: String): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() <= maxBytes - count) {
                resources.getString(R.string.env_size, label, maxBytes)
            }
            output.write(buffer, 0, count)
        }
        return Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(output.toByteArray()))
            .toString()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setPortalPageContent(this@EnvironmentComposeFragment) {
            PortalTheme {
                val state by library.collectAsStateWithLifecycle()
                val wireless by captureState.collectAsStateWithLifecycle()
                val gnss by satellite.state.collectAsStateWithLifecycle()
                var picker by rememberSaveable { mutableStateOf(false) }
                val capture = if (CaptureData.GNSS !in selectedData()) wireless else wireless.copy(
                    busy = wireless.busy || gnss.collecting,
                    message = listOfNotNull(wireless.message, if (gnss.collecting) getString(R.string.env_frames, gnss.frames) else gnss.message)
                        .joinToString("\n").ifBlank { null },
                )
                val cancel: () -> Unit = { captureJob?.cancel(); satellite.cancel() }
                if (picker) CapturePicker(selectedData(), ScenarioRuntime.state.collectAsStateWithLifecycle().value.isActive,
                    gnss.loading, { picker = false }) { types ->
                    picker = false
                    choices.edit().putStringSet("types", types.map { it.name }.toSet()).apply()
                    captureState.value = EnvironmentCaptureState()
                    requestEnvironmentCapture()
                }
                val replay by replayModel.state.collectAsStateWithLifecycle()
                if (arguments?.getBoolean("library") == true) {
                    EnvironmentLibraryScreen(state, ::refreshNames, ::exportEnvironment,
                        ::replayEnvironment, ::deleteEnvironment, ::renameEnvironment,
                        ::editEnvironmentProfile, { editEnvironmentProfile("") }, { picker = true },
                        ::importEnvironment, capture, cancel,
                        if (replay.busy) getString(R.string.env_applying) else replay.message)
                } else EnvironmentScreen(
                    replayModel = replayModel,
                    library = state,
                    onOpenLibrary = { findNavController().navigate(R.id.nav_environment_library) },
                    onOpenSim = { findNavController().navigate(R.id.nav_carrier_identity) },
                    onCapture = { picker = true },
                    onCreate = { editEnvironmentProfile("") },
                    capture = capture,
                    onCancelCapture = cancel,
                    onImport = ::importEnvironment,
                    onImportFingerprint = { importWifiFingerprintDocument.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    onApplyConfig = ::applyConfigNowWithToast,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshNames()
    }

    private fun importEnvironment() {
        importEnvironmentDocument.launch(arrayOf("application/json", "text/plain", "*/*"))
    }

    private fun refreshNames() {
        val appContext = requireContext().applicationContext
        libraryJob?.cancel()
        libraryJob = lifecycleScope.launch {
            library.value = library.value.copy(loading = true, error = null)
            runCatching { withContext(Dispatchers.IO) { EnvironmentStore(appContext).list() } }
                .onSuccess { library.value = EnvironmentLibraryState(it, loading = false) }
                .onFailure {
                    if (it is CancellationException) throw it
                    library.value = EnvironmentLibraryState(loading = false, error = getString(R.string.env_list_failed))
                }
        }
    }

    private fun requestEnvironmentCapture() {
        if (captureJob?.isActive == true) return
        val context = requireContext()
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            locationPermission.launch(arrayOf(
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.ACCESS_FINE_LOCATION,
            ))
            return
        }
        requestBleScanPermissionOrCapture()
    }

    private fun requestBleScanPermissionOrCapture() {
        val context = requireContext()
        val types = selectedData()
        if ((CaptureData.BLUETOOTH in types || CaptureData.BEACONS in types) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED
        ) {
            bleScanPermission.launch(Manifest.permission.BLUETOOTH_SCAN)
            return
        }
        captureEnvironment()
    }

    private fun captureEnvironment() {
        if (captureJob?.isActive == true) return
        if (ScenarioRuntime.state.value.isActive) return showToast(getString(R.string.env_stop))
        val types = selectedData()
        if (CaptureData.GNSS in types) satellite.capture()
        if (types.none { it in CaptureData.wireless }) return
        val appContext = requireContext().applicationContext
        val strings = resources
        captureState.value = EnvironmentCaptureState(busy = true, message = strings.getString(R.string.env_locating))
        captureJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val (name, profile) = withContext(Dispatchers.IO) {
                    val origin = EnvironmentCaptureLocation(appContext).current()
                    val profile = EnvironmentCollector(appContext).capture(
                        selection = types,
                        origin = origin.coordinate,
                        originAccuracyMeters = origin.accuracyMeters,
                        seed = System.currentTimeMillis(),
                        originElapsedRealtimeNanos = origin.elapsedRealtimeNanos,
                        onProgress = { captureState.value = EnvironmentCaptureState(true, it) },
                    )
                    check(!ScenarioRuntime.state.value.isActive) { strings.getString(R.string.env_started) }
                    check(profile.cells.isNotEmpty() || profile.cdmaCells.isNotEmpty() || profile.wifi.isNotEmpty() || profile.ble.isNotEmpty()) {
                        strings.getString(R.string.env_nodata)
                    }
                    val baseName = "capture-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                    EnvironmentStore(appContext).saveNew(baseName, profile) to profile
                }
                captureState.value = EnvironmentCaptureState(message =
                    getString(R.string.env_saved, name, profile.wifi.size, profile.cells.size + profile.cdmaCells.size, profile.ble.size))
                refreshNames()
            } catch (cancelled: CancellationException) {
                captureState.value = EnvironmentCaptureState(message = strings.getString(R.string.env_cancelled))
                throw cancelled
            } catch (error: Exception) {
                captureState.value = EnvironmentCaptureState(message = getString(R.string.env_capture_failed, error.message ?: strings.getString(R.string.env_retry)), failed = true)
            } finally {
                captureState.value = captureState.value.copy(busy = false)
            }
        }
    }

    private fun exportEnvironment(name: String) {
        val appContext = requireContext().applicationContext
        lifecycleScope.launch {
            val profile = withContext(Dispatchers.IO) {
                runCatching { EnvironmentStore(appContext).load(name) }.getOrNull()
            }
            if (profile == null) {
                showToast(getString(R.string.environment_export_failed, getString(R.string.env_read)))
                return@launch
            }
            pendingExport = name to profile
            createEnvironmentDocument.launch("$name.json")
        }
    }

    private fun replayEnvironment(name: String) {
        val command = replayModel.environment(name) ?: return
        lifecycleScope.launch {
            command.join()
            if (!replayModel.state.value.failed && isAdded && arguments?.getBoolean("library") == true &&
                parentFragment !is com.system.location.service.ui.mock.RouteGalleryComposeFragment) findNavController().popBackStack()
        }
    }

    private fun deleteEnvironment(name: String) {
        val appContext = requireContext().applicationContext
        lifecycleScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                runCatching { EnvironmentStore(appContext).delete(name) }.getOrDefault(false)
            }
            refreshNames()
            showToast(
                if (deleted) getString(R.string.environment_deleted)
                else getString(R.string.environment_delete_failed),
            )
        }
    }

    private fun renameEnvironment(name: String, nextName: String) {
        val appContext = requireContext().applicationContext
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { EnvironmentStore(appContext).rename(name, nextName.trim()) }
            }
            refreshNames()
            result.onSuccess { showToast(getString(R.string.environment_renamed)) }
                .onFailure { showToast(getString(R.string.environment_rename_failed, it.message ?: "unknown")) }
        }
    }

    private fun editEnvironmentProfile(name: String) {
        findNavController().navigate(R.id.nav_environment_editor, Bundle().apply { putString("name", name) })
    }

    private fun applyConfigNowWithToast() {
        lifecycleScope.launch {
            val applied = withContext(Dispatchers.IO) {
                com.system.location.service.runtime.ScenarioRuntime.applyConfigNow()
            }
            showToast(if (applied) getString(R.string.env_applied) else getString(R.string.env_next))
        }
    }

    private fun showToast(message: String) {
        if (isAdded) Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun EnvironmentScreen(
    replayModel: com.system.location.service.ui.viewmodel.QuickReplayViewModel,
    library: EnvironmentLibraryState,
    onOpenLibrary: () -> Unit,
    onOpenSim: () -> Unit,
    onCapture: () -> Unit,
    onCreate: () -> Unit,
    capture: EnvironmentCaptureState,
    onCancelCapture: () -> Unit,
    onImport: () -> Unit,
    onImportFingerprint: () -> Unit,
    onApplyConfig: () -> Unit,
) {
    val context = LocalContext.current
    val revision = preferenceRevision()
    val apCount = remember(revision) { context.environmentApCount }
    val cellMode = remember(revision) { context.cellMode }
    val sourceMode = remember(revision) { context.environmentSourceMode }
    val fingerprintEnabled = remember(revision) { context.wifiFingerprintEnabled }
    var apDialog by rememberSaveable { mutableStateOf(false) }
    var apInput by rememberSaveable { mutableStateOf(apCount.toString()) }
    var cellDialog by rememberSaveable { mutableStateOf(false) }
    var sourceDialog by rememberSaveable { mutableStateOf(false) }

    fun apply() {
        onApplyConfig()
    }

    if (apDialog) {
        val apRangeMessage = stringResource(R.string.settings_environment_ap_range)
        AlertDialog(
            onDismissRequest = { apDialog = false },
            title = { Text(stringResource(R.string.environment_ap_title)) },
            text = {
                OutlinedTextField(
                    value = apInput,
                    onValueChange = { apInput = it.filter(Char::isDigit).take(1) },
                    singleLine = true,
                    label = { Text("3–8") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val count = apInput.toIntOrNull()
                    if (count == null || count !in 3..8) {
                        Toast.makeText(context, apRangeMessage, Toast.LENGTH_SHORT).show()
                    } else {
                        context.environmentApCount = count
                        apDialog = false
                        apply()
                    }
                }) { Text(stringResource(R.string.common_save)) }
            },
            dismissButton = { TextButton(onClick = { apDialog = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    ChoiceDialog(
        visible = cellDialog,
        title = stringResource(R.string.cell_mode_title),
        options = listOf("AUTO", "FULL_REPLAY", "NO_SIM_WIFI_ONLY", "LEGACY_CDMA"),
        selected = cellMode,
        label = { cellModeLabel(it) },
        onSelect = {
            context.cellMode = it
            cellDialog = false
            apply()
        },
        onDismiss = { cellDialog = false },
    )
    ChoiceDialog(
        visible = sourceDialog,
        title = stringResource(R.string.environment_source_title),
        options = listOf("AUTO", "PROCEDURAL", "REPLAY"),
        selected = sourceMode,
        label = { environmentSourceLabel(it) },
        onSelect = {
            context.environmentSourceMode = it
            sourceDialog = false
            apply()
        },
        onDismiss = { sourceDialog = false },
    )

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier.testTag("environment-settings"),
            contentPadding = PaddingValues(20.dp, 24.dp, 20.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "quick-replay") {
                com.system.location.service.ui.mock.QuickReplayCard(replayModel, satellite = false)
            }
            item {
                Text(
                    stringResource(R.string.environment_capture_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                EnvironmentCreationActions(onCreate, onCapture, onImport, capture, onCancelCapture)
            }
            item(key = "sim-environment") {
                val nearby by com.system.location.service.environment.NearbyCellsController.state.collectAsStateWithLifecycle()
                val enabled = context.sharedPrefs.getBoolean("carrierIdentityEnabled", false)
                val config = remember(revision) {
                    runCatching {
                        com.system.location.service.core.carrier.CarrierIdentityCodec.decode(
                            context.sharedPrefs.getString("carrierIdentityJson", "").orEmpty())
                    }.getOrNull()
                }
                val summary = config?.sims.orEmpty().filter { it.enabled }
                    .sortedBy { it.slot }.joinToString(" · ") { "SIM ${it.slot} ${it.carrierName}" }
                PortalSettingGroup(stringResource(R.string.env_sim), 2) { index, rowModifier ->
                    if (index == 0) PortalActionRow(
                        title = stringResource(R.string.env_dual),
                        subtitle = if (summary.isEmpty()) stringResource(R.string.env_sim_hint)
                            else summary,
                        onClick = onOpenSim,
                        status = if (!enabled) stringResource(R.string.env_disabled) else if (config?.mode ==
                            com.system.location.service.core.carrier.CarrierIdentityMode.PER_APP)
                            stringResource(R.string.env_per_app) else stringResource(R.string.env_global),
                        modifier = rowModifier,
                    ) else PortalActionRow(
                        title = stringResource(R.string.nearby_cells_title),
                        subtitle = stringResource(R.string.nearby_cells_settings_description),
                        status = stringResource(when (nearby.mode) {
                            com.system.location.service.environment.NearbyCellsController.Mode.AUTO ->
                                R.string.nearby_cells_status_auto
                            com.system.location.service.environment.NearbyCellsController.Mode.MANUAL ->
                                R.string.nearby_cells_status_manual
                            com.system.location.service.environment.NearbyCellsController.Mode.DISABLED ->
                                R.string.nearby_cells_status_off
                        }),
                        onClick = { showNearbyCellsPicker(context) },
                        modifier = rowModifier.testTag("nearby_cells_settings"),
                    )
                }
            }
            item {
                PortalSettingGroup(stringResource(R.string.env_library), 1) { _, rowModifier ->
                    PortalActionRow(stringResource(R.string.environment_list_action),
                        when {
                            library.loading -> stringResource(R.string.env_loading)
                            library.error != null -> stringResource(R.string.env_list_retry)
                            else -> stringResource(R.string.env_total, library.names.size)
                        }, onOpenLibrary, modifier = rowModifier)
                }
            }
            item {
                PortalSettingGroup(stringResource(R.string.settings_environment_fingerprint), 2) { index, rowModifier ->
                    when (index) {
                        0 -> PortalSwitchRow(
                            title = stringResource(R.string.wifi_fingerprint_enable),
                            subtitle = stringResource(R.string.env_backend),
                            status = stringResource(R.string.env_apply_live),
                            checked = fingerprintEnabled,
                            onCheckedChange = {
                                context.wifiFingerprintEnabled = it
                                onApplyConfig()
                            },
                            modifier = rowModifier,
                        )
                        1 -> PortalActionRow(stringResource(R.string.wifi_fingerprint_import),
                            stringResource(R.string.env_import_wifi), onImportFingerprint, modifier = rowModifier)
                    }
                }
            }
            item {
                PortalSettingGroup(stringResource(R.string.settings_environment_replay), 3) { index, rowModifier ->
                    when (index) {
                        0 -> PortalActionRow(
                            title = stringResource(R.string.environment_ap_value, apCount),
                            status = stringResource(R.string.env_apply_live),
                            onClick = { apInput = apCount.toString(); apDialog = true },
                            modifier = rowModifier,
                        )
                        1 -> PortalActionRow(
                            title = stringResource(R.string.cell_mode_value, cellModeLabel(cellMode)),
                            status = stringResource(R.string.env_apply_live),
                            onClick = { cellDialog = true },
                            modifier = rowModifier,
                        )
                        2 -> PortalActionRow(
                            title = stringResource(R.string.environment_source_value, environmentSourceLabel(sourceMode)),
                            status = stringResource(R.string.env_apply_live),
                            onClick = { sourceDialog = true },
                            modifier = rowModifier,
                        )
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.env_experiment),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item(key = "guise-recommendation") {
                GuiseRecommendation()
            }
        }
    }
}

@Composable
private fun GuiseRecommendation() {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme
    ListItem(
        supportingContent = { Text(stringResource(R.string.environment_guise_description)) },
        trailingContent = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
        colors = ListItemDefaults.colors(
            containerColor = colors.secondaryContainer,
            headlineColor = colors.onSecondaryContainer,
            supportingColor = colors.onSecondaryContainer,
            trailingIconColor = colors.onSecondaryContainer,
        ),
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(role = Role.Button) {
            try {
                uriHandler.openUri("https://github.com/Lecheeel/Guise/releases")
            } catch (_: IllegalArgumentException) {
                Toast.makeText(context, R.string.environment_guise_open_failed, Toast.LENGTH_SHORT).show()
            }
        },
    ) {
        Text(stringResource(R.string.environment_guise_action))
    }
}

@Composable
private fun ChoiceDialog(
    visible: Boolean,
    title: String,
    options: List<String>,
    selected: String,
    label: @Composable (String) -> String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    if (!visible) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    Row(
                        modifier = Modifier.fillMaxWidth().selectable(
                            selected = option == selected, role = Role.RadioButton,
                            onClick = { onSelect(option) },
                        ).padding(vertical = 8.dp),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(label(option), Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}

@Composable
internal fun cellModeLabel(value: String) = when (value) {
    "AUTO" -> stringResource(R.string.env_auto)
    "FULL_REPLAY" -> stringResource(R.string.env_full)
    "NO_SIM_WIFI_ONLY" -> stringResource(R.string.env_wifi_only)
    "LEGACY_CDMA" -> stringResource(R.string.env_cdma)
    else -> stringResource(R.string.env_mode_unknown, value)
}

@Composable
private fun environmentSourceLabel(value: String) = when (value) {
    "AUTO" -> stringResource(R.string.env_auto)
    "PROCEDURAL" -> stringResource(R.string.env_generate)
    "REPLAY" -> stringResource(R.string.env_saved_replay)
    else -> stringResource(R.string.env_source_unknown, value)
}
