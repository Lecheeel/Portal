package com.system.location.service.environment

import android.content.Context
import com.system.location.service.BuildConfig
import com.system.location.service.maps.EncryptedKeyStore

internal enum class OpenCellIdKeySource { BUILT_IN, CUSTOM }

internal class OpenCellIdCredential(val value: String, val source: OpenCellIdKeySource)

internal object OpenCellIdKeySettings {
    private val store = EncryptedKeyStore("portal.opencellid.key", "opencellid-key.v1")
    val hasBuiltInKey get() = BuildConfig.OPENCELLID_API_KEY.isNotBlank()

    fun effectiveKey(context: Context): OpenCellIdCredential? =
        select(runCatching { store.read(context) }.getOrNull(), BuildConfig.OPENCELLID_API_KEY)

    fun saveCustomKey(context: Context, value: String) {
        val key = value.trim()
        require(key.toByteArray(Charsets.UTF_8).size <= 256 && key.none { it.isWhitespace() || it.isISOControl() })
        if (key.isEmpty()) store.clear(context) else store.write(context, key)
    }

    internal fun select(custom: String?, builtIn: String): OpenCellIdCredential? =
        custom?.takeIf(String::isNotBlank)?.let { OpenCellIdCredential(it, OpenCellIdKeySource.CUSTOM) }
            ?: builtIn.takeIf(String::isNotBlank)?.let { OpenCellIdCredential(it, OpenCellIdKeySource.BUILT_IN) }
}
