package com.system.location.service.ui.runtime

import android.os.Bundle
import com.system.location.service.ui.viewmodel.GnssSkyPreviewViewModel
import com.system.location.service.ui.gnss.GnssSkyPreviewCard
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import com.system.location.service.ui.navigation.setPortalPageContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.system.location.service.designsystem.components.PortalActionRow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.system.location.service.R
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.runtime.RuntimePhase
import com.system.location.service.core.runtime.RuntimeState
import com.system.location.service.core.runtime.SubmissionHealth
import com.system.location.service.designsystem.theme.PortalTheme
import com.system.location.service.runtime.BackgroundGuidance
import com.system.location.service.runtime.ScenarioRuntime
import com.system.location.service.ui.displayStates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

open class RuntimeComposeFragment : Fragment() {
    private val sky by viewModels<GnssSkyPreviewViewModel>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setPortalPageContent(this@RuntimeComposeFragment) {
            PortalTheme {
                RuntimeScreen { active, system -> GnssSkyPreviewCard(sky, active, system) }
            }
        }
    }
}

// Filter position-only changes before they reach Compose. Route progress still updates at 5 Hz.
private fun RuntimeState.controlsOnly() = copy(sample = null, lastUpdateAt = null, submissionHealth = SubmissionHealth())

@Composable
private fun RuntimeScreen(sky: @Composable (Boolean, Boolean) -> Unit) {
    val controls by remember {
        ScenarioRuntime.state.displayStates().map { it.controlsOnly() }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = remember { ScenarioRuntime.state.value.controlsOnly() })
    val backend by remember { derivedStateOf { controls.backend } }
    val suggestion by remember { derivedStateOf { controls.error?.suggestion } }
    val active by remember { derivedStateOf { controls.isActive } }
    val context = LocalContext.current
    val strings = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var environment by remember { mutableStateOf<RuntimeEnvironment?>(null) }
    var environmentCheckFailed by remember { mutableStateOf(false) }
    var backgroundRestricted by remember { mutableStateOf(false) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val result = withContext(Dispatchers.IO) {
                runCatching { RuntimeEnvironment.inspect(context.applicationContext) }
            }
            environment = result.getOrNull()
            environmentCheckFailed = result.isFailure
            backgroundRestricted = BackgroundGuidance.isRestricted(context)
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "device") {
                Text(strings.getString(R.string.radio_device), style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                val env = environment
                if (env == null) {
                    Text(
                        if (environmentCheckFailed) strings.getString(R.string.radio_check_error) else strings.getString(R.string.radio_checking),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    RuntimeDeviceIndicators(backend, env)
                }
                suggestion?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall)
                }
                if (backgroundRestricted) {
                    PortalActionRow(
                        strings.getString(R.string.background_guidance),
                        strings.getString(R.string.background_restricted_playback),
                        onClick = { BackgroundGuidance.show(context) },
                    )
                }
                HorizontalDivider(Modifier.padding(top = 12.dp))
            }
            item {
                MotionDashboard(
                    state = controls,
                    onPauseResume = {
                        if (controls.phase == RuntimePhase.PAUSED) ScenarioRuntime.resume()
                        else ScenarioRuntime.pause()
                    },
                    onStop = { ScenarioRuntime.stop() },
                )
            }
            val system = backend != BackendType.MOCK_PROVIDER
            if (system) {
                item(key = "overview") { RadioDashboard() }
            }
            item(key = "sky") { sky(active, system) }
            if (system) item(key = "stations") { StationDashboard() }

        }
    }
}
