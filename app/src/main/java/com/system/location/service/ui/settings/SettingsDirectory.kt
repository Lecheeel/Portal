package com.system.location.service.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.system.location.service.R
import com.system.location.service.designsystem.components.PortalActionRow
import com.system.location.service.designsystem.components.PortalSettingGroup
import com.system.location.service.designsystem.components.PortalSectionTitle
import com.system.location.service.designsystem.components.PortalIconBadge

internal enum class SettingsCategory(val title: Int, val summary: Int, val destination: Int, val icon: Int) {
    THEME(R.string.category_theme, R.string.category_theme_detail, R.id.nav_settings_theme, R.drawable.ic_portal_palette),
    LOCATION(R.string.category_location, R.string.category_location_detail, R.id.nav_settings_location, R.drawable.ic_portal_map),
    MOTION(R.string.category_motion, R.string.category_motion_detail, R.id.nav_settings_motion, R.drawable.ic_portal_motion),
    GNSS(R.string.category_gnss, R.string.category_gnss_detail, R.id.nav_settings_gnss, R.drawable.ic_portal_satellite),
    APPS(R.string.category_apps, R.string.category_apps_detail, R.id.nav_settings_apps, R.drawable.ic_portal_apps),
    SYSTEM(R.string.category_system, R.string.category_system_detail, R.id.nav_settings_system, R.drawable.ic_portal_system),
    ADVANCED(R.string.category_advanced, R.string.category_advanced_detail, R.id.nav_settings_advanced, R.drawable.ic_portal_experiment),
    PRIVACY(R.string.category_privacy, R.string.category_privacy_detail, R.id.nav_settings_privacy, R.drawable.ic_portal_privacy),
    UPDATES(R.string.category_updates, R.string.category_updates_detail, R.id.nav_settings_updates, R.drawable.ic_portal_update),
    TOOLS(R.string.category_tools, R.string.category_tools_detail, R.id.nav_settings_tools, R.drawable.ic_portal_experiment),
}

@Composable
internal fun SettingsDirectory(
    onCategory: (SettingsCategory) -> Unit,
    hooksEnabled: Boolean,
    mapProvider: String,
    updateChannel: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PortalSectionTitle(stringResource(R.string.directory_title), stringResource(R.string.directory_detail))
        listOf(
            stringResource(R.string.directory_common) to listOf(SettingsCategory.LOCATION, SettingsCategory.MOTION),
            stringResource(R.string.directory_features) to listOf(SettingsCategory.GNSS, SettingsCategory.SYSTEM, SettingsCategory.ADVANCED),
            stringResource(R.string.directory_app) to listOf(SettingsCategory.THEME, SettingsCategory.PRIVACY, SettingsCategory.UPDATES),
            stringResource(R.string.directory_maintenance) to listOf(SettingsCategory.TOOLS),
        ).forEach { (title, categories) ->
            PortalSettingGroup(title, categories.size) { index, rowModifier ->
                val category = categories[index]
                val status = when (category) {
                    SettingsCategory.LOCATION -> stringResource(R.string.directory_map, mapProvider)
                    SettingsCategory.GNSS, SettingsCategory.SYSTEM -> if (hooksEnabled) "System" else stringResource(R.string.directory_system)
                    SettingsCategory.APPS -> stringResource(R.string.directory_sensors)
                    SettingsCategory.UPDATES -> stringResource(R.string.directory_channel, updateChannel)
                    else -> null
                }
                PortalActionRow(
                    title = stringResource(category.title),
                    modifier = rowModifier,
                    subtitle = listOfNotNull(stringResource(category.summary), status).joinToString("\n"),
                    onClick = { onCategory(category) },
                    leadingContent = {
                        PortalIconBadge {
                            Icon(painterResource(category.icon), null, Modifier.size(22.dp))
                        }
                    },
                )
            }
        }
    }
}
