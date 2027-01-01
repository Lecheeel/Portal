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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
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

internal fun pickerLanguage(locales: LocaleListCompat): String {
    if (locales.isEmpty) return ""
    for (index in 0 until locales.size()) {
        val locale = locales[index] ?: continue
        when (locale.language) {
            "en", "ja" -> return locale.language
            "zh" -> {
                val script = android.icu.util.ULocale.addLikelySubtags(android.icu.util.ULocale.forLocale(locale)).script
                return if (script == "Hant") "zh-Hant" else "zh-Hans"
            }
        }
    }
    return "en"
}

@Composable
private fun LanguagePicker() {
    // Selecting the system's current language may not trigger an Activity recreation.
    var current by remember { mutableStateOf(pickerLanguage(AppCompatDelegate.getApplicationLocales())) }
    Text(stringResource(R.string.appearance_language), style = MaterialTheme.typography.titleMedium)
    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            "" to stringResource(R.string.appearance_system),
            "zh-Hans" to "简体中文",
            "zh-Hant" to "繁體中文",
            "ja" to "日本語",
            "en" to "English",
        ).forEach { (tag, label) ->
            FilterChip(modifier = Modifier.testTag("language-${tag.ifEmpty { "system" }}"),
                selected = current == tag, label = { Text(label) }, onClick = {
                if (tag != current) {
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                    current = pickerLanguage(AppCompatDelegate.getApplicationLocales())
                }
            })
        }
    }
}

@Composable
internal fun AppearanceScreen() {
    val context = LocalContext.current
    val prefs = requireNotNull(LocalPortalAppearance.current)
    var editingAccent by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = 640.dp).fillMaxSize(), contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { LanguagePicker() }
            item {
                Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.appearance_preview), style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(colors.primary to colors.onPrimary, colors.primaryContainer to colors.onPrimaryContainer,
                                colors.secondary to colors.onSecondary, colors.secondaryContainer to colors.onSecondaryContainer)
                                .forEachIndexed { index, (fill, text) ->
                                    Box(Modifier.weight(1f).height(56.dp).background(fill, MaterialTheme.shapes.small),
                                        contentAlignment = Alignment.Center) {
                                        Text(if (index == 0) stringResource(R.string.appearance_primary) else if (index == 2) stringResource(R.string.appearance_accent) else "Aa",
                                            color = text, style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                        }
                    }
                }
            }
            item {
                Text(stringResource(R.string.appearance_title), style = MaterialTheme.typography.titleMedium)
                FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PortalBrightness.entries.forEach { mode ->
                        val label = when (mode) {
                            PortalBrightness.SYSTEM -> stringResource(R.string.appearance_system)
                            PortalBrightness.LIGHT -> stringResource(R.string.appearance_light)
                            PortalBrightness.DARK -> stringResource(R.string.appearance_dark)
                        }
                        FilterChip(selected = prefs.brightness == mode, label = { Text(label) },
                            onClick = { prefs.copy(brightness = mode).save(context) })
                    }
                }
            }
            item {
                Text(stringResource(R.string.appearance_scheme), style = MaterialTheme.typography.titleMedium)
                Column(Modifier.selectableGroup()) {
                    PortalColorStyle.entries.forEach { style ->
                        val selected = prefs.style == style
                        val enabled = style != PortalColorStyle.DYNAMIC || PortalAppearance.dynamicAvailable
                        val label = when (style) {
                            PortalColorStyle.GREEN -> stringResource(R.string.appearance_green)
                            PortalColorStyle.CLASSIC -> stringResource(R.string.appearance_blue)
                            PortalColorStyle.DYNAMIC -> stringResource(R.string.appearance_dynamic)
                            PortalColorStyle.CUSTOM -> stringResource(R.string.appearance_custom)
                        }
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(selected, enabled = enabled,
                            role = Role.RadioButton, onClick = { prefs.copy(style = style).save(context) }),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                Text(label, color = colors.onSurface.copy(alpha = if (enabled) 1f else .38f))
                                if (style == PortalColorStyle.DYNAMIC) Text(
                                    if (enabled) stringResource(R.string.appearance_dynamic_hint) else stringResource(R.string.appearance_version),
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            RadioButton(selected = selected, enabled = enabled, onClick = null)
                        }
                    }
                }
            }
            if (prefs.style == PortalColorStyle.CUSTOM) item {
                HorizontalDivider()
                ColorRow(stringResource(R.string.appearance_theme_color), prefs.theme) { editingAccent = false }
                ColorRow(stringResource(R.string.appearance_accent_color), prefs.accent) { editingAccent = true }
                Text(stringResource(R.string.appearance_hint),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            item {
                TextButton(onClick = { PortalAppearance().save(context) }, enabled = prefs != PortalAppearance()) {
                    Text(stringResource(R.string.appearance_reset))
                }
            }
        }
    }
    editingAccent?.let { accent ->
        ColorPicker(if (accent) stringResource(R.string.appearance_accent_color) else stringResource(R.string.appearance_theme_color), if (accent) prefs.accent else prefs.theme,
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
    AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.appearance_pick, title)) }, text = {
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
                    singleLine = true, label = { Text(stringResource(R.string.appearance_hex)) }, prefix = { Text("#") },
                    isError = selected == null, supportingText = { Text(stringResource(R.string.appearance_hex_hint)) },
                    trailingIcon = { selected?.let { Box(Modifier.size(24.dp).background(Color(it), CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)) } })
            }
        }
    }, confirmButton = {
        TextButton(enabled = selected != null, onClick = { selected?.let(apply) }) { Text(stringResource(R.string.action_apply_color)) }
    }, dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.action_cancel_color)) } })
}
