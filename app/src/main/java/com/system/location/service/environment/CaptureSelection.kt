package com.system.location.service.environment

internal enum class CaptureData(val label: String) {
    CELLS("基站"), WIFI("Wi-Fi"), BLUETOOTH("蓝牙设备（BLE 广播）"),
    BEACONS("信标（iBeacon / Eddystone）"), GNSS("卫星（GPS / GNSS，60 秒）");

    companion object {
        val wireless = entries.filterNot { it == GNSS }.toSet()
    }
}

internal fun Set<CaptureData>.acceptsBle(appleData: ByteArray?, eddystone: Boolean): Boolean {
    val iBeacon = appleData != null && appleData.size >= 23 && appleData[0] == 2.toByte() && appleData[1] == 21.toByte()
    return (if (iBeacon || eddystone) CaptureData.BEACONS else CaptureData.BLUETOOTH) in this
}
