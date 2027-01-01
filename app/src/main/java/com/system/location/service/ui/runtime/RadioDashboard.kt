package com.system.location.service.ui.runtime

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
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
    val strings = LocalResources.current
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
        !steps.enabled -> strings.getString(R.string.radio_off)
        steps.automatic -> strings.getString(R.string.radio_speed)
        else -> strings.getString(R.string.radio_steps, steps.manualStepsPerMinute)
    }
    val source = when (context.environmentSourceMode) {
        "REPLAY" -> when {
            replay == null -> strings.getString(R.string.radio_loading)
            counts == null -> strings.getString(R.string.radio_unavailable)
            else -> strings.getString(R.string.radio_replay)
        }
        "PROCEDURAL" -> strings.getString(R.string.radio_auto)
        else -> strings.getString(R.string.replay_auto)
    }
    val satelliteMode = when (satellite) {
        "OFF" -> strings.getString(R.string.radio_off)
        "REPLAY" -> strings.getString(R.string.radio_replay)
        else -> strings.getString(R.string.radio_generated)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 270.dp * LocalDensity.current.fontScale) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Reading(R.drawable.rocker_walk, strings.getString(R.string.radio_cadence), cadence)
                    Reading(R.drawable.ic_portal_satellite, strings.getString(R.string.simulation_satellite_tab), satelliteMode)
                }
            } else Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Reading(R.drawable.rocker_walk, strings.getString(R.string.radio_cadence), cadence, Modifier.weight(1f))
                VerticalDivider()
                Reading(R.drawable.ic_portal_satellite, strings.getString(R.string.simulation_satellite_tab), satelliteMode, Modifier.weight(1f))
            }
        }
        HorizontalDivider()
        SectionHeading(R.drawable.ic_home_layers, strings.getString(R.string.radio_wireless), source)
        val wifi = if (context.wifiFingerprintEnabled) strings.getString(R.string.radio_on) else strings.getString(R.string.replay_off)
        Column(Modifier.padding(start = 24.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Detail(strings.getString(R.string.radio_mode), cellModeLabel(context.cellMode))
            Detail(strings.getString(R.string.radio_wifi), wifi)
            if (counts != null) {
                Detail(strings.getString(R.string.radio_record), strings.getString(R.string.radio_counts, counts.cells, counts.wifi, counts.ble))
            } else if (context.environmentSourceMode != "REPLAY") {
                Detail(strings.getString(R.string.radio_grid), strings.getString(R.string.radio_count, context.environmentApCount))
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
    val context = LocalContext.current
    val strings = LocalResources.current
    val stations = state.applied?.cells.orEmpty()
    val status = when {
        state.mode == NearbyCellsController.Mode.DISABLED -> strings.getString(R.string.env_disabled)
        stations.isNotEmpty() -> strings.getString(R.string.radio_applied, stations.size)
        state.delivery == NearbyCellsController.Delivery.CELL_MODE_DISABLED -> strings.getString(R.string.radio_unsupported)
        state.delivery == NearbyCellsController.Delivery.FAILED -> strings.getString(R.string.radio_failed)
        state.delivery == NearbyCellsController.Delivery.WAITING -> strings.getString(R.string.radio_wait)
        state.loading -> strings.getString(R.string.radio_search)
        state.target == null -> null
        state.choices.isEmpty() -> if (state.issue == null) strings.getString(R.string.radio_empty) else strings.getString(R.string.radio_error)
        else -> strings.getString(R.string.radio_candidates, state.choices.size)
    }
    SectionHeading(R.drawable.rocker_cell_tower, strings.getString(R.string.radio_target), status)
    if (status == null) Text(strings.getString(R.string.radio_hint), Modifier.padding(start = 24.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val serving = stations.firstOrNull() ?: return
    val operator = serving.operatorName ?: serving.operatorNumeric ?: "${serving.mcc}/${serving.mnc}"
    val source = if (state.choices.any { it.id == state.selected && it.modeled }) " · " + strings.getString(R.string.radio_modeled) else ""
    Text("$operator · ${serving.type}$source", style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    var expanded by remember(stations) { mutableStateOf(false) }
    stations.take(if (expanded) stations.size else 3).forEach { tower ->
        Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (tower.registered) strings.getString(R.string.radio_main) else strings.getString(R.string.radio_neighbor), Modifier.weight(1f),
                color = if (tower.registered) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium)
            Text("ID ${tower.cellId}", Modifier.weight(2f), style = MaterialTheme.typography.bodySmall)
            Text("TAC ${tower.areaCode}", Modifier.weight(1.5f), style = MaterialTheme.typography.bodySmall)
        }
    }
    if (stations.size > 3) TextButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) strings.getString(R.string.radio_less) else strings.getString(R.string.radio_more, stations.size))
        Icon(painterResource(if (expanded) R.drawable.baseline_keyboard_arrow_up_24
            else R.drawable.baseline_keyboard_arrow_down_24), null, Modifier.size(20.dp))
    }
}

private data class RadioCounts(val cells: Int, val wifi: Int, val ble: Int)
