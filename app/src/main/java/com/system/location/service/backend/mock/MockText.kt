package com.system.location.service.backend.mock

import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.system.location.service.LocationServiceApp

fun interface MockText {
    operator fun invoke(@StringRes id: Int, vararg args: Any?): String

    companion object {
        val app = MockText { id, args ->
            ContextCompat.getContextForLanguage(LocationServiceApp.appContext).getString(id, *args)
        }
    }
}
