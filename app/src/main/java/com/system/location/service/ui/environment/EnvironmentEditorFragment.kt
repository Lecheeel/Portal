package com.system.location.service.ui.environment

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.platform.LocalResources
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import com.system.location.service.ui.navigation.setPortalPageContent
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.fragment.findNavController
import com.system.location.service.R
import com.system.location.service.core.environment.*
import com.system.location.service.designsystem.components.PortalActionRow
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.designsystem.theme.PortalTheme


class EnvironmentEditorFragment : Fragment() {
    private val model by viewModels<EnvironmentEditorViewModel>()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setPortalPageContent(this@EnvironmentEditorFragment) {
                PortalTheme {
                    val state by model.state.collectAsStateWithLifecycle()
                    LaunchedEffect(state.saved) {
                        if (state.saved) findNavController().popBackStack()
                    }
                    val profile = state.profile
                    if (profile == null) {
                        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            TextButton(model::load, enabled = !state.busy) { Text(getString(R.string.env_reload)) }
                        }
                    } else EnvironmentProfileEditor(profile, state, model.originalName, model::update,
                        model::save, { findNavController().popBackStack() })
                }
            }
        }
}

@Composable
private fun EnvironmentProfileEditor(
    profile: EnvironmentProfile,
    state: EnvironmentEditorState,
    originalName: String,
    onUpdate: (EnvironmentProfile) -> Unit,
    onSave: (String, String, String, String) -> Unit,
    onBack: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(originalName) }
    var latitude by rememberSaveable { mutableStateOf(profile.origin?.latitude?.toString().orEmpty()) }
    var longitude by rememberSaveable { mutableStateOf(profile.origin?.longitude?.toString().orEmpty()) }
    var accuracy by rememberSaveable { mutableStateOf(profile.originAccuracyMeters?.toString().orEmpty()) }
    val strings = LocalResources.current
    var kind by rememberSaveable { mutableStateOf(EnvironmentDataKind.WIFI) }
    var editIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    val scroll = rememberLazyListState()
    val kindName = strings.getString(kind.labelRes)
    val labels = when (kind) {
        EnvironmentDataKind.WIFI -> profile.wifi.map { it.ssid to "${it.bssid} · ${it.rssi} dBm${if (it.connected) " · " + strings.getString(R.string.env_connected) else ""}" }
        EnvironmentDataKind.BLE -> profile.ble.map { it.name.ifBlank { strings.getString(R.string.env_beacon) } to "${it.address} · ${it.rssi} dBm" }
        EnvironmentDataKind.CELL -> profile.cells.map { "${it.type} · ${it.cellId}" to
            "${it.operatorNumeric ?: "${it.mcc}-${it.mnc}"} · ${it.rsrp} dBm${if (it.registered) " · " + strings.getString(R.string.env_registered) else ""}" }
        EnvironmentDataKind.CDMA -> profile.cdmaCells.map { "SID ${it.systemId} · BID ${it.baseStationId}" to
            "NID ${it.networkId}${if (it.registered) " · " + strings.getString(R.string.env_registered) else ""}" }
    }
    val limit = when (kind) {
        EnvironmentDataKind.WIFI -> EnvironmentProfile.MAX_WIFI
        EnvironmentDataKind.BLE -> EnvironmentProfile.MAX_BLE
        else -> EnvironmentProfile.MAX_CELLS
    }
    val count = if (kind == EnvironmentDataKind.CELL || kind == EnvironmentDataKind.CDMA)
        profile.cells.size + profile.cdmaCells.size else labels.size

    Box {
        if (editIndex == null) EnvironmentEditorPage(onBack, { Text(if (originalName.isBlank()) strings.getString(R.string.env_create) else strings.getString(R.string.env_edit)) }, text = {
            LazyColumn(Modifier.fillMaxSize(), state = scroll, verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 16.dp)) {
                item(key = "identity") {
                    PortalCard {
                        OutlinedTextField(name, { name = it }, label = { Text(strings.getString(R.string.env_name)) },
                            enabled = originalName.isBlank() && !state.busy, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            supportingText = { Text(strings.getString(R.string.env_filename)) })
                        Text(strings.getString(R.string.env_position), style = MaterialTheme.typography.titleSmall)
                        Text(strings.getString(R.string.env_position_hint),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(latitude, { latitude = it }, label = { Text(strings.getString(R.string.env_lat)) },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(longitude, { longitude = it }, label = { Text(strings.getString(R.string.env_lng)) },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(accuracy, { accuracy = it }, label = { Text(strings.getString(R.string.env_accuracy)) },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
                item(key = "kind") {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        EnvironmentDataKind.entries.forEach { option ->
                            FilterChip(kind == option, { kind = option }, label = { Text(strings.getString(option.labelRes)) })
                        }
                    }
                    Text(strings.getString(R.string.env_items, kindName, labels.size), style = MaterialTheme.typography.titleMedium)
                    Text(strings.getString(R.string.env_summary, profile.wifi.size, profile.ble.size, profile.cells.size + profile.cdmaCells.size),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                item(key = "add") {
                    OutlinedButton({ editIndex = -1 }, enabled = !state.busy && count < limit,
                        modifier = Modifier.fillMaxWidth()) { Text(strings.getString(R.string.env_add_kind, kindName)) }
                }
                if (labels.isEmpty()) item(key = "empty") {
                    Text(strings.getString(R.string.env_empty_kind, kindName), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(labels.size, key = { "${kind.name}-$it" }) { index ->
                    PortalCard {
                        PortalActionRow(labels[index].first, labels[index].second,
                            onClick = { editIndex = index })
                        TextButton(onClick = {
                            onUpdate(when (kind) {
                                EnvironmentDataKind.WIFI -> profile.copy(wifi = profile.wifi.filterIndexed { i, _ -> i != index })
                                EnvironmentDataKind.BLE -> profile.copy(ble = profile.ble.filterIndexed { i, _ -> i != index })
                                EnvironmentDataKind.CELL -> profile.copy(cells = profile.cells.filterIndexed { i, _ -> i != index })
                                EnvironmentDataKind.CDMA -> profile.copy(cdmaCells = profile.cdmaCells.filterIndexed { i, _ -> i != index })
                            })
                        }, enabled = !state.busy) {
                            Icon(painterResource(R.drawable.ic_portal_delete), null, Modifier.size(18.dp))
                            Text(strings.getString(R.string.common_remove), Modifier.padding(start = 6.dp))
                        }
                    }
                }
                state.error?.let { item(key = "error") { Text(it, color = MaterialTheme.colorScheme.error) } }
            }
        }, confirmButton = {
            if (state.busy) CircularProgressIndicator(Modifier.size(22.dp))
            TextButton({ onSave(name, latitude, longitude, accuracy) }, enabled = !state.busy) { Text(strings.getString(R.string.env_save)) }
        }, dismissButton = { TextButton(onBack, enabled = !state.busy) { Text(strings.getString(R.string.env_back)) } })

        editIndex?.let { index ->
            key(kind, index) {
                val close = { editIndex = null }
                fun apply(change: () -> EnvironmentProfile) {
                    onUpdate(change())
                    close()
                }
                when (kind) {
                    EnvironmentDataKind.WIFI -> EnvironmentWifiApPage(profile.wifi.getOrNull(index), close, { ap -> apply {
                        require(profile.wifi.withIndex().none { it.index != index && it.value.bssid.equals(ap.bssid, true) }) { strings.getString(R.string.env_bssid_exists) }
                        val list = profile.wifi.mapIndexed { i, old -> if (i == index) ap else if (ap.connected) old.copy(connected = false) else old }
                        profile.copy(wifi = if (index < 0) list + ap else list)
                    } })
                    EnvironmentDataKind.BLE -> EnvironmentBleBeaconPage(profile.ble.getOrNull(index), close, { beacon -> apply {
                        require(profile.ble.withIndex().none { it.index != index && it.value.address.equals(beacon.address, true) }) { strings.getString(R.string.env_bt_exists) }
                        profile.copy(ble = if (index < 0) profile.ble + beacon else profile.ble.mapIndexed { i, old -> if (i == index) beacon else old })
                    } })
                    EnvironmentDataKind.CELL -> EnvironmentCellTowerPage(profile.cells.getOrNull(index), close, { cell -> apply {
                        require(profile.cells.withIndex().none { it.index != index && it.value.let { old ->
                            old.type == cell.type && old.mcc == cell.mcc && old.mnc == cell.mnc && old.areaCode == cell.areaCode && old.cellId == cell.cellId
                        } }) { strings.getString(R.string.env_cell_exists) }
                        val list = profile.cells.mapIndexed { i, old -> if (i == index) cell else if (cell.registered) old.copy(registered = false) else old }
                        profile.copy(cells = if (index < 0) list + cell else list,
                            cdmaCells = if (cell.registered) profile.cdmaCells.map { it.copy(registered = false) } else profile.cdmaCells)
                    } })
                    EnvironmentDataKind.CDMA -> EnvironmentCdmaTowerPage(profile.cdmaCells.getOrNull(index), close, { cell -> apply {
                        require(profile.cdmaCells.withIndex().none { it.index != index && it.value.let { old ->
                            old.systemId == cell.systemId && old.networkId == cell.networkId && old.baseStationId == cell.baseStationId
                        } }) { strings.getString(R.string.env_cdma_exists) }
                        val list = profile.cdmaCells.mapIndexed { i, old -> if (i == index) cell else if (cell.registered) old.copy(registered = false) else old }
                        profile.copy(cdmaCells = if (index < 0) list + cell else list,
                            cells = if (cell.registered) profile.cells.map { it.copy(registered = false) } else profile.cells)
                    } })
                }

            }
        }
    }
}
