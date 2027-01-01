package com.system.location.service.ui.home

import com.system.location.service.R
import androidx.compose.ui.res.stringResource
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
        title = { Text(stringResource(R.string.home_cell_title)) },
        text = {
            Column {
                when {
                    !consent -> Text(stringResource(R.string.home_cell_consent))
                    !ready -> Text(stringResource(R.string.home_cell_query))
                    else -> {
                        val generated = state.choices.count { it.modeled }
                        Text(stringResource(R.string.home_cell_count, state.choices.size - generated) + if (state.cached) stringResource(R.string.home_cached) else "")
                        if (generated > 0) Text(stringResource(R.string.home_generated, generated))
                        Text(stringResource(R.string.home_cell_auto))
                    }
                }
            }
        }, confirmButton = {
            if (!consent) TextButton(onClick = {
                prefs.edit().putBoolean(CELL_SUGGESTIONS, true).apply()
                consent = true
            }) { Text(stringResource(R.string.home_allow_query)) }
            else if (ready && state.choices.isNotEmpty()) TextButton(onClick = {
                request.answer.complete(StartCells.Action.ENABLE)
            }) { Text(stringResource(R.string.home_auto_start)) }
        }, dismissButton = {
            TextButton(onClick = {
                if (!consent) prefs.edit().putBoolean(CELL_SUGGESTIONS, false).apply()
                request.answer.complete(StartCells.Action.SKIP)
            }) { Text(if (consent) stringResource(R.string.home_skip) else stringResource(R.string.home_no_query)) }
        })
}
