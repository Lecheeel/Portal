package com.system.location.service.ui.environment

import androidx.compose.ui.res.stringResource
import com.system.location.service.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.system.location.service.environment.CaptureData

@Composable
internal fun CapturePicker(initial: Set<CaptureData>, active: Boolean, loading: Boolean,
    onDismiss: () -> Unit, onStart: (Set<CaptureData>) -> Unit) {
    var selection by rememberSaveable { mutableStateOf(ArrayList(initial)) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.env_choose)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            CaptureData.entries.forEach { type ->
                val checked = type in selection
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) {
                    selection = ArrayList(selection).apply { if (it) add(type) else remove(type) }
                }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked, onCheckedChange = null)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(type.labelRes))
                }
            }
            TextButton(onClick = {
                selection = if (selection.size == CaptureData.entries.size) arrayListOf() else ArrayList(CaptureData.entries)
            }) { Text(if (selection.size == CaptureData.entries.size) stringResource(R.string.editor_clear) else stringResource(R.string.env_all)) }
            Text(stringResource(R.string.env_separate))
            if (active) Text(stringResource(R.string.env_stop), color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = {
        TextButton(onClick = { onStart(selection.toSet()) },
            enabled = !active && selection.isNotEmpty() && !(loading && CaptureData.GNSS in selection)) { Text(stringResource(R.string.env_begin)) }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } })
}
