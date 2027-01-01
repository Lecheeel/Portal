package com.system.location.service.ui.runtime

import android.content.Context
import com.system.location.service.R
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.core.backend.Availability
import com.system.location.service.core.backend.Capability
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.runtime.DiagnosticEvent
import com.system.location.service.core.runtime.RuntimeState
import com.system.location.service.designsystem.components.PortalActionRow
import com.system.location.service.designsystem.components.PortalSettingGroup
import com.system.location.service.runtime.ScenarioRuntime
import com.system.location.service.ui.labelRes
import com.system.location.service.ui.displayStates
import com.system.location.service.data.repository.LibraryRepositories
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun RuntimeToolsSettings(onExport: () -> Unit, onOpenProbe: () -> Unit) {
    val context = LocalContext.current
    val strings = LocalResources.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    LaunchedEffect(Unit) { ScenarioRuntime.refreshDiagnostics() }
    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tab) {
            listOf(strings.getString(R.string.diagnostic_logs), strings.getString(R.string.runtime_developer_title)).forEachIndexed { index, title ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(title) })
            }
        }
        holder.SaveableStateProvider(tab) {
            if (tab == 0) LogConsole(onExport) else DeveloperTools(onOpenProbe)
        }
    }
}

@Composable
private fun DeveloperTools(onOpenProbe: () -> Unit) {
    val state by remember { ScenarioRuntime.state.displayStates() }
        .collectAsStateWithLifecycle(initialValue = remember { ScenarioRuntime.state.value })
    val context = LocalContext.current
    val strings = LocalResources.current
    var rebuilding by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PortalSettingGroup(strings.getString(R.string.diagnostic_tools), 4) { index, modifier ->
                when (index) {
                    0 -> PortalActionRow(strings.getString(R.string.diagnostic_developer), strings.getString(R.string.diagnostic_developer_desc), modifier = modifier, onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                            .onFailure { Toast.makeText(context, strings.getString(R.string.diagnostic_developer_manual), Toast.LENGTH_LONG).show() }
                    })
                    1 -> PortalActionRow(strings.getString(R.string.diagnostic_rebuild), strings.getString(R.string.diagnostic_rebuild_hint), modifier = modifier,
                        enabled = !rebuilding && state.isActive && state.backend == BackendType.MOCK_PROVIDER,
                        onClick = {
                            rebuilding = true
                            scope.launch {
                                try {
                                    val success = ScenarioRuntime.rebuildMockProviders().await()
                                    Toast.makeText(context, if (success) strings.getString(R.string.diagnostic_rebuilt) else strings.getString(R.string.diagnostic_rebuild_error),
                                        Toast.LENGTH_SHORT).show()
                                } finally { rebuilding = false }
                            }
                        })
                    2 -> PortalActionRow(strings.getString(R.string.probe_title), strings.getString(R.string.diagnostic_probe_hint), modifier = modifier, onClick = onOpenProbe)
                    else -> PortalActionRow(strings.getString(R.string.diagnostic_refresh), strings.getString(R.string.diagnostic_refresh_hint), modifier = modifier,
                        onClick = { ScenarioRuntime.refreshDiagnostics() })
                }
            }
        }
        item { Text(strings.getString(R.string.diagnostic_state), style = MaterialTheme.typography.titleMedium) }
        item { SelectionContainer { Text(runtimeDetails(context, state), style = MaterialTheme.typography.bodySmall) } }
        item { Text(strings.getString(R.string.diagnostic_capabilities), style = MaterialTheme.typography.titleMedium) }
        item {
            SelectionContainer {
                Text(state.capabilities.entries.joinToString("\n\n") { (capability, status) ->
                    "${strings.getString(capabilityLabel(capability))} · ${when (status.availability) {
                        Availability.AVAILABLE -> strings.getString(R.string.diagnostic_available)
                        Availability.REQUIRES_ACTION -> strings.getString(R.string.diagnostic_setup)
                        Availability.UNAVAILABLE -> strings.getString(R.string.diagnostic_unavailable)
                        Availability.EXPERIMENTAL -> strings.getString(R.string.diagnostic_experiment)
                    }}\n${status.reason}"
                }.ifBlank { strings.getString(R.string.diagnostic_empty) }, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun LogConsole(onExport: () -> Unit) {
    val runtime = ScenarioRuntime.state.collectAsStateWithLifecycle()
    val backend by remember(runtime) { derivedStateOf { runtime.value.backend } }
    val events by ScenarioRuntime.diagnostics.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val strings = LocalResources.current
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var clearedAt by rememberSaveable { mutableLongStateOf(0L) }
    val visible = remember(events, filter, clearedAt, backend) {
        visibleRuntimeEvents(events, clearedAt, filter, backend)
    }
    val formatter = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()) }
    val migrations = remember { LibraryRepositories.migrationIssues() }
    val lines = remember(visible, formatter, migrations, clearedAt) {
        buildList {
            visible.forEach { add(formatEvent(it, formatter)) }
            if (clearedAt == 0L && migrations.isNotEmpty()) add("[library] ${migrations.joinToString("; ")}")
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(strings.getString(R.string.diagnostic_all), strings.getString(R.string.diagnostic_errors), strings.getString(R.string.diagnostic_current)).forEachIndexed { index, label ->
                FilterChip(selected = filter == index, onClick = { filter = index }, label = { Text(label) })
            }
        }
        Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFF13171B), contentColor = Color(0xFFE0E6ED),
            modifier = Modifier.fillMaxWidth().weight(1f)) {
            key(filter, clearedAt) {
                SelectionContainer {
                    LazyColumn(reverseLayout = true, contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp, androidx.compose.ui.Alignment.Top),
                        modifier = Modifier.fillMaxSize().testTag("runtime-log-console")) {
                        if (lines.isEmpty()) item { Text(strings.getString(R.string.diagnostic_wait), style = MaterialTheme.typography.bodySmall) }
                        items(lines) { line ->
                            Text(line, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                        }
                    }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(strings.getString(R.string.diagnostic_count, visible.size), style = MaterialTheme.typography.labelMedium)
            TextButton(enabled = lines.isNotEmpty(), onClick = {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                    ClipData.newPlainText(strings.getString(R.string.diagnostic_logs), lines.asReversed().joinToString("\n")))
                Toast.makeText(context, strings.getString(R.string.diagnostic_copied), Toast.LENGTH_SHORT).show()
            }) { Text(strings.getString(R.string.common_copy)) }
            TextButton(onClick = { clearedAt = System.currentTimeMillis() }) { Text(strings.getString(R.string.diagnostic_clear)) }
            TextButton(onClick = onExport) { Text(strings.getString(R.string.diagnostic_export)) }
        }
    }
}

