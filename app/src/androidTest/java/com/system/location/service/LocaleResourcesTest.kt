package com.system.location.service

import android.content.res.Configuration
import android.os.LocaleList
import androidx.core.os.LocaleListCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.system.location.service.ui.settings.pickerLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocaleResourcesTest {
    @Test fun regionalOverridesSelectTheMatchingLanguageChip() {
        for ((tags, expected) in mapOf(
            "" to "", "en-GB" to "en", "ja-JP" to "ja", "fr-FR" to "en",
            "zh-CN" to "zh-Hans", "zh-SG" to "zh-Hans", "zh-TW" to "zh-Hant",
            "zh-HK" to "zh-Hant", "zh-MO" to "zh-Hant", "zh-Hans-HK" to "zh-Hans",
            "zh-Hant-CN" to "zh-Hant", "de-DE,ja-JP" to "ja",
        )) assertEquals(tags, expected, pickerLanguage(LocaleListCompat.forLanguageTags(tags)))
    }

    @Test fun dynamicLabelsUsePackagedTranslationsAndPreserveUserContent() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        for ((tag, route) in mapOf(
            "zh-CN" to "新建路线", "zh-TW" to "新建路線", "zh-HK" to "新建路線",
            "ja-JP" to "ルートを作成", "en-US" to "New route", "fr-FR" to "New route",
        )) {
            val context = app.createConfigurationContext(Configuration().apply {
                setLocales(LocaleList.forLanguageTags(tag))
            })
            assertEquals(tag, route, context.getString(R.string.library_create))
            val name = "東京 %1\$s · 100%"
            val samples = listOf(
                context.getString(R.string.env_saved, name, 21, 32, 43),
                context.getString(R.string.capture_saved, 21, 32, 43),
                context.getString(R.string.probe_summary, 21L, 32L, 43L, 64),
                context.getString(R.string.carrier_plmn, "21", "32", 43),
                context.getString(R.string.scene_health, 21L, 32L, 43L, 54, 65, 76),
                context.getString(R.string.gms_summary, name, 21L, 32L, 43L, false),
            )
            for (sample in samples) {
                assertTrue("$tag: $sample", listOf("21", "32", "43").all { it in sample })
            }
            assertTrue(tag, name in samples.first() && name in samples.last())
            assertTrue(tag, context.getString(R.string.updates_versions, "2", "1", name).endsWith(name))
        }
    }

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
