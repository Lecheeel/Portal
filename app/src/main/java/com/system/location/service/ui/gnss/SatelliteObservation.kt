package com.system.location.service.ui.gnss

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationManager
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.location.LocationListenerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.system.location.service.android.widget.SatelliteData
import kotlinx.coroutines.awaitCancellation

internal data class SatelliteObservation(val satellites: List<SatelliteData>, val message: String)

/** Use passive status during simulation. Only a resumed, idle observer may activate GPS. */
@Composable
internal fun observeSatellites(simulating: Boolean, revision: Int = 0): SatelliteObservation {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val locationManager = remember(context) { context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager }
    var satellites by remember(simulating, revision) { mutableStateOf<List<SatelliteData>>(emptyList()) }
    var observationMessage by remember(simulating, revision) { mutableStateOf("等待卫星信号，可移至室外重试") }
    LaunchedEffect(locationManager, lifecycle, revision, simulating) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val manager = locationManager ?: run {
                observationMessage = "此设备没有可用的定位服务"
                return@repeatOnLifecycle
            }
            var listening = true
            val callback = object : GnssStatus.Callback() {
                override fun onStarted() {
                    if (listening) observationMessage = "等待卫星信号，可移至室外重试"
                }
                override fun onStopped() {
                    if (listening) {
                        satellites = emptyList()
                        observationMessage = "GNSS 观测已停止，等待系统恢复"
                    }
                }

                override fun onSatelliteStatusChanged(status: GnssStatus) {
                    if (!listening) return
                    val list = buildList {
                        for (index in 0 until status.satelliteCount) {
                            val cn0 = status.getCn0DbHz(index)
                            val elevation = status.getElevationDegrees(index)
                            val azimuth = status.getAzimuthDegrees(index)
                            // CN0=0 is Android's placeholder for an unmeasured row.
                            if (!cn0.isFinite() || cn0 <= 0f || !elevation.isFinite() ||
                                elevation !in 0f..90f || !azimuth.isFinite() || azimuth !in 0f..<360f
                            ) continue
                            add(
                                SatelliteData(
                                    prn = status.getSvid(index),
                                    constellationType = status.getConstellationType(index),
                                    snr = cn0,
                                    elevation = elevation,
                                    azimuth = azimuth,
                                    hasAlmanac = status.hasAlmanacData(index),
                                    hasEphemeris = status.hasEphemerisData(index),
                                    usedInFix = status.usedInFix(index),
                                ),
                            )
                        }
                    }
                    satellites = displaySpacecraft(list)
                }
            }
            val locationListener = object : LocationListenerCompat {
                override fun onLocationChanged(location: Location) = Unit
                override fun onProviderDisabled(provider: String) {
                    if (listening) { satellites = emptyList(); observationMessage = "系统定位已关闭，请开启后查看真实卫星" }
                }
                override fun onProviderEnabled(provider: String) {
                    if (listening) observationMessage = "等待卫星信号，可移至室外重试"
                }
            }
            if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                try {
                    check(manager.registerGnssStatusCallback(callback, android.os.Handler(android.os.Looper.getMainLooper()))) { "系统未接受卫星状态监听" }
                    if (!simulating) {
                        // Status callbacks alone do not turn on the GNSS receiver. Keep it active
                        // only while this screen is resumed and no simulated scene is running.
                        check(manager.allProviders.contains(LocationManager.GPS_PROVIDER)) { "此设备不支持 GPS 卫星观测" }
                        observationMessage = if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER))
                            "等待卫星信号，可移至室外重试" else "系统定位已关闭，请开启后查看真实卫星"
                        manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f,
                            locationListener, android.os.Looper.getMainLooper())
                    }
                } catch (_: SecurityException) {
                    satellites = emptyList()
                    observationMessage = "需要精确位置权限才能读取真实卫星"
                } catch (error: Exception) {
                    satellites = emptyList()
                    observationMessage = error.message ?: "卫星观测启动失败，请稍后重试"
                }
            } else {
                satellites = emptyList()
                observationMessage = "需要精确位置权限才能读取真实卫星"
                return@repeatOnLifecycle
            }
            try { awaitCancellation() }
            finally {
                listening = false
                runCatching { manager.unregisterGnssStatusCallback(callback) }
                runCatching { manager.removeUpdates(locationListener) }
                satellites = emptyList()
            }
        }
    }
    return SatelliteObservation(satellites, observationMessage)
}

internal fun constellationName(type: Int): String = when (type) {
    GnssStatus.CONSTELLATION_GPS -> "GPS"
    GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
    GnssStatus.CONSTELLATION_BEIDOU -> "北斗"
    GnssStatus.CONSTELLATION_GALILEO -> "Galileo"
    GnssStatus.CONSTELLATION_QZSS -> "QZSS"
    GnssStatus.CONSTELLATION_SBAS -> "SBAS"
    GnssStatus.CONSTELLATION_IRNSS -> "NavIC"
    else -> "未知系统 ($type)"
}
