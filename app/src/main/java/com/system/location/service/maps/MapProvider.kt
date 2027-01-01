package com.system.location.service.maps

import androidx.annotation.StringRes
import com.system.location.service.R
import android.content.Context
import com.system.location.service.ext.sharedPrefs

enum class MapProvider(@StringRes val labelRes: Int, val privacyPolicyUrl: String) {
    AMAP(R.string.setup_map_amap, "https://lbs.amap.com/pages/privacy/"),
    TENCENT(R.string.setup_map_tencent, "https://lbs.qq.com/userAgreements/agreements/privacy");
    companion object {
        fun restore(value: String?) = entries.firstOrNull { it.name == value } ?: TENCENT
    }
}

var Context.mapProvider: MapProvider
    get() = MapProvider.restore(sharedPrefs.getString("map_provider", null))
    set(value) {
        val previous = sharedPrefs.getString("map_provider", null)
        if (!sharedPrefs.edit().putString("map_provider", value.name).commit()) {
            // A failed disk commit still updates SharedPreferences' in-memory value.
            val rollback = sharedPrefs.edit()
            if (previous == null) rollback.remove("map_provider") else rollback.putString("map_provider", previous)
            rollback.commit()
            error(getString(R.string.map_save_failed))
        }
    }

/** Logical styles deliberately do not persist SDK integer constants across providers. */
var Context.satelliteMap: Boolean
    get() = sharedPrefs.getBoolean("map_satellite", sharedPrefs.getInt("mapType", 1) == 2)
    set(value) { sharedPrefs.edit().putBoolean("map_satellite", value).apply() }
