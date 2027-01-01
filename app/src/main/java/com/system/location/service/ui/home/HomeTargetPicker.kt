package com.system.location.service.ui.home

import com.system.location.service.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.system.location.service.core.repository.SavedLocation
import com.system.location.service.core.repository.SavedRoute
import com.system.location.service.core.scenario.RouteMode

internal data class HomeLibraryState(
    val routes: List<SavedRoute> = emptyList(),
    val locations: List<SavedLocation> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
)

@Composable
internal fun RouteMode.homeLabel() = when (this) {
    RouteMode.ONCE -> stringResource(R.string.route_once)
    RouteMode.LOOP -> stringResource(R.string.route_loop)
    RouteMode.PING_PONG -> stringResource(R.string.route_return)
}

@Composable
internal fun HomeTargetPicker(
    library: HomeLibraryState,
    onSelect: (HomeSelection) -> Unit,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onCreateRoute: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var routes by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.home_saved)) },
        text = {
            Column(modifier.fillMaxWidth().testTag("home-target-picker")) {
                PrimaryTabRow(selectedTabIndex = if (routes) 1 else 0) {
                    Tab(selected = !routes, onClick = { routes = false }, text = { Text(stringResource(R.string.home_places)) })
                    Tab(selected = routes, onClick = { routes = true }, text = { Text(stringResource(R.string.home_routes)) })
                }
                if (library.busy) {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Text(stringResource(R.string.home_loading))
                    }
                } else if (library.error != null) {
                    Text(library.error, Modifier.padding(vertical = 16.dp))
                    TextButton(onClick = onRetry) { Text(stringResource(R.string.common_retry)) }
                } else {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        if (routes) {
                            if (library.routes.isEmpty()) item { Text(stringResource(R.string.home_empty_routes), Modifier.padding(16.dp)) }
                            items(library.routes, key = { it.route.id }) { saved ->
                                TextButton(onClick = { onSelect(HomeSelection.Route(saved)) }, modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Text(saved.route.name, style = MaterialTheme.typography.titleSmall)
                                        Text(stringResource(R.string.home_route_summary, saved.route.points.size, saved.mode.homeLabel()), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        } else {
                            if (library.locations.isEmpty()) item { Text(stringResource(R.string.home_empty_places), Modifier.padding(16.dp)) }
                            items(library.locations, key = { it.id }) { saved ->
                                TextButton(onClick = { onSelect(HomeSelection.Point(saved.coordinate, saved.name, saved.id, saved.address)) }, modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.fillMaxWidth()) {
                                        Text(saved.name, style = MaterialTheme.typography.titleSmall)
                                        Text(saved.address.ifBlank { "${saved.coordinate.latitude}, ${saved.coordinate.longitude}" }, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onCreateRoute) { Text(stringResource(R.string.add_route)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } },
    )
}
