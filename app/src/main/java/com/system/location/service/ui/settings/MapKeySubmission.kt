package com.system.location.service.ui.settings

/** Reloading the stored key after a failed change would discard both the draft and its error. */
internal fun submitMapKeyChange(change: () -> Unit, onSuccess: () -> Unit): String? =
    runCatching(change).fold(
        onSuccess = {
            onSuccess()
            null
        },
        onFailure = { it.message?.takeIf(String::isNotBlank) ?: "保存失败，请检查 Key 或稍后重试" },
    )
