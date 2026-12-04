package com.system.location.service.ui.settings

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

private fun targetLabel(target: CarrierTarget): String = when (target) {
    CarrierTarget.INHERIT -> "对应卡槽配置"
    CarrierTarget.SIM1 -> "SIM1"
    CarrierTarget.SIM2 -> "SIM2"
    CarrierTarget.REAL -> "真实值"
}

@Composable
internal fun CountryPickerDialog(
    selected: String,
    onDismiss: () -> Unit,
    onSelect: (CarrierCountry) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val countries = remember(query) {
        CarrierCountries.all.filter {
            it.displayName.contains(query, true) || it.iso.contains(query, true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择国家/地区") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, label = { Text("搜索国家/地区") }, singleLine = true)
                LazyColumn(Modifier.height(420.dp)) {
                    items(countries, key = { it.iso }) { country ->
                        TextButton(
                            onClick = { onSelect(country) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                "${country.displayName} (${country.iso})" +
                                    if (country.iso == selected) " · 当前" else "",
                                Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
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
        title = { Text("运营商预设") },
        text = {
            LazyColumn(Modifier.height(360.dp)) {
                if (presets.isEmpty()) {
                    item { Text("该国家/地区暂无预设，请手动填写 MCC/MNC。") }
                }
                items(presets) { preset ->
                    TextButton(onClick = { onSelect(preset) }, modifier = Modifier.fillMaxWidth()) {
                        Text("${preset.carrierName} · ${preset.mcc}/${preset.mnc}")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
