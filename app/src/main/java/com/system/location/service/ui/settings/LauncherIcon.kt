package com.system.location.service.ui.settings

import androidx.annotation.StringRes
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.system.location.service.R

internal enum class LauncherIcon(@StringRes val labelRes: Int, val alias: String, val preview: Int, val background: Int) {
    STANDARD(R.string.icon_standard, "StandardIcon", R.drawable.portal_icon_f4, R.color.portal_icon_white_background),
    A(R.string.icon_a, "AIcon", R.drawable.portal_icon_a, R.color.portal_icon_white_background),
    B(R.string.icon_b, "BIcon", R.drawable.portal_icon_b, R.color.portal_icon_white_background),
    C(R.string.icon_c, "CIcon", R.drawable.portal_icon_c, R.color.portal_icon_white_background),
    E(R.string.icon_e, "EIcon", R.drawable.portal_icon_e, R.color.portal_icon_white_background),
    F(R.string.icon_f, "FIcon", R.drawable.portal_icon_f, R.color.portal_icon_white_background),
    E5(R.string.icon_e5, "E5Icon", R.drawable.portal_icon_e5, R.color.portal_icon_white_background),
    E6(R.string.icon_e6, "E6Icon", R.drawable.portal_icon_e6, R.color.portal_icon_white_background),
    F5(R.string.icon_f5, "F5Icon", R.drawable.portal_icon_f5, R.color.portal_icon_white_background),
    G4(R.string.icon_g4, "G4Icon", R.drawable.portal_icon_g4, R.color.portal_icon_white_background),
    I1(R.string.icon_i1, "I1Icon", R.drawable.portal_icon_i1, R.color.portal_icon_white_background),
    I2(R.string.icon_i2, "I2Icon", R.drawable.portal_icon_i2, R.color.portal_icon_white_background),
    CLASSIC(R.string.icon_classic, "ClassicIcon", R.drawable.portal_icon_standard, R.color.portal_icon_standard_background),
    NEON(R.string.icon_neon, "NeonIcon", R.drawable.portal_icon_neon, R.color.portal_icon_neon_background);

    // Class names use the namespace; packageName can include a debug applicationId suffix.
    fun component(context: Context) = ComponentName(context.packageName,
        "com.system.location.service.launcher.$alias")

    companion object {
        fun current(context: Context): LauncherIcon = entries.firstOrNull {
            val state = context.packageManager.getComponentEnabledSetting(it.component(context))
            state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                (it == STANDARD && state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        } ?: STANDARD

        fun select(context: Context, selected: LauncherIcon) {
            val manager = context.packageManager
            fun state(icon: LauncherIcon) = if (icon == selected) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            if (Build.VERSION.SDK_INT >= 33) {
                // Commit launcher aliases together so there is exactly one enabled entry.
                manager.setComponentEnabledSettings(entries.map {
                    PackageManager.ComponentEnabledSetting(it.component(context), state(it), PackageManager.DONT_KILL_APP)
                })
            } else {
                // Older Android: enable the new entry before removing the previous one.
                manager.setComponentEnabledSetting(selected.component(context), state(selected), PackageManager.DONT_KILL_APP)
                entries.filter { it != selected }.forEach {
                    manager.setComponentEnabledSetting(it.component(context), state(it), PackageManager.DONT_KILL_APP)
                }
            }
        }
    }
}