internal fun runtimeDetails(context: Context, state: RuntimeState): String = buildString {
    val health = state.submissionHealth
    appendLine(context.getString(R.string.diagnostic_intervals, health.count,
        health.lastGapMs.toLong(), health.maxGapMs.toLong()))
    appendLine(context.getString(R.string.diagnostic_latency, health.lastLatencyMs.toLong(),
        health.maxLatencyMs.toLong(), health.delayedCount))
    appendLine(context.getString(R.string.diagnostic_limit))
    appendLine(context.getString(R.string.diagnostic_backend, state.backend.name, context.getString(state.labelRes())))
    appendLine(context.getString(R.string.diagnostic_scenario,
        state.scenarioName ?: context.getString(R.string.common_none_selected), state.routeId ?: "—"))
    state.sample?.let {
        appendLine(String.format(Locale.ROOT, "WGS84: %.6f, %.6f", it.latitude, it.longitude))
        appendLine(context.getString(R.string.diagnostic_speed, it.speed * 3.6, state.progress * 100))
    }
    state.error?.let { appendLine("${it.stage}\n${it.reason}\n${it.suggestion}") }
}

internal fun visibleRuntimeEvents(events: List<DiagnosticEvent>, clearedAt: Long, filter: Int, backend: BackendType) =
    events.filter { event -> event.timestamp > clearedAt && when (filter) {
        1 -> event.result in setOf("FAILED", "ERROR", "REQUIRES_ACTION", "UNAVAILABLE")
        2 -> event.backend == backend
        else -> true
    } }.asReversed()

internal fun formatEvent(event: DiagnosticEvent, formatter: SimpleDateFormat): String =
    "${formatter.format(Date(event.timestamp))} [${event.backend.name}] ${event.result}/${event.stage}: ${event.reason}" +
        if (event.suggestion.isBlank()) "" else " | ${event.suggestion}"

internal fun capabilityLabel(capability: Capability): Int = when (capability) {
    Capability.STANDARD_MOCK -> R.string.capability_mock
    Capability.XPOSED -> R.string.capability_system
    Capability.NATIVE -> R.string.capability_native
    Capability.GMS_FUSED -> R.string.capability_google
    Capability.BACKGROUND_PLAYBACK -> R.string.capability_playback
    Capability.PER_APP_SCENARIO -> R.string.capability_per_app
    Capability.GNSS_INJECTION -> R.string.capability_gnss
    Capability.SENSOR_SIMULATION -> R.string.capability_sensors
}
