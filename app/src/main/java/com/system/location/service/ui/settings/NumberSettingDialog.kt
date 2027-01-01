package com.system.location.service.ui.settings

import androidx.annotation.StringRes
import androidx.compose.ui.res.stringResource
import com.system.location.service.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue

internal enum class NumberSetting(
    @StringRes val title: Int,
    @StringRes val unit: Int,
    @StringRes val range: Int,
    val decimal: Boolean = true,
) {
    ALTITUDE(R.string.number_altitude, R.string.unit_meter, R.string.number_altitude_hint),
    ACCURACY(R.string.number_accuracy, R.string.unit_meter, R.string.number_accuracy_hint),
    INTERVAL(R.string.number_interval, R.string.unit_millisecond, R.string.number_interval_hint, false),
    SPEED(R.string.number_speed, R.string.unit_mps, R.string.number_speed_hint),
    SATELLITES(R.string.number_satellites, R.string.unit_satellite, R.string.number_satellites_hint, false),
    BATTERY_LEVEL(R.string.number_level, R.string.unit_percent, R.string.number_level_hint, false),
}

/** The draft belongs to this dialog; only an explicit successful save changes preferences. */
@Composable
internal fun NumberSettingDialog(
    setting: NumberSetting,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> String?,
) = NumberSettingDialog(
    stringResource(setting.title), stringResource(R.string.number_value, stringResource(setting.unit)),
    stringResource(setting.range), setting.decimal, initial, onDismiss, onSave,
)

@Composable
internal fun NumberSettingDialog(
    title: String,
    unit: String,
    range: String,
    decimal: Boolean,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> String?,
) {
    var input by rememberSaveable(title, stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length)))
    }
    var error by rememberSaveable(title) { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; error = null },
                    label = { Text(unit) },
                    supportingText = { Text(error ?: range) },
                    isError = error != null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = onSave(input.text.trim())
                if (error == null) onDismiss()
            }) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } },
    )
}
