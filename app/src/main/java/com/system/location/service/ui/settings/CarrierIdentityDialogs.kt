package com.system.location.service.ui.settings

import androidx.compose.ui.res.stringResource
import java.util.Locale
import androidx.compose.ui.platform.LocalResources
import com.system.location.service.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.system.location.service.core.carrier.CarrierCountries
import com.system.location.service.core.carrier.CarrierCountry
import com.system.location.service.core.carrier.CarrierPresetCatalog
import com.system.location.service.core.carrier.CarrierTarget

@Composable
internal fun CarrierTargetPicker(target: CarrierTarget, onTarget: (CarrierTarget) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) { Text(targetLabel(target)) }
        androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            CarrierTarget.entries.forEach { candidate ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(targetLabel(candidate)) },
                    onClick = { expanded = false; onTarget(candidate) },
                )
            }
        }
    }
}

@Composable
private fun targetLabel(target: CarrierTarget): String = when (target) {
    CarrierTarget.INHERIT -> stringResource(R.string.carrier_match)
    CarrierTarget.SIM1 -> "SIM1"
    CarrierTarget.SIM2 -> "SIM2"
    CarrierTarget.REAL -> stringResource(R.string.carrier_real)
}

@Composable
internal fun CountryPickerDialog(
    selected: String,
    onDismiss: () -> Unit,
    onSelect: (CarrierCountry) -> Unit,
) {
    val strings = LocalResources.current
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    var query by remember { mutableStateOf("") }
    val localized = remember(locale) {
        CarrierCountries.all.map { it.copy(displayName = it.localizedName(locale)) }
            .sortedBy { it.displayName.lowercase(locale) }
    }
    val countries = remember(query, localized) {
        localized.filter {
            it.displayName.contains(query, true) || it.iso.contains(query, true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.getString(R.string.carrier_choose_country)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, label = { Text(strings.getString(R.string.carrier_search_country)) }, singleLine = true)
                LazyColumn(Modifier.height(420.dp)) {
                    items(countries, key = { it.iso }) { country ->
                        TextButton(
                            onClick = { onSelect(country) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "${country.displayName} (${country.iso})" +
                                    if (country.iso == selected) " · " + strings.getString(R.string.carrier_current) else "",
                                Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } },
    )
}

@Composable
internal fun CarrierPresetDialog(
    countryIso: String,
    onDismiss: () -> Unit,
    onSelect: (com.system.location.service.core.carrier.CarrierPreset) -> Unit,
) {
    val presets = remember(countryIso) { CarrierPresetCatalog.forCountry(countryIso) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.carrier_presets)) },
        text = {
            LazyColumn(Modifier.height(360.dp)) {
                if (presets.isEmpty()) {
                    item { Text(stringResource(R.string.carrier_no_presets)) }
                }
                items(presets) { preset ->
                    TextButton(onClick = { onSelect(preset) }, modifier = Modifier.fillMaxWidth()) {
                        Text("${preset.carrierName} · ${preset.mcc}/${preset.mnc}")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_close)) } },
    )
}

internal fun CarrierCountry.localizedName(locale: Locale): String {
    val display = if (locale.language in setOf("zh", "ja", "en")) locale else Locale.ENGLISH
    return Locale.Builder().setRegion(iso).build().getDisplayCountry(display).ifBlank { iso }
}
