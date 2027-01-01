package com.system.location.service.ui.settings

import androidx.compose.ui.platform.LocalResources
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
import com.system.location.service.core.routing.*
import com.system.location.service.designsystem.components.PortalActionRow
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.designsystem.components.PortalSectionTitle

private val RouteContent.labelRes get() = when (this) {
    RouteContent.LOCATION -> R.string.nav_location
    RouteContent.CELLS -> R.string.policy_cells
    RouteContent.WIFI -> R.string.policy_wifi
    RouteContent.BLE -> R.string.policy_ble
    RouteContent.GNSS -> R.string.simulation_satellite_tab
    RouteContent.SENSORS -> R.string.policy_sensors
    RouteContent.CARRIER -> R.string.policy_carrier
}

@Composable
internal fun RoutingPolicies(raw: String, enabled: Boolean,
    onSelect: (Set<RouteContent>, Boolean, Set<String>) -> Unit) {
    val strings = LocalResources.current
    val config = remember(raw) { runCatching { readRoutingSettings(raw) }.getOrNull() }
    if (config == null) {
        Text(strings.getString(R.string.policy_failed), color = MaterialTheme.colorScheme.error)
        return
    }
    var editing by rememberSaveable { mutableStateOf(false) }
    var allow by rememberSaveable { mutableStateOf(true) }
    var types by rememberSaveable { mutableStateOf(arrayListOf<RouteContent>()) }
    var source by rememberSaveable { mutableStateOf<RouteContent?>(null) }
    var apps by rememberSaveable { mutableStateOf(false) }
    PortalCard {
        PortalSectionTitle(strings.getString(R.string.policy_title), if (!enabled) strings.getString(R.string.step_supported_modes) else strings.getString(R.string.policy_detail))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!apps, { apps = false }, label = { Text(strings.getString(R.string.policy_by_rule)) })
            FilterChip(apps, { apps = true }, label = { Text(strings.getString(R.string.policy_by_app)) })
        }
        if (apps) {
            val packages = remember(config) { (config.policies.values.flatMap { it.packages } + config.deniedPackages).distinct().sorted() }
            var query by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(query, { query = it }, singleLine = true, label = { Text(strings.getString(R.string.policy_search)) })
            Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                packages.filter { it.contains(query, ignoreCase = true) }.forEach { pkg ->
                    Text(pkg, style = MaterialTheme.typography.titleSmall)
                    Text(if (pkg in config.deniedPackages) strings.getString(R.string.pref_exclusions) else config.policies.entries
                        .filter { pkg in it.value.packages }.joinToString { "${strings.getString(it.key.labelRes)} · ${if (it.value.allowOnly) strings.getString(R.string.policy_allow) else strings.getString(R.string.policy_deny)}" },
                        style = MaterialTheme.typography.bodySmall)
                }
                if (packages.isEmpty()) Text(strings.getString(R.string.policy_empty))
            }
        } else {
            config.policies.entries.groupBy({ it.value }, { it.key }).forEach { (policy, contents) ->
                PortalActionRow(contents.joinToString { strings.getString(it.labelRes) },
                    strings.getString(R.string.policy_count, if (policy.allowOnly) strings.getString(R.string.policy_allow) else strings.getString(R.string.policy_deny), policy.packages.size), enabled = enabled,
                    onClick = {
                        source = contents.first(); allow = policy.allowOnly
                        types = ArrayList(contents); editing = true
                    })
            }
        }
        Button(onClick = { source = null; types = arrayListOf(); allow = true; editing = true }, enabled = enabled) { Text(strings.getString(R.string.policy_configure)) }
    }
    if (editing && enabled) AlertDialog(onDismissRequest = { editing = false }, title = { Text(strings.getString(R.string.policy_types)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(allow, { allow = true }, label = { Text(strings.getString(R.string.policy_allow)) })
                FilterChip(!allow, { allow = false }, label = { Text(strings.getString(R.string.policy_deny)) })
            }
            Text(if (allow) strings.getString(R.string.policy_allow_hint) else strings.getString(R.string.policy_deny_hint))
            RouteContent.entries.forEach { type ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(type in types, role = Role.Checkbox) {
                    types = ArrayList(types).apply { if (it) add(type) else remove(type) }
                }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(type in types, null)
                    Spacer(Modifier.width(8.dp))
                    val label = strings.getString(type.labelRes)
                    Text(if (type in config.policies) strings.getString(R.string.policy_configured, label) else label)
                }
            }
            Text(strings.getString(R.string.policy_save_hint), style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = {
        TextButton(enabled = types.isNotEmpty(), onClick = {
            editing = false
            onSelect(types.toSet(), allow, source?.let { config.policies[it]?.packages }.orEmpty())
        }) { Text(strings.getString(R.string.nav_choose_app)) }
    }, dismissButton = { TextButton(onClick = { editing = false }) { Text(strings.getString(R.string.common_cancel)) } })
}
