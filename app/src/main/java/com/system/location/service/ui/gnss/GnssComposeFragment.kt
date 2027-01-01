package com.system.location.service.ui.gnss

import android.location.Location
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableIntStateOf
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme

import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.ComposeView
import com.system.location.service.ui.navigation.setPortalPageContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.system.location.service.ui.viewmodel.GnssViewModel
import com.system.location.service.ui.viewmodel.GnssSetting
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.R
import com.system.location.service.android.widget.SatelliteRadarView
import com.system.location.service.core.backend.BackendType
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.designsystem.components.PortalSectionTitle
import com.system.location.service.designsystem.components.PortalSwitchRow
import com.system.location.service.designsystem.theme.PortalSpacing
import com.system.location.service.designsystem.theme.PortalTheme
import com.system.location.service.runtime.ScenarioRuntime

/**
 * Compose replacement for the satellite tab. The Radar View remains a custom Android View and is
 * hosted through AndroidView; all surrounding content and controls are Compose.
 */
class GnssComposeFragment : Fragment() {
    private val replayModel by activityViewModels<com.system.location.service.ui.viewmodel.QuickReplayViewModel>()
    private val model by viewModels<GnssViewModel>()
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setPortalPageContent(this@GnssComposeFragment) {
            PortalTheme {
                GnssScreen(model, replayModel)
            }
        }
    }
}

@Composable
private fun GnssScreen(model: GnssViewModel,
    replayModel: com.system.location.service.ui.viewmodel.QuickReplayViewModel) {
    val context = LocalContext.current
    val strings = LocalResources.current
    val runtime by ScenarioRuntime.state.collectAsStateWithLifecycle()
    var permissionRevision by remember { mutableIntStateOf(0) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionRevision++
    }
    val control by model.state.collectAsStateWithLifecycle()
    val replay by replayModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(replay.busy, runtime.backend, runtime.phase) {
        if (!replay.busy) model.refresh()
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val hookReady = runtime.backend != BackendType.MOCK_PROVIDER && runtime.isActive

    LaunchedEffect(lifecycle, model) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            ScenarioRuntime.state.map { it.backend to it.phase }.distinctUntilChanged().collect { model.refresh() }
        }
    }
    val (satellites, observationMessage) = observeSatellites(runtime.isActive, permissionRevision)
    val inView = satellites.size
    val inUse = satellites.count { it.usedInFix }
    val averageCn0 = satellites.filter { it.usedInFix && it.snr > 0f }.map { it.snr }.average()
        .takeIf { it.isFinite() }
    val systems = satellites.groupingBy { it.constellationType }.eachCount()
        .toSortedMap().map { (type, count) ->
            val name = constellationName(context, type)
            "$name：$count"
        }.joinToString("   ").ifEmpty { strings.getString(R.string.sat_none) }


    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(PortalSpacing.xl, PortalSpacing.xl, PortalSpacing.xl, 40.dp),
            verticalArrangement = Arrangement.spacedBy(PortalSpacing.lg),
        ) {
            item(key = "quick-replay") {
                com.system.location.service.ui.mock.QuickReplayCard(replayModel, environment = false)
            }
            item(key = "sky") {
                PortalCard(modifier = Modifier.animateContentSize()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(painterResource(R.drawable.baseline_satellite_alt_24), null, tint = MaterialTheme.colorScheme.primary)
                        PortalSectionTitle(strings.getString(R.string.sat_chart))
                    }
                    AndroidView(
                        factory = { SatelliteRadarView(it, null) },
                        update = { it.setSatellites(satellites); it.setActive(lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) },
                        onReset = null,
                        onRelease = { it.setActive(false) },
                        modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 280.dp).fillMaxWidth().aspectRatio(1f),
                    )
                    AnimatedVisibility(visible = satellites.isEmpty()) {
                        Text(
                            observationMessage,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                    if (satellites.isEmpty()) {
                        if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                            TextButton({ permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) }) {
                                Text(strings.getString(R.string.sat_permission))
                            }
                        } else TextButton({ permissionRevision++ }) { Text(strings.getString(R.string.sat_again)) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GnssMetric(strings.getString(R.string.sat_available), strings.getString(R.string.sat_count, inView), Modifier.weight(1f))
                        GnssMetric(strings.getString(R.string.sat_used), strings.getString(R.string.sat_count, inUse), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(PortalSpacing.md))
                    GnssMetric(strings.getString(R.string.sat_average), averageCn0?.let { "%.1f dB-Hz".format(it) } ?: "— dB-Hz", Modifier.fillMaxWidth())
                    Spacer(Modifier.height(PortalSpacing.lg))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(PortalSpacing.md))
                    Text(strings.getString(R.string.sat_system), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(PortalSpacing.xs))
                    Text(systems, style = MaterialTheme.typography.bodyMedium)
                }
            }
            item(key = "control") {
                PortalCard(modifier = Modifier.animateContentSize()) {
                    PortalSectionTitle(strings.getString(R.string.sat_controls))
                    Spacer(Modifier.height(PortalSpacing.sm))
                    Button(
                        onClick = model::toggle,
                        enabled = hookReady && !control.busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        AnimatedContent(targetState = control.running, label = "gnssControl") { running ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(painterResource(if (running) R.drawable.baseline_stop_24 else R.drawable.rounded_play_arrow_24), null, Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (running) strings.getString(R.string.sat_stop) else strings.getString(R.string.sat_start))
                            }
                        }
                    }
                    control.message?.let { message ->
                        Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    }
                    AnimatedVisibility(visible = !hookReady) {
                        Text(
                            strings.getString(R.string.sat_backend),
                            modifier = Modifier.padding(top = PortalSpacing.sm),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item(key = "settings") {
                PortalCard {
                    PortalSectionTitle(strings.getString(R.string.sat_features))
                    PortalSwitchRow(
                        title = strings.getString(R.string.sat_fence),
                        checked = control.geofence,
                        onCheckedChange = if (control.busy || runtime.backend == BackendType.MOCK_PROVIDER) null else ({ enabled: Boolean ->
                            model.setPreference(GnssSetting.GEOFENCE, enabled)
                        }),
                    )
                    PortalSwitchRow(
                        title = strings.getString(R.string.sat_geocode),
                        subtitle = strings.getString(R.string.sat_geocode_hint),
                        checked = control.fromLocation,
                        onCheckedChange = if (control.busy || runtime.backend == BackendType.MOCK_PROVIDER) null else ({ enabled: Boolean ->
                            model.setPreference(GnssSetting.FROM_LOCATION, enabled)
                        }),
                    )
                    PortalSwitchRow(
                        title = strings.getString(R.string.sat_nmea),
                        checked = control.nmea,
                        onCheckedChange = if (control.busy || runtime.backend == BackendType.MOCK_PROVIDER) null else ({ enabled: Boolean ->
                            model.setPreference(GnssSetting.NMEA, enabled)
                        }),
                    )
                }
            }
            item(key = "requirements") {
                Text(
                    strings.getString(R.string.sat_data),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun GnssMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge)
        }
    }
}
