package com.system.location.service.ui.environment

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.system.location.service.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.designsystem.components.PortalActionRow
import com.system.location.service.designsystem.components.PortalSettingGroup

internal data class EnvironmentLibraryState(
    val names: List<String> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
)


@Composable
internal fun EnvironmentLibraryScreen(
    state: EnvironmentLibraryState,
    onRetry: () -> Unit,
    onExport: (String) -> Unit,
    onReplay: (String) -> Unit,
    onDelete: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onEditProfile: (String) -> Unit,
    onCreate: () -> Unit,
    onCapture: () -> Unit,
    onImport: () -> Unit,
    capture: EnvironmentCaptureState,
    onCancelCapture: () -> Unit,
    replayStatus: String? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var action by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    var nameInput by rememberSaveable { mutableStateOf("") }
    val visible = remember(state.names, query) { state.names.filter { it.contains(query, true) } }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            EnvironmentCreationActions(onCreate, onCapture, onImport, capture, onCancelCapture)
            replayStatus?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.env_search)) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(when {
                state.loading -> stringResource(R.string.env_loading)
                state.error != null -> stringResource(R.string.env_error)
                else -> stringResource(R.string.env_count, state.names.size)
            },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    state.loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    state.error != null -> item {
                        Text(state.error, color = MaterialTheme.colorScheme.error)
                        TextButton(onRetry) { Text(stringResource(R.string.env_reload)) }
                    }
                    state.names.isEmpty() -> item {
                        Icon(painterResource(R.drawable.ic_portal_info), contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                        Text(stringResource(R.string.env_empty))
                        Text(stringResource(R.string.env_hint), style = MaterialTheme.typography.bodyMedium)
                    }
                    visible.isEmpty() -> item {
                        Icon(painterResource(R.drawable.ic_portal_info), contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                        Text(stringResource(R.string.env_no_matches))
                    }
                    else -> items(visible, key = { it }) { name ->
                        PortalActionRow(name, onClick = { action = name })
                    }
                }
            }
        }
    }
    val full = com.system.location.service.runtime.ScenarioRuntime.state.collectAsStateWithLifecycle().value.backend !=
        com.system.location.service.core.backend.BackendType.MOCK_PROVIDER
    action?.let { name ->
        AlertDialog(onDismissRequest = { action = null }, title = { Text(name) }, text = {
            PortalSettingGroup(stringResource(R.string.env_actions), 5) { index, modifier ->
                when (index) {
                    0 -> PortalActionRow(stringResource(R.string.env_replay), enabled = full, status = if (full) null else stringResource(R.string.env_system), onClick = { action = null; onReplay(name) }, modifier = modifier)
                    1 -> PortalActionRow(stringResource(R.string.env_export), onClick = { action = null; onExport(name) }, modifier = modifier)
                    2 -> PortalActionRow(stringResource(R.string.env_edit), onClick = { action = null; onEditProfile(name) }, modifier = modifier)
                    3 -> PortalActionRow(stringResource(R.string.library_rename), onClick = { action = null; renaming = name; nameInput = name }, modifier = modifier)
                    4 -> PortalActionRow(stringResource(R.string.library_delete), onClick = { action = null; deleting = name }, modifier = modifier,
                        leadingContent = {
                            Icon(painterResource(R.drawable.ic_portal_delete), contentDescription = null,
                                tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(24.dp))
                        })
                }
            }
        }, confirmButton = { TextButton({ action = null }) { Text(stringResource(R.string.common_cancel)) } })
    }
    deleting?.let { name ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.env_delete)) },
            text = { Text(stringResource(R.string.env_delete_hint, name)) },
            confirmButton = { TextButton({ deleting = null; onDelete(name) },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text(stringResource(R.string.env_confirm_delete)) } },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.common_cancel)) } })
    }
    renaming?.let { name ->
        AlertDialog(onDismissRequest = { renaming = null }, title = { Text(stringResource(R.string.env_rename)) }, text = {
            OutlinedTextField(nameInput, { nameInput = it }, singleLine = true, label = { Text(stringResource(R.string.env_name)) },
                supportingText = { Text(stringResource(R.string.env_chars)) })
        }, confirmButton = { TextButton({ renaming = null; onRename(name, nameInput.trim()) },
            enabled = nameInput.isNotBlank() && nameInput.trim() != name) { Text(stringResource(R.string.common_save)) } },
            dismissButton = { TextButton({ renaming = null }) { Text(stringResource(R.string.common_cancel)) } })
    }
}
