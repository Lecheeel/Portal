package com.system.location.service.debug

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.system.location.service.designsystem.theme.PortalTheme
import com.system.location.service.ui.gnss.GnssPolicyControls
import com.system.location.service.ui.settings.AppearanceScreen

/** Exercise the real language picker without changing device display settings or map consent. */
class LanguageTestActivity : AppCompatActivity() {
    var showSatellitePolicy by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        setContent {
            val density = Density(LocalDensity.current.density, fontScale = 1.3f)
            CompositionLocalProvider(LocalDensity provides density) {
                PortalTheme {
                    Box(Modifier.widthIn(max = 320.dp)) {
                        if (showSatellitePolicy) {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                GnssPolicyControls(enabled = false, onChanged = {})
                            }
                        } else AppearanceScreen()
                    }
                }
            }
        }
    }
}
