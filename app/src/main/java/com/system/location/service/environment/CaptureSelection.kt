package com.system.location.service.environment

import com.system.location.service.R

internal enum class CaptureData(@androidx.annotation.StringRes val labelRes: Int) {
    CELLS(R.string.env_cells), WIFI(R.string.env_wifi), BLUETOOTH(R.string.env_bluetooth),
    BEACONS(R.string.env_beacons), GNSS(R.string.env_sat);

    companion object {
        val wireless = entries.filterNot { it == GNSS }.toSet()
    }
}

internal fun Set<CaptureData>.acceptsBle(appleData: ByteArray?, eddystone: Boolean): Boolean {
    val iBeacon = appleData != null && appleData.size >= 23 && appleData[0] == 2.toByte() && appleData[1] == 21.toByte()
    return (if (iBeacon || eddystone) CaptureData.BEACONS else CaptureData.BLUETOOTH) in this
}
