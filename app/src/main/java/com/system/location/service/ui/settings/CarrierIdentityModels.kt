package com.system.location.service.ui.settings

import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import com.system.location.service.core.carrier.CarrierAppRoute
import com.system.location.service.core.carrier.CarrierRadio
import com.system.location.service.core.carrier.SimCarrierProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class SimDraft(
    val slot: Int,
    val enabled: Boolean = false,
    val virtual: Boolean = false,
    val countryIso: String = "CN",
    val mcc: String = "",
    val mnc: String = "",
    val mncDigits: Int = 2,
    val carrierName: String = "",
    val operatorName: String = "",
    val radio: CarrierRadio = CarrierRadio.NR,
    val nrBand: Int = 78,
    val nrArfcn: String = "640000",
    val identitySeed: Long = 0L,
    val virtualSubscriptionId: Int = 0,
    val phoneNumber: String = "",
    val phoneNumberCity: String = "",
)

internal val SimDraftSaver = listSaver<SnapshotStateList<SimDraft>, String>(
    save = { drafts -> drafts.map { Json.encodeToString(SimDraft.serializer(), it) } },
    restore = { rows -> rows.map { Json.decodeFromString(SimDraft.serializer(), it) }.toMutableStateList() },
)
internal val CarrierRoutesSaver = listSaver<SnapshotStateList<CarrierAppRoute>, String>(
    save = { routes -> routes.map { Json.encodeToString(CarrierAppRoute.serializer(), it) } },
    restore = { rows -> rows.map { Json.decodeFromString(CarrierAppRoute.serializer(), it) }.toMutableStateList() },
)

internal fun SimCarrierProfile.toDraft(): SimDraft = SimDraft(
    slot = slot,
    enabled = enabled,
    virtual = virtual,
    countryIso = countryIso,
    mcc = mcc.toString(),
    mnc = mnc.toString().padStart(mncDigits, '0'),
    mncDigits = mncDigits,
    carrierName = carrierName,
    operatorName = operatorName,
    radio = radio,
    nrBand = nrBand,
    nrArfcn = nrArfcn.toString(),
    identitySeed = identitySeed,
    virtualSubscriptionId = virtualSubscriptionId,
    phoneNumber = phoneNumber,
    phoneNumberCity = phoneNumberCity,
)
