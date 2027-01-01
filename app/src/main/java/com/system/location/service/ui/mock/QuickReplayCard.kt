package com.system.location.service.ui.mock

import com.system.location.service.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.gnss.GnssSimulationMode
import com.system.location.service.designsystem.components.PortalActionRow
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.designsystem.components.PortalSectionTitle
import com.system.location.service.designsystem.theme.PortalSpacing
import com.system.location.service.ext.environmentSourceMode
import com.system.location.service.ext.mockWifiEnabled
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.gnss.gnssReplayOnStart
import com.system.location.service.gnss.replayEnvironmentName
import com.system.location.service.runtime.ScenarioRuntime
import com.system.location.service.ui.preferenceRevision
import com.system.location.service.ui.viewmodel.QuickReplayViewModel
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch

/** Selection immediately saves and applies; all entry points share the activity-owned command. */
@Composable
internal fun QuickReplayCard(
    model: QuickReplayViewModel,
    environment: Boolean = true,
    satellite: Boolean = true,
    onManage: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val strings = LocalResources.current
    val scope = rememberCoroutineScope()
    val revision = preferenceRevision()
    val state by model.state.collectAsStateWithLifecycle()
    val runtime by ScenarioRuntime.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(model, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            model.refresh()
            awaitCancellation()
        }
    }
    val environmentLabel = remember(revision) {
        when {
            context.environmentSourceMode == "REPLAY" -> context.replayEnvironmentName.ifEmpty { strings.getString(R.string.replay_selected) }
            context.environmentSourceMode == "PROCEDURAL" -> strings.getString(R.string.replay_procedural)
            else -> strings.getString(R.string.replay_auto)
        }
    }
    val satelliteLabelRes = remember(revision) {
        if (!context.gnssReplayOnStart) R.string.replay_off
        else when (context.sharedPrefs.getString("gnssSimulationMode", "AUTONOMOUS")) {
            "REPLAY" -> R.string.replay_recent
            "AUTO" -> R.string.replay_auto
            "OFF" -> R.string.replay_off
            else -> R.string.replay_sky
        }
    }
    val satelliteLabel = strings.getString(satelliteLabelRes)
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    PortalCard {
        Column(verticalArrangement = Arrangement.spacedBy(PortalSpacing.sm)) {
            PortalSectionTitle(strings.getString(R.string.replay_title))
            if (state.busy || state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (environment) Box {
                PortalActionRow(strings.getString(R.string.replay_environment), environmentLabel, { picker = "environment" }, enabled = !state.busy && runtime.backend != BackendType.MOCK_PROVIDER)
                DropdownMenu(expanded = picker == "environment", onDismissRequest = { picker = null }) {
                    DropdownMenuItem(text = { Text(strings.getString(R.string.replay_disable_environment)) }, onClick = { picker = null; model.disableEnvironment() })
                    DropdownMenuItem(text = { Text(strings.getString(R.string.replay_procedural)) }, onClick = { picker = null; model.environment("") })
                    state.names.forEach { name ->
                        DropdownMenuItem(text = { Text(name) }, onClick = { picker = null; model.environment(name) })
                    }
                    if (state.names.isEmpty() && !state.loading) DropdownMenuItem(text = { Text(strings.getString(R.string.replay_no_environments)) }, onClick = {}, enabled = false)
                    DropdownMenuItem(text = { Text(strings.getString(R.string.replay_refresh)) }, onClick = { picker = null; scope.launch { model.refresh() } })
                }
            }
            if (satellite) Box {
                PortalActionRow(strings.getString(R.string.replay_satellites), satelliteLabel, { picker = "satellite" }, enabled = !state.busy && runtime.backend != BackendType.MOCK_PROVIDER)
                DropdownMenu(expanded = picker == "satellite", onDismissRequest = { picker = null }) {
                    DropdownMenuItem(text = { Text(strings.getString(R.string.replay_disable_satellites)) }, onClick = { picker = null; model.satellite(null) })
                    DropdownMenuItem(text = { Text(strings.getString(R.string.replay_sky_hint)) }, onClick = { picker = null; model.satellite(GnssSimulationMode.AUTONOMOUS) })
                    DropdownMenuItem(text = { Text(strings.getString(R.string.replay_recent)) }, onClick = { picker = null; model.satellite(GnssSimulationMode.REPLAY) })
                }
            }
            Text(
                if (runtime.backend == BackendType.MOCK_PROVIDER) strings.getString(R.string.replay_system_hint)
                else if (runtime.isActive) strings.getString(R.string.replay_apply_now) else strings.getString(R.string.replay_apply_later),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (environment && context.environmentSourceMode == "REPLAY" && context.mockWifiEnabled) {
                Text(strings.getString(R.string.replay_area), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (satellite && satelliteLabelRes == R.string.replay_recent) Text(strings.getString(R.string.replay_capture_hint),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (runtime.isActive && runtime.backend != BackendType.MOCK_PROVIDER) Button(
                onClick = model::replay, enabled = !state.busy, modifier = Modifier.fillMaxWidth(),
            ) { Text(strings.getString(R.string.replay_now)) }
            onManage?.let { PortalActionRow(strings.getString(R.string.replay_manage), onClick = it) }
            state.message?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                color = if (state.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
            if (state.failed && !state.busy) {
                TextButton(onClick = { scope.launch { model.refresh() } }) { Text(strings.getString(R.string.nearby_cells_retry)) }
            }
        }
    }
}
