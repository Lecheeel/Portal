package com.system.location.service.ui.runtime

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
import com.system.location.service.ui.displayLabel
import com.system.location.service.ui.displayStates
import com.system.location.service.data.repository.LibraryRepositories
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun RuntimeToolsSettings(onExport: () -> Unit, onOpenProbe: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    LaunchedEffect(Unit) { ScenarioRuntime.refreshDiagnostics() }
    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(selectedTabIndex = tab) {
            listOf("运行日志", "开发者工具").forEachIndexed { index, title ->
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
    var rebuilding by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PortalSettingGroup("工具", 4) { index, modifier ->
                when (index) {
                    0 -> PortalActionRow("系统开发者选项", "打开 Android 开发者选项", modifier = modifier, onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
                            .onFailure { Toast.makeText(context, "请手动打开系统设置中的开发者选项", Toast.LENGTH_LONG).show() }
                    })
                    1 -> PortalActionRow("重建 APP 定位通道", "运行中的 APP 模式可用", modifier = modifier,
                        enabled = !rebuilding && state.isActive && state.backend == BackendType.MOCK_PROVIDER,
                        onClick = {
                            rebuilding = true
                            scope.launch {
                                try {
                                    val success = ScenarioRuntime.rebuildMockProviders().await()
                                    Toast.makeText(context, if (success) "定位通道已重建" else "定位通道重建失败，请查看日志",
                                        Toast.LENGTH_SHORT).show()
                                } finally { rebuilding = false }
                            }
                        })
                    2 -> PortalActionRow("独立进程接收诊断", "检查系统返回给诊断进程的位置样本", modifier = modifier, onClick = onOpenProbe)
                    else -> PortalActionRow("刷新运行诊断", "重新读取后端能力与 Hook 状态", modifier = modifier,
                        onClick = { ScenarioRuntime.refreshDiagnostics() })
                }
            }
        }
        item { Text("运行状态", style = MaterialTheme.typography.titleMedium) }
        item { SelectionContainer { Text(runtimeDetails(state), style = MaterialTheme.typography.bodySmall) } }
        item { Text("后端能力", style = MaterialTheme.typography.titleMedium) }
        item {
            SelectionContainer {
                Text(state.capabilities.entries.joinToString("\n\n") { (capability, status) ->
                    "${capabilityLabel(capability)} · ${when (status.availability) {
                        Availability.AVAILABLE -> "可用"
                        Availability.REQUIRES_ACTION -> "需要设置"
                        Availability.UNAVAILABLE -> "不可用"
                        Availability.EXPERIMENTAL -> "实验性"
                    }}\n${status.reason}"
                }.ifBlank { "暂无能力诊断，请刷新后查看" }, style = MaterialTheme.typography.bodySmall)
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
            listOf("全部", "异常", "当前后端").forEachIndexed { index, label ->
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
                        if (lines.isEmpty()) item { Text("等待运行事件…", style = MaterialTheme.typography.bodySmall) }
                        items(lines) { line ->
                            Text(line, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                        }
                    }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("${visible.size} 条", style = MaterialTheme.typography.labelMedium)
            TextButton(enabled = lines.isNotEmpty(), onClick = {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(
                    ClipData.newPlainText("运行日志", lines.asReversed().joinToString("\n")))
                Toast.makeText(context, "已复制日志", Toast.LENGTH_SHORT).show()
            }) { Text("复制") }
            TextButton(onClick = { clearedAt = System.currentTimeMillis() }) { Text("清空当前视图") }
            TextButton(onClick = onExport) { Text("导出完整诊断") }
        }
    }
}

internal fun runtimeDetails(state: RuntimeState): String = buildString {
    val health = state.submissionHealth
    appendLine("提交 ${health.count} 次 · 最近间隔 ${health.lastGapMs.toLong()}ms · 最大间隔 ${health.maxGapMs.toLong()}ms")
    appendLine("最近耗时 ${health.lastLatencyMs.toLong()}ms · 最大耗时 ${health.maxLatencyMs.toLong()}ms · 延迟 ${health.delayedCount} 次")
    appendLine("提交成功不代表目标 App 已采用定位")
    appendLine("当前后端：${state.backend.name}\n状态：${state.displayLabel()}")
    appendLine("场景：${state.scenarioName ?: "未选择"}\n路线：${state.routeId ?: "—"}")
    state.sample?.let {
        appendLine(String.format(Locale.ROOT, "WGS84：%.6f, %.6f", it.latitude, it.longitude))
        appendLine(String.format(Locale.ROOT, "速度：%.2f km/h　进度：%.1f%%", it.speed * 3.6, state.progress * 100))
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

internal fun capabilityLabel(capability: Capability): String = when (capability) {
    Capability.STANDARD_MOCK -> "APP 模拟位置"
    Capability.XPOSED -> "系统 Hook"
    Capability.NATIVE -> "Native 扩展"
    Capability.GMS_FUSED -> "Google 融合定位"
    Capability.BACKGROUND_PLAYBACK -> "后台播放"
    Capability.PER_APP_SCENARIO -> "按应用分配场景"
    Capability.GNSS_INJECTION -> "GNSS 注入"
    Capability.SENSOR_SIMULATION -> "传感器模拟"
}
