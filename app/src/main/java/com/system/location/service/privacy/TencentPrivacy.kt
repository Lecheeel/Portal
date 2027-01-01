package com.system.location.service.privacy

import androidx.core.content.ContextCompat
import com.system.location.service.R
import android.content.Context
import com.tencent.tencentmap.mapsdk.maps.TencentMapInitializer

/** AMap consent is never interpreted as Tencent consent. */
object TencentPrivacy {
    private var initialized = false
    fun ready(context: Context): Boolean {
        if (!context.getSharedPreferences("sdk_privacy", 0).getBoolean("tencent_maps_v1", false)) return false
        if (!initialized) {
            TencentMapInitializer.setAgreePrivacy(context.applicationContext, true)
            TencentMapInitializer.start(context.applicationContext)
            initialized = true
        }
        return true
    }
    fun accept(context: Context) {
        val prefs = context.getSharedPreferences("sdk_privacy", 0)
        if (!prefs.edit().putBoolean("tencent_maps_v1", true).commit()) {
            prefs.edit().remove("tencent_maps_v1").commit()
            error(ContextCompat.getContextForLanguage(context).getString(R.string.consent_save_failed))
        }
        check(ready(context))
    }
}
