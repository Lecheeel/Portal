package com.system.location.service.ui.settings

/** Reloading the stored key after a failed change would discard both the draft and its error. */
internal fun submitMapKeyChange(fallback: String, change: () -> Unit, onSuccess: () -> Unit): String? =
    runCatching(change).fold(
        onSuccess = {
            onSuccess()
            null
        },
        onFailure = { it.message?.takeIf(String::isNotBlank) ?: fallback },
    )
