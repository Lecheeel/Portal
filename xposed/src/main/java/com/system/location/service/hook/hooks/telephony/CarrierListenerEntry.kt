package com.system.location.service.hook.hooks.telephony

import android.os.IBinder
import android.telephony.ServiceState
import com.system.location.service.core.carrier.CarrierCellPublicationGate

/** Captures callback identity and per-listener delivery state. */
internal class CarrierListenerEntry(
    val uid: Int,
    val subId: Int,
    val death: IBinder.DeathRecipient,
    val serviceState: Boolean,
    val cellInfo: Boolean,
    val signalStrength: Boolean,
    val displayInfo: Boolean,
) {
    @Volatile var displaySent = false
    @Volatile var lastDisplay: android.telephony.TelephonyDisplayInfo? = null
    @Volatile var realDisplay: android.telephony.TelephonyDisplayInfo? = null
    @Volatile var signalSent = false
    @Volatile var lastSignal: android.telephony.SignalStrength? = null
    val movementGate = CarrierCellPublicationGate()
    @Volatile var cellsSent = false
    @Volatile var frameworkDeliveredCells = false
    @Volatile var lastRealState: ServiceState? = null
    @Volatile var virtualSent = false
}
