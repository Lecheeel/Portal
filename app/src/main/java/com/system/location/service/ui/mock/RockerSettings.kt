package com.system.location.service.ui.mock

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.R
import com.system.location.service.designsystem.components.PortalActionRow
import com.system.location.service.ui.PortalDialog
import com.system.location.service.ui.PortalDialogContent
import kotlin.math.roundToInt

@Composable
internal fun RockerOpacitySetting(modifier: Modifier = Modifier) {
    val opacity by RockerOverlay.opacity.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    Column(modifier) {
        PortalActionRow(
            title = stringResource(R.string.overlay_opacity),
            status = stringResource(R.string.overlay_opacity_percent, opacity),
            onClick = { expanded = !expanded },
            modifier = Modifier.testTag("settings_rocker_opacity"),
        )
        if (expanded) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            RockerOpacitySlider(opacity)
            if (opacity != RockerOverlay.DEFAULT_OPACITY) RestoreDefaultOpacity()
        }
    }
}

internal fun showRockerSettings(context: Context): PortalDialog? {
    val dialog = PortalDialog(context, overlay = true)
    dialog.content {
        val opacity by RockerOverlay.opacity.collectAsStateWithLifecycle()
        val title = stringResource(R.string.overlay_opacity)
        PortalDialogContent(title, body = {
            Text(stringResource(R.string.overlay_opacity_percent, opacity))
            RockerOpacitySlider(opacity)
        }, buttons = {
            if (opacity != RockerOverlay.DEFAULT_OPACITY) RestoreDefaultOpacity()
            TextButton(onClick = dialog::dismiss) { Text(stringResource(android.R.string.ok)) }
        })
    }
    return try {
        dialog.show()
        dialog
    } catch (_: android.view.WindowManager.BadTokenException) {
        dialog.dismiss()
        null
    }
}

@Composable
private fun RockerOpacitySlider(opacity: Int) {
    val title = stringResource(R.string.overlay_opacity)
    Slider(value = opacity.toFloat(), onValueChange = { RockerOverlay.setOpacity(it.roundToInt()) },
        valueRange = RockerOverlay.MIN_OPACITY.toFloat()..100f,
        steps = (100 - RockerOverlay.MIN_OPACITY) / 5 - 1,
        modifier = Modifier.fillMaxWidth().testTag("rocker_opacity").semantics { contentDescription = title })
}

@Composable
private fun RestoreDefaultOpacity() {
    TextButton(onClick = { RockerOverlay.setOpacity(RockerOverlay.DEFAULT_OPACITY) }) {
        Text(stringResource(R.string.overlay_opacity_reset))
    }
}
