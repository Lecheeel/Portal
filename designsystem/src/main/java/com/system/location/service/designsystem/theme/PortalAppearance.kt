package com.system.location.service.designsystem.theme

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.google.android.material.color.MaterialColors

enum class PortalBrightness { SYSTEM, LIGHT, DARK }
enum class PortalColorStyle { GREEN, CLASSIC, DYNAMIC, CUSTOM }

@Immutable
data class PortalAppearance(
    val brightness: PortalBrightness = PortalBrightness.SYSTEM,
    val style: PortalColorStyle = PortalColorStyle.GREEN,
    val theme: Int = 0xFF326B2D.toInt(),
    val accent: Int = 0xFF006B79.toInt(),
) {
    fun save(context: Context) {
        preferences(context).edit().putString("brightness", brightness.name).putString("style", style.name)
            .putInt("theme", theme).putInt("accent", accent).apply()
    }

    companion object {
        val dynamicAvailable get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        internal fun preferences(context: Context): SharedPreferences =
            context.getSharedPreferences("portal_appearance", Context.MODE_PRIVATE)

        internal fun read(prefs: SharedPreferences): PortalAppearance {
            val defaults = PortalAppearance()
            val style = PortalColorStyle.entries.find { it.name == prefs.getString("style", null) }
            return PortalAppearance(
                brightness = PortalBrightness.entries.find { it.name == prefs.getString("brightness", null) }
                    ?: defaults.brightness,
                style = style?.takeUnless { it == PortalColorStyle.DYNAMIC && !dynamicAvailable } ?: defaults.style,
                theme = prefs.getInt("theme", defaults.theme),
                accent = prefs.getInt("accent", defaults.accent),
            )
        }
    }
}

val LocalPortalAppearance = compositionLocalOf<PortalAppearance?> { null }

// Each independent ComposeView observes the same file. Nested themes reuse the parent snapshot.
@Composable
internal fun currentAppearance(): PortalAppearance {
    LocalPortalAppearance.current?.let { return it }
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { PortalAppearance.preferences(context) }
    var appearance by remember(prefs) { mutableStateOf(PortalAppearance.read(prefs)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            appearance = PortalAppearance.read(prefs)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        appearance = PortalAppearance.read(prefs)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return appearance
}

@Composable
internal fun PortalAppearance.scheme(darkOverride: Boolean?): ColorScheme {
    val dark = darkOverride ?: when (brightness) {
        PortalBrightness.SYSTEM -> isSystemInDarkTheme()
        PortalBrightness.DARK -> true
        PortalBrightness.LIGHT -> false
    }
    val base = if (dark) DarkColors else LightColors
    return when (style) {
        PortalColorStyle.GREEN -> base
        PortalColorStyle.CLASSIC -> if (dark) ClassicDarkColors else ClassicLightColors
        PortalColorStyle.DYNAMIC -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val context = LocalContext.current
            remember(context, LocalConfiguration.current, dark) {
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
        } else base
        PortalColorStyle.CUSTOM -> remember(theme, accent, dark) { customScheme(base, dark) }
    }
}

// Use Material tone roles so even a very light or very dark seed has a readable foreground.
private fun PortalAppearance.customScheme(base: ColorScheme, dark: Boolean): ColorScheme {
    val main = MaterialColors.getColorRoles(theme, !dark)
    val highlight = MaterialColors.getColorRoles(accent, !dark)
    val ink = if (dark) Color.White else Color.Black
    val paper = if (dark) Color.Black else Color.White
    fun neutral(level: Float) = lerp(lerp(paper, ink, level), Color(main.accent), .065f)
    val background = neutral(if (dark) .09f else .025f)
    val text = neutral(.93f)
    return base.copy(
        primary = Color(main.accent), onPrimary = Color(main.onAccent),
        primaryContainer = Color(main.accentContainer), onPrimaryContainer = Color(main.onAccentContainer),
        secondary = Color(highlight.accent), onSecondary = Color(highlight.onAccent),
        secondaryContainer = Color(highlight.accentContainer), onSecondaryContainer = Color(highlight.onAccentContainer),
        tertiary = Color(highlight.accent), onTertiary = Color(highlight.onAccent),
        tertiaryContainer = Color(highlight.accentContainer), onTertiaryContainer = Color(highlight.onAccentContainer),
        inversePrimary = Color(MaterialColors.getColorRoles(theme, dark).accent),
        inverseSurface = neutral(.90f), inverseOnSurface = neutral(.04f), surfaceTint = Color(main.accent),
        background = background, onBackground = text, surface = background, onSurface = text,
        surfaceVariant = neutral(.15f), onSurfaceVariant = neutral(.79f),
        outline = neutral(.60f), outlineVariant = neutral(.27f),
        surfaceContainerLowest = neutral(if (dark) .045f else 0f),
        surfaceContainerLow = neutral(if (dark) .14f else 0f),
        surfaceContainer = neutral(if (dark) .18f else .045f),
        surfaceContainerHigh = neutral(if (dark) .21f else .075f),
        surfaceContainerHighest = neutral(if (dark) .25f else .11f),
        surfaceBright = neutral(if (dark) .29f else 0f), surfaceDim = neutral(if (dark) .09f else .13f),
    )
}
