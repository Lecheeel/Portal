package com.system.location.service.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.system.location.service.R
import com.system.location.service.designsystem.components.PortalActionRow
import com.system.location.service.designsystem.components.PortalSettingGroup

@Composable
fun SensorSettingsControls(targets: Set<String>, onPick: () -> Unit, onEdit: () -> Unit, enabled: Boolean) {
    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.step_targets_details),
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
        PortalSettingGroup(stringResource(R.string.sensor_targets), 2) { index, rowModifier ->
            when (index) {
                0 -> PortalActionRow(stringResource(R.string.nav_choose_app), if (targets.isEmpty()) stringResource(R.string.sensor_off) else stringResource(R.string.sensor_selected, targets.size),
                    onPick, modifier = rowModifier, enabled = enabled, status = stringResource(R.string.pref_restart_target))
                1 -> PortalActionRow(stringResource(R.string.sensor_edit), stringResource(R.string.sensor_edit_hint), onEdit, modifier = rowModifier, enabled = enabled, status = stringResource(R.string.pref_restart_target))
            }
        }
    }
}
