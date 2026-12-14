package com.system.location.service.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapKeySubmissionTest {
    @Test fun successfulChangeReloadsOnceWithoutShowingAnError() {
        val events = mutableListOf<String>()
        val error = submitMapKeyChange(
            change = { events += "save" },
            onSuccess = { events += "reload" },
        )
        assertNull(error)
        assertEquals(listOf("save", "reload"), events)
    }

    @Test fun failedChangePreservesDraftAndShowsTheError() {
        var draft = "edited"
        val error = submitMapKeyChange(
            change = { error("保存出错") },
            onSuccess = { draft = "stored" },
        )
        assertEquals("保存出错", error)
        assertEquals("edited", draft)
    }

    @Test fun missingOrBlankExceptionMessageUsesFallbackWithoutReloading() {
        for (message in listOf(null, "", "  ")) {
            val error = submitMapKeyChange(
                change = { throw IllegalStateException(message) },
                onSuccess = { error("Unexpected reload") },
            )
            assertEquals("保存失败，请检查 Key 或稍后重试", error)
        }
    }
}
