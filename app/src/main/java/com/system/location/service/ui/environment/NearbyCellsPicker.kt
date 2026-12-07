package com.system.location.service.ui.environment

import android.content.Context
import android.view.WindowManager
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.R
import com.system.location.service.core.environment.CellType
import com.system.location.service.environment.NearbyCellsController
import com.system.location.service.environment.NearbyLookupIssue
import com.system.location.service.environment.OpenCellIdKeySettings
import com.system.location.service.environment.OpenCellIdKeySource
import com.system.location.service.ui.PortalDialog
import com.system.location.service.ui.PortalDialogContent
import kotlinx.coroutines.launch

internal fun showNearbyCellsPicker(context: Context, overlay: Boolean = false): PortalDialog {
    val dialog = PortalDialog(context, overlay)
    dialog.content {
        NearbyCellsPicker(manageKey = !overlay, onDismiss = dialog::dismiss,
            secure = { enabled ->
                if (enabled) dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else dialog.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            })
    }
    dialog.show()
    return dialog
}

@Composable
private fun NearbyCellsPicker(manageKey: Boolean, onDismiss: () -> Unit, secure: (Boolean) -> Unit) {
    val model = NearbyCellsController
    val state by model.state.collectAsStateWithLifecycle()
    var editKey by remember { mutableStateOf(false) }
    var showList by remember { mutableStateOf(manageKey) }
    DisposableEffect(Unit) {
        model.openPicker()
        onDispose(model::closePicker)
    }
    if (editKey) {
        DisposableEffect(Unit) {
            secure(true)
            onDispose { secure(false) }
        }
        OpenCellIdKeyEditor { editKey = false }
        return
    }
    val uri = LocalUriHandler.current
    PortalDialogContent(stringResource(R.string.nearby_cells_title), body = {
        PickerStatus(state)
        if (manageKey) state.target?.let {
            Text(stringResource(R.string.nearby_cells_target, it.latitude, it.longitude),
                style = MaterialTheme.typography.labelMedium)
        }
        CellRadioRow(stringResource(R.string.nearby_cells_off),
            state.mode == NearbyCellsController.Mode.DISABLED) { model.chooseMode(NearbyCellsController.Mode.DISABLED) }
        CellRadioRow(stringResource(R.string.nearby_cells_auto),
            state.mode == NearbyCellsController.Mode.AUTO) { model.chooseMode(NearbyCellsController.Mode.AUTO) }
        if (showList) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(state.supplementNr, role = Role.Switch, onValueChange = model::supplementNr),
            verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.nearby_cells_supplement), Modifier.weight(1f))
            Switch(state.supplementNr, onCheckedChange = null)
        }
        when {
            state.target == null -> Text(stringResource(R.string.nearby_cells_no_target))
            state.loading -> Text(stringResource(R.string.nearby_cells_loading))
            state.issue != null -> Text(stringResource(lookupMessage(state.issue, state.lookupKeySource)))
            state.choices.isEmpty() -> Text(stringResource(R.string.nearby_cells_empty))
        }
        if (state.cached) Text(stringResource(R.string.nearby_cells_cached), style = MaterialTheme.typography.labelMedium)
        if (state.choices.any { !it.modeled }) {
            TextButton(onClick = { uri.openUri("https://opencellid.org/") }) {
                Text(stringResource(R.string.nearby_cells_attribution))
            }
        }
        if (!manageKey && (showList || state.choices.isNotEmpty())) {
            OutlinedButton(onClick = { showList = !showList }, modifier = Modifier.fillMaxWidth()
                .testTag("nearby_cells_manual_toggle")) {
                Text(stringResource(if (showList) R.string.nearby_cells_hide_candidates
                    else R.string.nearby_cells_choose_manual))
            }
        }
        if (showList) state.choices.forEach { choice ->
            val source = if (choice.modeled) stringResource(R.string.nearby_cells_modeled)
                else stringResource(R.string.nearby_cells_database, requireNotNull(choice.distanceMeters))
            val radio = if (choice.cell.type == CellType.NR) "5G NR" else "4G LTE"
            val plmn = choice.cell.operatorNumeric ?: "${choice.cell.mcc}/${choice.cell.mnc}"
            CellRadioRow(stringResource(R.string.nearby_cells_row, choice.cell.operatorName ?: plmn, radio),
                state.mode == NearbyCellsController.Mode.MANUAL && state.selected == choice.id,
                stringResource(R.string.nearby_cells_row_details, plmn, choice.cell.cellId, source),
                modifier = Modifier.testTag("nearby_cell_${choice.id}")) {
                model.chooseCell(choice.id)
                if (!manageKey) showList = false
            }
        }
    }, buttons = {
        if (manageKey) TextButton(onClick = { editKey = true }) { Text(stringResource(R.string.nearby_cells_key)) }
        if (state.issue != null || state.delivery == NearbyCellsController.Delivery.FAILED) {
            TextButton(onClick = model::retry) { Text(stringResource(R.string.nearby_cells_retry)) }
        }
        TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) }
    })
}

