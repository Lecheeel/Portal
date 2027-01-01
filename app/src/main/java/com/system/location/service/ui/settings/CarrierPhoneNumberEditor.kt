package com.system.location.service.ui.settings

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.system.location.service.R
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.system.location.service.core.carrier.CarrierPhoneNumbers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun CarrierPhoneNumberEditor(countryIso: String, mcc: String, mnc: String,
    number: String, city: String, onChange: (String, String) -> Unit) {
    val context = LocalContext.current
    val strings = LocalResources.current
    val operator = CarrierPhoneNumbers.chinaOperator(mcc.toIntOrNull() ?: 0, mnc.toIntOrNull() ?: -1, mnc.length)
    var cities by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(countryIso, operator) {
        loading = true
        error = null
        try {
            cities = withContext(Dispatchers.IO) {
                CarrierPhoneNumbers.regions.size
                if (countryIso == "CN" && operator != null)
                    CarrierPhoneNumbers.cities(operator).map { it.name }.distinct() else emptyList()
            }
        } catch (_: Exception) { error = strings.getString(R.string.phone_rules_error) }
        loading = false
    }
    Text(strings.getString(R.string.phone_title), style = MaterialTheme.typography.labelLarge)
    OutlinedTextField(value = number, onValueChange = { value ->
        if (value.length <= 40) onChange(value, "")
    }, label = { Text(strings.getString(R.string.phone_optional)) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
    if (countryIso == "CN") {
        TextButton(enabled = !loading && cities.isNotEmpty(), onClick = { choosing = true }) {
            Text(if (city in cities) strings.getString(R.string.phone_city, city) else strings.getString(R.string.phone_choose_city))
        }
        if (operator == null) Text(strings.getString(R.string.phone_preset),
            style = MaterialTheme.typography.bodySmall)
        else if (!loading && cities.isEmpty()) Text(strings.getString(R.string.phone_missing),
            style = MaterialTheme.typography.bodySmall)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = !loading && (countryIso != "CN" || city in cities), onClick = {
            runCatching { CarrierPhoneNumbers.generate(countryIso, city, operator) }
                .onSuccess { onChange(it, city); error = null }
                .onFailure { error = it.carrierMessage(context) ?: strings.getString(R.string.phone_error) }
        }) { Text(strings.getString(R.string.phone_generate)) }
        TextButton(enabled = number.isNotEmpty() || city.isNotEmpty(), onClick = { onChange("", ""); error = null }) {
            Text(strings.getString(R.string.phone_clear))
        }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    Text(if (countryIso == "CN") strings.getString(R.string.phone_cn_hint)
        else strings.getString(R.string.phone_world_hint),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(strings.getString(R.string.phone_notice),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (choosing) AlertDialog(onDismissRequest = { choosing = false }, title = { Text(strings.getString(R.string.phone_choose_city)) }, text = {
        Column {
            OutlinedTextField(value = query, onValueChange = { query = it }, label = { Text(strings.getString(R.string.phone_search)) }, singleLine = true)
            LazyColumn(Modifier.height(360.dp)) {
                items(cities.filter { it.contains(query.trim(), true) }, key = { it }) { name ->
                    TextButton(onClick = { onChange("", name); choosing = false }, modifier = Modifier.fillMaxWidth()) {
                        Text(name, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { choosing = false }) { Text(strings.getString(R.string.common_close)) } })
}
