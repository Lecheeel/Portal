package com.system.location.service.ui.home

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.environment.CellMode
import com.system.location.service.core.environment.NearbyCellArea
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.environment.NearbyCellsController
import com.system.location.service.ext.cellMode
import com.system.location.service.ext.environmentSourceMode
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.runtime.ScenarioRuntime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

internal const val CELL_SUGGESTIONS = "startCellSuggestions"

internal fun canSuggestCells(backend: BackendType, source: String, cellMode: String,
    selected: NearbyCellsController.Mode): Boolean = backend != BackendType.MOCK_PROVIDER &&
    source != "REPLAY" && selected == NearbyCellsController.Mode.DISABLED &&
    cellMode != CellMode.NO_SIM_WIFI_ONLY.name && cellMode != CellMode.LEGACY_CDMA.name

internal class StartCells(val point: Wgs84) {
    enum class Action { CANCEL, SKIP, ENABLE }
    val answer = CompletableDeferred<Action>()

    fun needed(context: Context) = !ScenarioRuntime.state.value.isActive &&
        context.sharedPrefs.getBoolean(CELL_SUGGESTIONS, true) &&
        canSuggestCells(ScenarioRuntime.state.value.backend, context.environmentSourceMode,
            context.cellMode, NearbyCellsController.state.value.mode)
}

@Composable
internal fun StartCellDialog(request: StartCells) {
    val prefs = LocalContext.current.sharedPrefs
    var consent by remember(request) { mutableStateOf(prefs.contains(CELL_SUGGESTIONS)) }
    val state by NearbyCellsController.state.collectAsStateWithLifecycle()
    val area = remember(request) { NearbyCellArea.at(request.point) }
    val ready = state.target?.let { it in area } == true && !state.loading
    if (consent) {
        DisposableEffect(request) {
            NearbyCellsController.setTarget(request.point)
            NearbyCellsController.openPicker()
            onDispose { NearbyCellsController.closePicker() }
        }
        LaunchedEffect(request, ready) {
            if (!ready) delay(4500)
            if (!ready || state.choices.isEmpty()) request.answer.complete(StartCells.Action.SKIP)
        }
    }
    AlertDialog(onDismissRequest = { request.answer.complete(StartCells.Action.CANCEL) },
        title = { Text("目标地点附近的基站") },
        text = {
            Column {
                when {
                    !consent -> Text("允许在开始模拟时向 OpenCelliD 查询目标区域？有结果时会先询问是否使用。可在设置中关闭。")
                    !ready -> Text("正在查询…可直接跳过，继续启动模拟。")
                    else -> {
                        val generated = state.choices.count { it.modeled }
                        Text("查询到 ${state.choices.size - generated} 个小区" + if (state.cached) "（缓存）" else "")
                        if (generated > 0) Text("另有 $generated 个生成的小区，非实测数据。")
                        Text("开启自动选择后，后续模拟也会使用附近基站。可在设置 → 系统与环境模拟 → 环境与回放中关闭。")
                    }
                }
            }
        }, confirmButton = {
            if (!consent) TextButton(onClick = {
                prefs.edit().putBoolean(CELL_SUGGESTIONS, true).apply()
                consent = true
            }) { Text("允许查询") }
            else if (ready && state.choices.isNotEmpty()) TextButton(onClick = {
                request.answer.complete(StartCells.Action.ENABLE)
            }) { Text("开启自动选择并启动") }
        }, dismissButton = {
            TextButton(onClick = {
                if (!consent) prefs.edit().putBoolean(CELL_SUGGESTIONS, false).apply()
                request.answer.complete(StartCells.Action.SKIP)
            }) { Text(if (consent) "跳过并启动" else "不查询，直接启动") }
        })
}