@Composable
private fun PickerStatus(state: NearbyCellsController.UiState) {
    val chosen = state.choices.firstOrNull { it.id == state.selected }
    if (chosen != null) {
        val radio = if (chosen.modeled) stringResource(R.string.nearby_cells_modeled)
            else if (chosen.cell.type == CellType.NR) "5G NR" else "4G LTE"
        val operator = chosen.cell.operatorName ?: chosen.cell.operatorNumeric.orEmpty()
        val mode = stringResource(if (state.mode == NearbyCellsController.Mode.AUTO)
            R.string.nearby_cells_status_auto else R.string.nearby_cells_status_manual)
        val status = stringResource(if (state.delivery == NearbyCellsController.Delivery.APPLIED)
            R.string.nearby_cells_current else R.string.nearby_cells_selected)
        Text(stringResource(R.string.nearby_cells_serving_summary, status, mode, operator, radio),
            modifier = Modifier.testTag("nearby_cells_serving_summary"),
            style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.nearby_cells_serving_details,
            chosen.cell.operatorNumeric.orEmpty(), chosen.cell.cellId),
            style = MaterialTheme.typography.bodySmall)
    }
    val message = when {
        state.delivery == NearbyCellsController.Delivery.CELL_MODE_DISABLED ->
            R.string.nearby_cells_mode_unavailable
        state.mode == NearbyCellsController.Mode.MANUAL && state.selected == null && !state.loading ->
            R.string.nearby_cells_manual_unavailable
        chosen == null -> null
        else -> when (state.delivery) {
            NearbyCellsController.Delivery.APPLIED -> R.string.nearby_cells_applied
            NearbyCellsController.Delivery.FAILED -> R.string.nearby_cells_apply_failed
            NearbyCellsController.Delivery.WAITING -> R.string.nearby_cells_applying
            NearbyCellsController.Delivery.PREVIEW -> R.string.nearby_cells_preview
            NearbyCellsController.Delivery.CELL_MODE_DISABLED -> R.string.nearby_cells_mode_unavailable
        }
    }
    message?.let { Text(stringResource(it), style = MaterialTheme.typography.labelMedium) }
}

@Composable
private fun CellRadioRow(title: String, selected: Boolean, detail: String? = null,
    modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = null, modifier = Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(title)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun OpenCellIdKeyEditor(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val activeSource by produceState<OpenCellIdKeySource?>(null) {
        value = NearbyCellsController.keySource()
    }
    var input by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun save(value: String) {
        saving = true
        scope.launch {
            if (NearbyCellsController.saveKey(value)) onDismiss()
            else { failed = true; saving = false }
        }
    }
    PortalDialogContent(stringResource(R.string.nearby_cells_key), stringResource(R.string.nearby_cells_key_explanation),
        body = {
            activeSource?.let {
                Text(stringResource(if (it == OpenCellIdKeySource.CUSTOM) R.string.nearby_cells_key_custom_active
                    else R.string.nearby_cells_key_builtin_active),
                    modifier = Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
            }
            OutlinedTextField(input, { input = it.take(256); failed = false }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.nearby_cells_key_custom)) }, enabled = !saving,
                isError = failed, singleLine = true, visualTransformation = PasswordVisualTransformation())
            if (failed) Text(stringResource(R.string.nearby_cells_key_failed))
            TextButton(onClick = { uri.openUri("https://opencellid.org/") }) {
                Text(stringResource(R.string.nearby_cells_key_site))
            }
        }, buttons = {
            if (activeSource == OpenCellIdKeySource.CUSTOM) {
                TextButton(onClick = { save("") }, enabled = !saving) {
                    Text(stringResource(if (OpenCellIdKeySettings.hasBuiltInKey)
                        R.string.nearby_cells_key_builtin_restore else R.string.nearby_cells_key_remove))
                }
            }
            TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(android.R.string.cancel)) }
            TextButton(onClick = { save(input) }, enabled = input.isNotBlank() && !saving) {
                Text(stringResource(R.string.nearby_cells_key_save))
            }
        })
}

internal fun lookupMessage(issue: NearbyLookupIssue?, source: OpenCellIdKeySource?) = when (issue) {
    NearbyLookupIssue.KEY_REQUIRED -> R.string.nearby_cells_need_key
    NearbyLookupIssue.ACCESS_DENIED -> if (source == OpenCellIdKeySource.BUILT_IN)
        R.string.nearby_cells_builtin_denied else R.string.nearby_cells_key_denied
    NearbyLookupIssue.QUOTA -> if (source == OpenCellIdKeySource.BUILT_IN)
        R.string.nearby_cells_builtin_quota else R.string.nearby_cells_quota
    NearbyLookupIssue.BAD_RESPONSE -> R.string.nearby_cells_bad_response
    NearbyLookupIssue.NETWORK, null -> R.string.nearby_cells_network_error
}
