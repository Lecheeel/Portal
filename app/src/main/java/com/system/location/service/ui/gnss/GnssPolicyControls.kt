package com.system.location.service.ui.gnss

import com.system.location.service.R
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.saveable.rememberSaveable
import com.system.location.service.designsystem.components.PortalSettingGroup
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.edit
import com.system.location.service.core.gnss.GnssMinimumPolicy
import com.system.location.service.core.gnss.GnssSimulationEnvironment
import com.system.location.service.core.gnss.GnssSimulationMode
import com.system.location.service.core.gnss.GnssSimulationPolicy
import com.system.location.service.designsystem.components.PortalActionRow
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.ui.preferenceRevision

/** Uses the same persisted enum names as the authenticated runtime configuration. */
@Composable
internal fun GnssPolicyControls(enabled: Boolean, onChanged: () -> Unit) {
    val context = LocalContext.current
    val strings = LocalResources.current
    val revision = preferenceRevision()
    val preferences = remember(context, revision) { context.sharedPrefs.all }
    var selection by rememberSaveable { mutableStateOf<String?>(null) }
    val modes = listOf(
        GnssSimulationMode.AUTO.name to strings.getString(R.string.sat_auto),
        GnssSimulationMode.AUTONOMOUS.name to strings.getString(R.string.sat_autonomous),
        GnssSimulationMode.REPLAY.name to strings.getString(R.string.sat_replay),
        GnssSimulationMode.OFF.name to strings.getString(R.string.sat_off),
    )
    val quantities = listOf(
        GnssMinimumPolicy.PHYSICAL_FIRST.name to strings.getString(R.string.sat_physical),
        GnssMinimumPolicy.GUARANTEE_QUANTITY.name to strings.getString(R.string.sat_fill),
    )
    val environments = listOf(
        GnssSimulationEnvironment.OPEN_SKY.name to strings.getString(R.string.sat_open),
        GnssSimulationEnvironment.URBAN.name to strings.getString(R.string.sat_urban),
        GnssSimulationEnvironment.INDOOR.name to strings.getString(R.string.sat_indoor),
    )
    val settings = listOf(
        Triple("gnssSimulationMode", strings.getString(R.string.sat_mode), modes),
        Triple("gnssMinimumPolicy", strings.getString(R.string.sat_policy), quantities),
        Triple("gnssSimulationEnvironment", strings.getString(R.string.sat_environment), environments),
    )
    val defaultPolicy = GnssSimulationPolicy()
    val defaults = mapOf("gnssSimulationMode" to defaultPolicy.mode.name,
        "gnssMinimumPolicy" to defaultPolicy.minimumPolicy.name,
        "gnssSimulationEnvironment" to defaultPolicy.environment.name)
    PortalSettingGroup(strings.getString(R.string.sat_settings), settings.size) { index, rowModifier ->
        val (key, title, options) = settings[index]
        val value = preferences[key] as? String ?: defaults.getValue(key)
        val label = options.firstOrNull { it.first == value }?.second ?: strings.getString(R.string.sat_unknown, value)
        PortalActionRow(title, label, onClick = { selection = key }, enabled = enabled, modifier = rowModifier,
            status = strings.getString(R.string.env_apply_live))
    }
    if (selection != null) {
        val (key, title, options) = settings.single { it.first == selection }
        AlertDialog(
            onDismissRequest = { selection = null },
            title = { Text(title) },
            text = {
                androidx.compose.foundation.layout.Column {
                    options.forEach { (value, label) ->
                        val selectedValue = preferences[key] as? String ?: defaults.getValue(key)
                        Row(
                            modifier = Modifier.fillMaxWidth().selectable(
                                selected = value == selectedValue, enabled = enabled, role = Role.RadioButton,
                                onClick = {
                                    context.sharedPrefs.edit { putString(key, value) }
                                    selection = null
                                    onChanged()
                                },
                            ).padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = value == selectedValue, onClick = null, enabled = enabled)
                            Text(label, Modifier.padding(start = 8.dp))
                        }
                    }
                    if (key == "gnssSimulationEnvironment") Text(strings.getString(R.string.sat_environment_hint))
                    if (key == "gnssMinimumPolicy") Text(strings.getString(R.string.sat_policy_hint))
                    if (key == "gnssSimulationMode") Text(strings.getString(R.string.sat_mode_hint))
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { selection = null }) { Text(strings.getString(R.string.common_cancel)) } },
        )
    }
}
