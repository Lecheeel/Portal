package com.system.location.service.ui.environment

import com.system.location.service.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal enum class EnvironmentDataKind(@androidx.annotation.StringRes val labelRes: Int) {
    WIFI(R.string.env_wifi), BLE(R.string.env_bt), CELL(R.string.env_cell), CDMA(R.string.env_cdma_kind)
}

/** A full page with fixed navigation/actions and a keyboard-aware scrolling body. */
@Composable
internal fun EnvironmentEditorPage(
    onBack: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
) {
    BackHandler(onBack = onBack)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    ProvideTextStyle(MaterialTheme.typography.titleLarge) { title() }
                }
                dismissButton()
            }
            HorizontalDivider()
            Box(Modifier.weight(1f).fillMaxWidth()) { text() }
            Surface(Modifier.fillMaxWidth().padding(bottom = 16.dp), shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.End,
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { confirmButton() }
            }
        }
    }
}
