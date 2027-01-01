package com.system.location.service

import android.content.res.Configuration
import android.os.LocaleList
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocaleResourcesTest {
    @Test fun packagedResourcesMatchScriptAndFallBackToEnglish() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        for ((tag, label) in mapOf(
            "zh-CN" to "应用语言", "zh-SG" to "应用语言", "zh-Hans" to "应用语言",
            "zh-TW" to "應用程式語言", "zh-HK" to "應用程式語言", "zh-Hant" to "應用程式語言",
            "ja-JP" to "アプリの言語", "en-US" to "App language", "fr-FR" to "App language",
        )) {
            val configuration = Configuration().apply { setLocales(LocaleList.forLanguageTags(tag)) }
            val localized = app.createConfigurationContext(configuration)
            assertEquals(tag, label, localized.getString(R.string.appearance_language))
            assertEquals(tag, 4, localized.resources.getStringArray(R.array.speed_preset_names).size)
        }
    }
}
