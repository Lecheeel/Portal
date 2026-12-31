package com.system.location.service.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.system.location.service.R
import com.system.location.service.designsystem.theme.*

private val swatches = listOf("326B2D", "00796B", "0277BD", "4255D4", "7546C3",
    "A53379", "BC3747", "B34B16", "926600", "546270")

private fun Int.hex() = "%06X".format(this and 0xFFFFFF)
private fun String.rgb() = if (matches(Regex("[0-9a-fA-F]{6}"))) toInt(16) or 0xFF000000.toInt() else null

@Composable
internal fun AppearanceScreen() {
    val context = LocalContext.current
    val prefs = requireNotNull(LocalPortalAppearance.current)
    var editingAccent by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("配色预览", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(colors.primary to colors.onPrimary, colors.primaryContainer to colors.onPrimaryContainer,
                                colors.secondary to colors.onSecondary, colors.secondaryContainer to colors.onSecondaryContainer)
                                .forEachIndexed { index, (fill, text) ->
                                    Box(Modifier.weight(1f).height(56.dp).background(fill, MaterialTheme.shapes.small),
                                        contentAlignment = Alignment.Center) {
                                        Text(if (index == 0) "主色" else if (index == 2) "强调" else "Aa",
                                            color = text, style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                        }
                    }
                }
            }
            item {
                Text("外观", style = MaterialTheme.typography.titleMedium)
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PortalBrightness.entries.forEach { mode ->
                        val label = when (mode) {
                            PortalBrightness.SYSTEM -> "跟随系统"
                            PortalBrightness.LIGHT -> "浅色"
                            PortalBrightness.DARK -> "深色"
                        }
                        FilterChip(selected = prefs.brightness == mode, label = { Text(label) },
                            onClick = { prefs.copy(brightness = mode).save(context) })
                    }
                }
            }
            item {
                Text("配色方案", style = MaterialTheme.typography.titleMedium)
                Column(Modifier.selectableGroup()) {
                    PortalColorStyle.entries.forEach { style ->
                        val selected = prefs.style == style
                        val enabled = style != PortalColorStyle.DYNAMIC || PortalAppearance.dynamicAvailable
                        val label = when (style) {
                            PortalColorStyle.GREEN -> "默认绿"
                            PortalColorStyle.CLASSIC -> "经典蓝"
                            PortalColorStyle.DYNAMIC -> "动态取色"
                            PortalColorStyle.CUSTOM -> "自定义"
                        }
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected, enabled = enabled,
                            role = Role.RadioButton, onClick = { prefs.copy(style = style).save(context) }),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                Text(label, color = colors.onSurface.copy(alpha = if (enabled) 1f else .38f))
                                if (style == PortalColorStyle.DYNAMIC) Text(
                                    if (enabled) "使用手机当前的系统配色" else "需 Android 12 或更高版本",
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            RadioButton(selected = selected, enabled = enabled, onClick = null)
                        }
                    }
                }
            }
            if (prefs.style == PortalColorStyle.CUSTOM) item {
                HorizontalDivider()
                ColorRow("主题色", prefs.theme) { editingAccent = false }
                ColorRow("强调色", prefs.accent) { editingAccent = true }
                Text("根据所选颜色生成浅色与深色配色，自动调整明度以保证文字清晰。",
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            item {
                TextButton(onClick = { PortalAppearance().save(context) }, enabled = prefs != PortalAppearance()) {
                    Text("恢复默认主题")
                }
            }
        }
    }
    editingAccent?.let { accent ->
        ColorPicker(if (accent) "强调色" else "主题色", if (accent) prefs.accent else prefs.theme,
            dismiss = { editingAccent = null }) { rgb ->
            (if (accent) prefs.copy(accent = rgb) else prefs.copy(theme = rgb)).save(context)
            editingAccent = null
        }
    }
}

@Composable
private fun ColorRow(label: String, rgb: Int, edit: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = edit).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(30.dp).background(Color(rgb), CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
        Text(label, Modifier.weight(1f))
        Text("#${rgb.hex()}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(painterResource(R.drawable.baseline_keyboard_arrow_down_24), null, Modifier.size(20.dp))
    }
}

@Composable
private fun ColorPicker(title: String, initial: Int, dismiss: () -> Unit, apply: (Int) -> Unit) {
    var input by rememberSaveable(initial) { mutableStateOf(initial.hex()) }
    val selected = input.rgb()
    AlertDialog(onDismissRequest = dismiss, title = { Text("选择$title") }, text = {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                FlowRow(Modifier.fillMaxWidth().selectableGroup(), maxItemsInEachRow = 5,
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    swatches.forEach { hex ->
                        val color = Color(requireNotNull(hex.rgb()))
                        val checked = input.equals(hex, ignoreCase = true)
                        Box(Modifier.size(48.dp).selectable(checked, role = Role.RadioButton) { input = hex }
                            .semantics { contentDescription = "#$hex" }.padding(5.dp).background(color, CircleShape),
                            contentAlignment = Alignment.Center) {
                            if (checked) Icon(painterResource(R.drawable.ic_runtime_check), null,
                                tint = if (color.luminance() > .18f) Color.Black else Color.White)
                        }
                    }
                }
            }
            item {
                OutlinedTextField(input, onValueChange = { value -> input = value.trim().removePrefix("#") },
                    singleLine = true, label = { Text("十六进制颜色") }, prefix = { Text("#") },
                    isError = selected == null, supportingText = { Text("6 位色值，例如 4267B2") },
                    trailingIcon = { selected?.let { Box(Modifier.size(24.dp).background(Color(it), CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)) } })
            }
        }
    }, confirmButton = {
        TextButton(enabled = selected != null, onClick = { selected?.let(apply) }) { Text("应用") }
    }, dismissButton = { TextButton(onClick = dismiss) { Text("取消") } })
}
