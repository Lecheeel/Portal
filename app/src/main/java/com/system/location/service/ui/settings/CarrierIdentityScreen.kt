package com.system.location.service.ui.settings

import com.system.location.service.R
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.system.location.service.core.carrier.CarrierAppRoute
import com.system.location.service.core.carrier.CarrierCountries
import com.system.location.service.core.carrier.CarrierIdentityConfig
import com.system.location.service.core.carrier.CarrierIdentityMode
import com.system.location.service.core.carrier.CarrierNrBandCatalog
import com.system.location.service.core.carrier.CarrierRadio
import com.system.location.service.core.carrier.SimCarrierProfile
import com.system.location.service.core.carrier.reconcileCarrierRoutes
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.designsystem.components.PortalSectionTitle
import com.system.location.service.ext.carrierIdentityEnabled
import com.system.location.service.ext.carrierIdentityJson
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.service.MockServiceHelper
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

@Composable
internal fun CarrierIdentityScreen(
    context: Context,
    initialEnabled: Boolean,
    initial: CarrierIdentityConfig,
    selectedPackages: List<String>?,
    onAppSelectionConsumed: () -> Unit,
    onAddApps: (List<String>) -> Unit,
) {
    var enabled by rememberSaveable { mutableStateOf(initialEnabled) }
    var mode by rememberSaveable { mutableStateOf(initial.mode) }
    val drafts = rememberSaveable(saver = SimDraftSaver) {
        val bySlot = initial.sims.associateBy { it.slot }
        (1..2).map { slot -> bySlot[slot]?.toDraft() ?: SimDraft(slot) }.toMutableStateList()
    }
    val routes = rememberSaveable(saver = CarrierRoutesSaver) { initial.appRoutes.toMutableStateList() }
    var selectedSlot by rememberSaveable { mutableStateOf(1) }
    var countryPickerSlot by remember { mutableStateOf<Int?>(null) }
    var carrierPickerSlot by remember { mutableStateOf<Int?>(null) }
    var status by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun draftSignature(): String = buildString {
        append(enabled); append(mode.name)
        drafts.forEach { append(Json.encodeToString(SimDraft.serializer(), it)) }
        routes.forEach { append(Json.encodeToString(CarrierAppRoute.serializer(), it)) }
    }
    var savedSignature by rememberSaveable { mutableStateOf(draftSignature()) }
    val hasUnsavedChanges = savedSignature != draftSignature()
    LaunchedEffect(selectedPackages) {
        selectedPackages?.let { packages ->
            runCatching { reconcileCarrierRoutes(routes.toList(), packages) }
                .onSuccess { updated ->
                    routes.clear()
                    routes.addAll(updated)
                }
                .onFailure { error = context.getString(R.string.carrier_limits, CarrierIdentityConfig.MAX_ROUTES) }
            onAppSelectionConsumed()
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                PortalSectionTitle(context.getString(R.string.nav_carrier), context.getString(R.string.carrier_details))
            }
            item {
                PortalCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(context.getString(R.string.carrier_enable), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    context.getString(R.string.carrier_off_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = enabled, onCheckedChange = { enabled = it })
                        }
                        Text(context.getString(R.string.carrier_mode), style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = mode == CarrierIdentityMode.GLOBAL,
                                onClick = { mode = CarrierIdentityMode.GLOBAL },
                                label = { Text(context.getString(R.string.carrier_global)) },
                            )
                            FilterChip(
                                selected = mode == CarrierIdentityMode.PER_APP,
                                onClick = { mode = CarrierIdentityMode.PER_APP },
                                label = { Text(context.getString(R.string.carrier_apps)) },
                            )
                        }
                        Text(
                            if (mode == CarrierIdentityMode.GLOBAL) {
                                context.getString(R.string.carrier_global_detail)
                            } else {
                                context.getString(R.string.carrier_apps_detail)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item(key = "sim-profile-summary") {
                PortalCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(context.getString(R.string.carrier_dual), style = MaterialTheme.typography.titleMedium)
                        Text(if (hasUnsavedChanges) context.getString(R.string.carrier_unsaved) else context.getString(R.string.carrier_saved),
                            color = if (hasUnsavedChanges) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium)
                        drafts.forEach { draft ->
                            val plmn = if (draft.mcc.length == 3 && draft.mnc.length in 2..3)
                                "${draft.mcc}${draft.mnc}" else context.getString(R.string.carrier_plmn_pending)
                            val label = draft.carrierName.ifBlank { context.getString(R.string.carrier_missing) }
                            Text("SIM ${draft.slot} · $label", style = MaterialTheme.typography.titleSmall)
                            Text(if (!draft.enabled) context.getString(R.string.carrier_disabled) else buildString {
                                append("${draft.countryIso} · $plmn · ")
                                append(if (draft.radio == CarrierRadio.NR) "NR SA n${draft.nrBand}" else "LTE")
                                append(" · ").append(if (draft.virtual) context.getString(R.string.carrier_sim_virtual) else context.getString(R.string.carrier_sim_real))
                            }, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(context.getString(R.string.carrier_preview),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (1..2).forEach { slot ->
                        FilterChip(
                            selected = selectedSlot == slot,
                            onClick = { selectedSlot = slot },
                            label = { Text("SIM $slot") },
                        )
                    }
                }
            }
            item {
                val draft = drafts[selectedSlot - 1]
                PortalCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("SIM $selectedSlot", style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f))
                            Switch(
                                checked = draft.enabled,
                                onCheckedChange = { drafts[selectedSlot - 1] = draft.copy(enabled = it) },
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(context.getString(R.string.carrier_virtual), style = MaterialTheme.typography.titleSmall)
                                Text(context.getString(R.string.carrier_virtual_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = draft.virtual,
                                onCheckedChange = { drafts[selectedSlot - 1] = draft.copy(virtual = it) })
                        }
                        val countryLabel = CarrierCountries.byIso(draft.countryIso)?.let {
                            "${it.localizedName(context.resources.configuration.locales[0])} (${it.iso})"
                        } ?: draft.countryIso
                        TextButton(onClick = { countryPickerSlot = selectedSlot }) {
                            Text(context.getString(R.string.carrier_country, countryLabel))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = draft.mcc,
                                onValueChange = { value ->
                                    if (value.length <= 3 && value.all { it in '0'..'9' }) {
                                        drafts[selectedSlot - 1] = draft.copy(mcc = value,
                                            phoneNumber = if (value != draft.mcc && draft.phoneNumberCity.isNotEmpty()) "" else draft.phoneNumber,
                                            phoneNumberCity = if (value != draft.mcc) "" else draft.phoneNumberCity)
                                    }
                                },
                                label = { Text("MCC") },
                                isError = draft.mcc.isNotEmpty() && (draft.mcc.length != 3 || draft.mcc == "000"),
                                supportingText = { Text(if (draft.mcc == "000") context.getString(R.string.carrier_mcc_zero) else context.getString(R.string.carrier_mcc_digits)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = draft.mnc,
                                onValueChange = { value ->
                                    if (value.length <= 3 && value.all { it in '0'..'9' }) {
                                        drafts[selectedSlot - 1] = draft.copy(
                                            mnc = value,
                                            mncDigits = value.length.coerceIn(2, 3),
                                            phoneNumber = if (value != draft.mnc && draft.phoneNumberCity.isNotEmpty()) "" else draft.phoneNumber,
                                            phoneNumberCity = if (value != draft.mnc) "" else draft.phoneNumberCity,
                                        )
                                    }
                                },
                                label = { Text("MNC") },
                                isError = draft.mnc.isNotEmpty() && draft.mnc.length !in 2..3,
                                supportingText = { Text(context.getString(R.string.carrier_mnc_digits)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        val parsedPlmn = runCatching {
                            com.system.location.service.core.carrier.CarrierPlmnInput.parse(draft.mcc, draft.mnc)
                        }.getOrNull()
                        Text(if (parsedPlmn == null) context.getString(R.string.carrier_plmn_missing)
                            else context.getString(R.string.carrier_plmn, draft.mcc, draft.mnc, parsedPlmn.mncDigits),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(
                            value = draft.carrierName,
                            onValueChange = { drafts[selectedSlot - 1] = draft.copy(carrierName = it) },
                            label = { Text(context.getString(R.string.carrier_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = draft.operatorName,
                            onValueChange = { drafts[selectedSlot - 1] = draft.copy(operatorName = it) },
                            label = { Text(context.getString(R.string.carrier_display_name)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        CarrierPhoneNumberEditor(draft.countryIso, draft.mcc, draft.mnc,
                            draft.phoneNumber, draft.phoneNumberCity) { number, city ->
                            drafts[selectedSlot - 1] = draft.copy(phoneNumber = number, phoneNumberCity = city)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = draft.radio == CarrierRadio.NR,
                                onClick = { drafts[selectedSlot - 1] = draft.copy(radio = CarrierRadio.NR) },
                                label = { Text("NR SA") },
                            )
                            FilterChip(
                                selected = draft.radio == CarrierRadio.LTE,
                                onClick = { drafts[selectedSlot - 1] = draft.copy(radio = CarrierRadio.LTE) },
                                label = { Text("LTE") },
                            )
                        }
                        if (draft.radio == CarrierRadio.NR) {
                            Text(context.getString(R.string.carrier_nr), style = MaterialTheme.typography.labelLarge)
                            val bands = (CarrierNrBandCatalog.commonBands(
                                draft.countryIso, draft.mcc.toIntOrNull() ?: 0,
                                draft.mnc.toIntOrNull() ?: 0,
                            ) + draft.nrBand).distinct()
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(bands) { band ->
                                    FilterChip(selected = draft.nrBand == band,
                                        onClick = {
                                            drafts[selectedSlot - 1] = draft.copy(nrBand = band,
                                                nrArfcn = com.system.location.service.core.carrier.CarrierNrChannel
                                                    .defaultArfcn(band).toString())
                                        }, label = { Text("n$band") })
                                }
                            }
                            OutlinedTextField(value = draft.nrArfcn,
                                onValueChange = { value ->
                                    if (value.length <= 7 && value.all { it in '0'..'9' })
                                        drafts[selectedSlot - 1] = draft.copy(nrArfcn = value)
                                }, label = { Text("NR-ARFCN") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth())
                            Text(context.getString(R.string.carrier_nr_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (draft.enabled && draft.mcc.isNotBlank() && draft.mnc.isNotBlank()) {
                            Text(
                                "PLMN：${draft.mcc.padStart(3, '0')}${draft.mnc.padStart(draft.mncDigits, '0')}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        TextButton(onClick = { carrierPickerSlot = selectedSlot }) {
                            Text(context.getString(R.string.carrier_fill))
                        }
                    }
                }
            }
            item {
                PortalCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(context.getString(R.string.carrier_routing), style = MaterialTheme.typography.titleMedium)
                        Text(
                            context.getString(R.string.carrier_routing_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = { onAddApps(routes.map { it.packageName }) }) {
                            Text(context.getString(R.string.carrier_add))
                        }
                        if (routes.isEmpty()) {
                            Text(context.getString(R.string.carrier_no_apps), style = MaterialTheme.typography.bodySmall)
                        }
                        routes.forEachIndexed { index, route ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(route.packageName, Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium)
                                CarrierTargetPicker(
                                    target = route.target,
                                    onTarget = { routes[index] = route.copy(target = it) },
                                )
                                TextButton(onClick = { routes.removeAt(index) }) { Text(context.getString(R.string.common_remove)) }
                            }
                        }
                    }
                }
            }
            item {
                Button(
                    onClick = {
                        runCatching {
                            val sims = drafts.mapNotNull { draft ->
                                if (!draft.enabled && draft.mcc.isBlank() && draft.mnc.isBlank() &&
                                    draft.carrierName.isBlank()) return@mapNotNull null
                                require(CarrierCountries.isValid(draft.countryIso)) {
                                    context.getString(R.string.carrier_country_invalid, draft.slot)
                                }
                                val plmn = com.system.location.service.core.carrier.CarrierPlmnInput.parse(draft.mcc, draft.mnc)
                                val mcc = plmn.mcc
                                val mnc = plmn.mnc
                                val number = com.system.location.service.core.carrier.CarrierPhoneNumbers.normalize(draft.phoneNumber)
                                if (draft.phoneNumberCity.isNotEmpty() && number.isNotEmpty()) {
                                    val operator = com.system.location.service.core.carrier.CarrierPhoneNumbers.chinaOperator(mcc, mnc, plmn.mncDigits)
                                    require(draft.countryIso == "CN" && operator != null &&
                                        com.system.location.service.core.carrier.CarrierPhoneNumbers.belongsToCity(number,
                                            com.system.location.service.core.carrier.CarrierPhoneCity(draft.phoneNumberCity, operator))) {
                                        context.getString(R.string.carrier_number_invalid, draft.slot)
                                    }
                                }
                                require(draft.carrierName.isNotBlank()) { context.getString(R.string.carrier_blank, draft.slot) }
                                SimCarrierProfile(
                                    slot = draft.slot,
                                    enabled = draft.enabled,
                                    virtual = draft.virtual,
                                    countryIso = draft.countryIso.uppercase(Locale.ROOT),
                                    mcc = mcc,
                                    mnc = mnc,
                                    mncDigits = plmn.mncDigits,
                                    carrierName = draft.carrierName.trim(),
                                    operatorName = draft.operatorName.ifBlank { draft.carrierName }.trim(),
                                    radio = draft.radio,
                                    nrBand = draft.nrBand,
                                    nrArfcn = draft.nrArfcn.toIntOrNull() ?: error(context.getString(R.string.carrier_arfcn_invalid, draft.slot)),
                                    identitySeed = draft.identitySeed,
                                    virtualSubscriptionId = draft.virtualSubscriptionId,
                                    phoneNumber = number,
                                    phoneNumberCity = draft.phoneNumberCity,
                                )
                            }
                            require(!enabled || sims.any { it.enabled }) { context.getString(R.string.carrier_one) }
                            val config = com.system.location.service.data.persistence.CarrierIdentityPreferences.seedMissing(
                                CarrierIdentityConfig(mode = mode, sims = sims, appRoutes = routes.toList()),
                                com.system.location.service.data.persistence.CarrierIdentityPreferences.occupiedIds(context))
                            val json = com.system.location.service.core.carrier.CarrierIdentityCodec.encode(config)
                            check(context.sharedPrefs.edit()
                                .putString("carrierIdentityJson", json)
                                .putBoolean("carrierIdentityEnabled", enabled).commit()) { context.getString(R.string.carrier_save_error) }
                            config.sims.forEach { profile ->
                                drafts[profile.slot - 1] = drafts[profile.slot - 1].copy(identitySeed = profile.identitySeed,
                                    virtualSubscriptionId = profile.virtualSubscriptionId,
                                    phoneNumber = profile.phoneNumber, phoneNumberCity = profile.phoneNumberCity)
                            }
                            savedSignature = draftSignature()
                            saving = true
                            scope.launch {
                                try {
                                    val applied = withContext(Dispatchers.IO) {
                                        runCatching {
                                            MockServiceHelper.putConfig(
                                                context.getSystemService(android.location.LocationManager::class.java),
                                                context,
                                            )
                                        }.getOrDefault(false)
                                    }
                                    status = if (!applied) context.getString(R.string.carrier_offline) else when (MockServiceHelper.carrierIdentityStatus) {
                                        "global_applied" -> context.getString(R.string.carrier_global_saved)
                                        "per_app" -> context.getString(R.string.carrier_per_app_saved)
                                        "disabled" -> context.getString(R.string.carrier_off_saved)
                                        "waiting_for_scenario" -> context.getString(R.string.carrier_wait)
                                        "no_active_sim" -> context.getString(R.string.carrier_inactive)
                                         "virtual_applied" -> context.getString(R.string.carrier_virtual_saved)
                                        "service_unavailable" -> context.getString(R.string.carrier_unavailable)
                                        "failed", "restore_pending" -> context.getString(R.string.carrier_pending)
                                        "unconfigured" -> context.getString(R.string.carrier_unconfigured)
                                        else -> context.getString(R.string.carrier_sent)
                                    }
                                } finally {
                                    saving = false
                                }
                            }
                            error = null
                        }.onFailure { error = it.carrierMessage(context) ?: context.getString(R.string.common_save_error) }
                    },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (saving) context.getString(R.string.common_applying) else context.getString(R.string.map_save_apply)) }
                status.takeIf { it.isNotBlank() }?.let {
                    Text(if (hasUnsavedChanges) context.getString(R.string.carrier_result, it) else it,
                        color = MaterialTheme.colorScheme.primary)
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }

        countryPickerSlot?.let { slot ->
            val draft = drafts[slot - 1]
            CountryPickerDialog(
                selected = draft.countryIso,
                onDismiss = { countryPickerSlot = null },
                onSelect = { country ->
                    if (country.iso != draft.countryIso) {
                        val mcc = country.mcc ?: 0
                        val band = CarrierNrBandCatalog.defaultBand(country.iso, mcc, 0)
                        drafts[slot - 1] = draft.copy(
                            countryIso = country.iso,
                            phoneNumber = "", phoneNumberCity = "",
                            mcc = country.mcc?.toString().orEmpty(),
                            mnc = "",
                            carrierName = "",
                            operatorName = "",
                            nrBand = band,
                            nrArfcn = com.system.location.service.core.carrier.CarrierNrChannel
                                .defaultArfcn(band).toString(),
                        )
                    }
                    countryPickerSlot = null
                },
            )
        }
        carrierPickerSlot?.let { slot ->
            val draft = drafts[slot - 1]
            CarrierPresetDialog(
                countryIso = draft.countryIso,
                onDismiss = { carrierPickerSlot = null },
                onSelect = { preset ->
                    val band = CarrierNrBandCatalog.defaultBand(draft.countryIso, preset.mcc, preset.mnc)
                    drafts[slot - 1] = draft.copy(
                        mcc = preset.mcc.toString(),
                        mnc = preset.mnc.toString().padStart(preset.mncDigits, '0'),
                        mncDigits = preset.mncDigits,
                        carrierName = preset.carrierName,
                        operatorName = preset.operatorName,
                        phoneNumber = if (draft.phoneNumberCity.isNotEmpty() &&
                            (draft.mcc != preset.mcc.toString() || draft.mnc != preset.mnc.toString().padStart(preset.mncDigits, '0'))) "" else draft.phoneNumber,
                        phoneNumberCity = if (draft.phoneNumberCity.isNotEmpty() &&
                            (draft.mcc != preset.mcc.toString() || draft.mnc != preset.mnc.toString().padStart(preset.mncDigits, '0'))) "" else draft.phoneNumberCity,
                        radio = preset.radio,
                        nrBand = band,
                        nrArfcn = com.system.location.service.core.carrier.CarrierNrChannel
                            .defaultArfcn(band).toString(),
                    )
                    carrierPickerSlot = null
                },
            )
        }
    }
}
