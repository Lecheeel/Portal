package com.system.location.service.maps

import android.content.Context

// Older installations only stored a custom key. Keep using it until the user opts out.
internal fun MapProvider.usesCustomKey(context: Context): Boolean =
    context.getSharedPreferences("map_key_sources", Context.MODE_PRIVATE).getBoolean(name, true)

internal fun MapProvider.useCustomKey(context: Context, enabled: Boolean) {
    check(context.getSharedPreferences("map_key_sources", Context.MODE_PRIVATE)
        .edit().putBoolean(name, enabled).commit()) {
        androidx.core.content.ContextCompat.getString(context, com.system.location.service.R.string.map_source_error)
    }
}
