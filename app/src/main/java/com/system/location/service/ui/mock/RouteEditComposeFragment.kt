package com.system.location.service.ui.mock

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.system.location.service.R
import android.graphics.Color
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import com.system.location.service.core.planning.DraftPhase
import android.graphics.Point
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import com.system.location.service.ui.navigation.setPortalPageContent
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.system.location.service.core.geo.CoordinateTransform
import com.system.location.service.core.geo.Gcj02
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.core.planning.DrawingMode
import com.system.location.service.core.planning.Endpoint
import com.system.location.service.core.planning.MapCamera
import com.system.location.service.core.planning.RouteDraft
import com.system.location.service.core.scenario.Route
import com.system.location.service.core.scenario.RouteMode
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.designsystem.theme.PortalSpacing
import com.system.location.service.designsystem.theme.PortalTheme
import com.system.location.service.ext.lastKnownLat
import com.system.location.service.ext.lastKnownLng
import com.system.location.service.maps.MapLine
import com.system.location.service.maps.MapServices
import com.system.location.service.maps.PlaceSuggestion
import com.system.location.service.maps.PortalMapView
import com.system.location.service.ui.CallbackScheduler
import com.system.location.service.ui.viewmodel.RouteEditViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

/**
 * Compose route editor. The map and its gesture layer stay as Android Views because they are SDK
 * surfaces; all controls, dialogs and editor chrome are Compose.
 */
open class RouteEditComposeFragment : Fragment() {
    private val model by viewModels<RouteEditViewModel>()
    private var mapView: PortalMapView? = null
    private var gestureLayout: RouteGestureLayout? = null
    private var previewLine: MapLine? = null
    private var strokeCoordinator: StrokePreviewCoordinator<Gcj02, Gcj02>? = null
    private var lastScreenPoint: Point? = null
    private var mapState: Bundle? = null
    private var mapLifecycleObserver: LifecycleEventObserver? = null
    private var cameraRestored = false
    private var renderedKey: String? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        cameraRestored = false
        renderedKey = null
        mapState = savedInstanceState
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setPortalPageContent(this@RouteEditComposeFragment) {
            PortalTheme {
                RouteEditScreen(
                    model = model,
                    createMap = ::createMap,
                    onSearch = ::search,
                    onPlace = { point ->
                        val map = mapView
                        if (map != null && cameraRestored) {
                            if (model.state.value.mode != DrawingMode.FREEHAND) model.pick(point)
                            map.move(point, 16f, true)
                        }
                    },
                )
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { model.state.collect(::render) }
                launch {
                    model.message.collect { message ->
                        if (message != null) {
                            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
                            model.clearMessage()
                        }
                    }
                }
            }
        }
    }

    private fun createMap(context: android.content.Context): View {
        val map = PortalMapView(context)
        val gesture = RouteGestureLayout(context).apply {
            addView(map, ViewGroup.LayoutParams(-1, -1))
            onStrokeTouch = { event -> handleStroke(event, map) }
        }
        map.onCreate(mapState)
        mapState = null
        map.onClick { point ->
            if (mapView === map && cameraRestored && model.state.value.mode != DrawingMode.FREEHAND) model.pick(point)
        }
        map.onCamera { camera ->
            if (mapView === map && cameraRestored) model.camera(camera)
        }
        mapView = map
        gestureLayout = gesture
        strokeCoordinator = StrokePreviewCoordinator(
            frames = object : CallbackScheduler {
                override fun post(delayMillis: Long, callback: Runnable) { gesture.postOnAnimation(callback) }
                override fun remove(callback: Runnable) { gesture.removeCallbacks(callback) }
            },
            convert = { it },
            render = { points ->
                if (mapView === map) {
                    if (previewLine == null) previewLine = map.line(points, Color.rgb(16, 185, 129))
                    else previewLine?.points(points)
                }
            },
            clearPreview = { previewLine?.remove(); previewLine = null },
            commit = { if (mapView === map) model.stroke(it) },
        )
        // Catch up even if AndroidView is first composed after START/RESUME.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> map.onStart()
                Lifecycle.Event.ON_RESUME -> map.onResume()
                // Stop accepting strokes immediately; the map remains visible until exit ends.
                Lifecycle.Event.ON_PAUSE -> discardStroke()
                Lifecycle.Event.ON_STOP -> map.onStop()
                else -> Unit
            }
        }
        mapLifecycleObserver = observer
        viewLifecycleOwner.lifecycle.addObserver(observer)
        render(model.state.value)
        return gesture
    }

    private fun render(draft: RouteDraft) {
        val map = mapView ?: return
        val gesture = gestureLayout ?: return
        if (RouteEditorActions.from(draft).restoring) {
            gesture.drawingEnabled = false
            return
        }
        if (!cameraRestored) {
            val camera = draft.camera ?: MapCamera(
                CoordinateTransform.toGcj02(Wgs84(requireContext().lastKnownLat, requireContext().lastKnownLng)),
                15f, 0f, 0f,
            )
            map.camera(camera)
            cameraRestored = true
        }
        gesture.drawingEnabled = draft.mode == DrawingMode.FREEHAND
        if (!gesture.drawingEnabled) {
            discardStroke()
        }
        val key = "${draft.start}-${draft.end}-${draft.route?.id}-${draft.strokes.size}-${draft.mode}"
        if (key == renderedKey) return
        renderedKey = key
        discardStroke()
        map.clear()
        previewLine = null
        draft.start?.let { map.marker(it, getString(R.string.end_start)) }
        draft.end?.let { map.marker(it, getString(R.string.end_finish)) }
        draft.route?.let { route ->
            if (route.points.size >= 2) {
                map.line(route.points.map { CoordinateTransform.toGcj02(it) }, Color.rgb(30, 110, 230))
            }
        }
    }

    private fun handleStroke(event: MotionEvent, map: PortalMapView) {
        if (mapView !== map || !cameraRestored || model.state.value.mode != DrawingMode.FREEHAND) return
        val stroke = strokeCoordinator ?: return
        if (event.actionMasked == MotionEvent.ACTION_CANCEL) { discardStroke(); return }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) discardStroke()
        val screen = Point(event.x.toInt(), event.y.toInt())
        val last = lastScreenPoint
        val threshold = 6 * resources.displayMetrics.density
        if (last == null || kotlin.math.hypot((screen.x - last.x).toDouble(), (screen.y - last.y).toDouble()) >= threshold || event.actionMasked == MotionEvent.ACTION_UP) {
            // Project each accepted point once; only the per-frame preview is bounded.
            stroke.add(map.project(screen))
            lastScreenPoint = screen
        }
        if (event.actionMasked == MotionEvent.ACTION_UP) { stroke.finish(); lastScreenPoint = null }
    }

    private fun discardStroke() {
        strokeCoordinator?.cancel()
        lastScreenPoint = null
    }

    private suspend fun search(query: String): List<PlaceSuggestion> {
        val map = mapView ?: return emptyList()
        return MapServices(requireContext().applicationContext, map.provider).suggestions(query)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        mapView?.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        mapLifecycleObserver?.let { viewLifecycleOwner.lifecycle.removeObserver(it) }
        mapLifecycleObserver = null
        cameraRestored = false
        gestureLayout?.onStrokeTouch = null
        discardStroke()
        strokeCoordinator = null
        mapView?.onDestroy()
        mapView = null
        gestureLayout = null
        renderedKey = null
        mapState = null
        super.onDestroyView()
    }
}

private data class EditorSearch(val query: String, val generation: Long, val endpoint: Endpoint, val attempt: Long)

@Composable
private fun RouteEditScreen(
    model: RouteEditViewModel,
    createMap: (android.content.Context) -> View,
    onSearch: suspend (String) -> List<PlaceSuggestion>,
    onPlace: (Gcj02) -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val strings = LocalResources.current
    val draft by model.state.collectAsStateWithLifecycle()
    val actions = RouteEditorActions.from(draft)
    val restoring = actions.restoring
    val planning = actions.planning
    val hasGeometry = actions.hasGeometry
    var query by rememberSaveable { mutableStateOf("") }
    var request by remember { mutableStateOf<EditorSearch?>(null) }
    var searchAttempt by remember { mutableStateOf(0L) }
    var searching by remember { mutableStateOf(false) }
    var searchMessage by remember { mutableStateOf<String?>(null) }
    var suggestions by remember { mutableStateOf<List<PlaceSuggestion>>(emptyList()) }
    var clearDialog by rememberSaveable { mutableStateOf(false) }
    var pendingMode by rememberSaveable { mutableStateOf<DrawingMode?>(null) }
    var saveSnapshot by remember { mutableStateOf<Route?>(null) }
    var saveName by remember { mutableStateOf("") }
    var saveMode by remember { mutableStateOf(RouteMode.ONCE) }

    fun cancelSearch() {
        request = null
        suggestions = emptyList()
        searching = false
        searchMessage = null
    }

    LaunchedEffect(draft.generation, draft.selecting, draft.mode) { cancelSearch() }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) cancelSearch()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(request) {
        val current = request ?: return@LaunchedEffect
        try {
            val result = onSearch(current.query)
            coroutineContext.ensureActive()
            if (request != current || model.state.value.generation != current.generation ||
                model.state.value.selecting != current.endpoint || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            ) return@LaunchedEffect
            suggestions = result
            searchMessage = if (result.isEmpty()) strings.getString(R.string.editor_not_found) else null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            coroutineContext.ensureActive()
            if (request == current && model.state.value.generation == current.generation &&
                model.state.value.selecting == current.endpoint &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            ) searchMessage = error.message ?: strings.getString(R.string.editor_search_error)
        } finally {
            // Never update state after effect disposal or cancellation.
            if (coroutineContext[kotlinx.coroutines.Job]?.isActive == true && request == current &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            ) searching = false
        }
    }

    if (clearDialog) {
        AlertDialog(
            onDismissRequest = { clearDialog = false },
            title = { Text(strings.getString(R.string.editor_clear_title)) },
            text = { Text(strings.getString(R.string.editor_clear_hint)) },
            confirmButton = { TextButton(onClick = { cancelSearch(); model.cancel(); clearDialog = false }) { Text(strings.getString(R.string.editor_clear)) } },
            dismissButton = { TextButton(onClick = { clearDialog = false }) { Text(strings.getString(R.string.editor_continue)) } },
        )
    }
    pendingMode?.let { mode ->
        AlertDialog(
            onDismissRequest = { pendingMode = null },
            title = { Text(strings.getString(R.string.editor_change_title)) },
            text = { Text(strings.getString(R.string.editor_clear_hint)) },
            confirmButton = { TextButton(onClick = { cancelSearch(); model.mode(mode); pendingMode = null }) { Text(strings.getString(R.string.editor_change)) } },
            dismissButton = { TextButton(onClick = { pendingMode = null }) { Text(strings.getString(R.string.editor_continue)) } },
        )
    }

    saveSnapshot?.let { snapshot ->
        fun save(start: Boolean) {
            val name = saveName.trim()
            if (name.isNotEmpty()) {
                model.save(snapshot, name, saveMode, start)
                saveSnapshot = null
            }
        }
        AlertDialog(
            onDismissRequest = { saveSnapshot = null },
            title = { Text(strings.getString(R.string.editor_confirm, snapshot.points.size)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(strings.getString(R.string.editor_snapshot), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(PortalSpacing.sm))
                    OutlinedTextField(
                        value = saveName,
                        onValueChange = { saveName = it },
                        singleLine = true,
                        label = { Text(strings.getString(R.string.editor_name)) },
                        isError = saveName.isBlank(),
                        supportingText = { if (saveName.isBlank()) Text(strings.getString(R.string.library_name_required)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(PortalSpacing.sm))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RouteMode.entries.forEach { mode ->
                            FilterChip(
                                selected = saveMode == mode,
                                onClick = { saveMode = mode },
                                label = { Text(stringResource(modeLabel(mode))) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(onClick = { save(false) }, enabled = saveName.isNotBlank()) { Text(strings.getString(R.string.common_save)) }
                    TextButton(onClick = { save(true) }, enabled = saveName.isNotBlank()) { Text(strings.getString(R.string.editor_save_start)) }
                }
            },
            dismissButton = { TextButton(onClick = { saveSnapshot = null }) { Text(strings.getString(R.string.common_cancel)) } },
        )
    }

    if (suggestions.isNotEmpty() && request?.generation == draft.generation && request?.endpoint == draft.selecting) {
        AlertDialog(
            onDismissRequest = { cancelSearch() },
            title = { Text(strings.getString(R.string.home_pick)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    suggestions.forEach { suggestion ->
                        TextButton(onClick = {
                            val current = request
                            val state = model.state.value
                            if (current == null || current.generation != state.generation || current.endpoint != state.selecting) {
                                cancelSearch()
                                return@TextButton
                            }
                            cancelSearch()
                            onPlace(suggestion.point)
                        }) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(suggestion.name)
                                if (suggestion.address.isNotBlank()) Text(suggestion.address, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { cancelSearch() }) { Text(strings.getString(R.string.common_cancel)) } },
        )
    }

    val editorHeader: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DrawingMode.entries.forEach { mode ->
                FilterChip(
                    selected = draft.mode == mode,
                    enabled = !restoring,
                    onClick = {
                        if (mode != draft.mode) {
                            if (hasGeometry) pendingMode = mode
                            else { cancelSearch(); model.mode(mode) }
                        }
                    },
                    label = { Text(stringResource(editorModeLabel(mode))) },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; cancelSearch() },
                enabled = !restoring,
                singleLine = true,
                label = { Text(strings.getString(R.string.home_search)) },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                enabled = query.isNotBlank() && !restoring && !searching,
                onClick = {
                    suggestions = emptyList()
                    searchMessage = null
                    searching = true
                    request = EditorSearch(query.trim(), draft.generation, draft.selecting, ++searchAttempt)
                },
            ) { Text(if (searching) strings.getString(R.string.editor_searching) else strings.getString(R.string.action_search)) }
        }
        if (searching || planning || restoring) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
        searchMessage?.let {
            Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall)
        }
        if (draft.mode == DrawingMode.PLAN) {
            Row(Modifier.padding(horizontal = 16.dp)) {
                FilterChip(
                    selected = draft.selecting == Endpoint.START,
                    enabled = !restoring,
                    onClick = { cancelSearch(); model.select(Endpoint.START) },
                    label = { Text(if (draft.start == null) strings.getString(R.string.editor_choose_start) else strings.getString(R.string.editor_start_selected)) },
                )
                Spacer(Modifier.padding(4.dp))
                FilterChip(
                    selected = draft.selecting == Endpoint.END,
                    enabled = !restoring,
                    onClick = { cancelSearch(); model.select(Endpoint.END) },
                    label = { Text(if (draft.end == null) strings.getString(R.string.editor_choose_end) else strings.getString(R.string.editor_end_selected)) },
                )
            }
        }
        AnimatedContent(targetState = draft.mode, label = "route-mode-hint",
            transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(100)) }) { mode ->
            Text(
                text = when (mode) {
                    DrawingMode.PLAN -> strings.getString(R.string.editor_plan_hint)
                    DrawingMode.POINTS -> strings.getString(R.string.editor_points_hint)
                    DrawingMode.FREEHAND -> strings.getString(R.string.editor_draw_hint)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
    val editorActions: @Composable () -> Unit = {
        PortalCard(modifier = Modifier.padding(12.dp)) {
            val status = if (restoring) strings.getString(R.string.editor_restore) else if (planning) strings.getString(R.string.editor_planning)
            else draft.statusText(context) ?: if (draft.mode == DrawingMode.PLAN) {
                strings.getString(R.string.editor_endpoints,
                    if (draft.start == null) strings.getString(R.string.editor_unset) else strings.getString(R.string.editor_set),
                    if (draft.end == null) strings.getString(R.string.editor_unset) else strings.getString(R.string.editor_set))
            } else strings.getString(R.string.editor_draw_start)
            AnimatedContent(targetState = status to (draft.phase == DraftPhase.ERROR), label = "route-editor-status",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(100)) }) { (message, failed) ->
                Text(message, style = MaterialTheme.typography.bodySmall,
                    color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(PortalSpacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (draft.mode == DrawingMode.PLAN) {
                    OutlinedButton(
                        onClick = { cancelSearch(); model.plan() },
                        enabled = actions.canPlan,
                        modifier = Modifier.weight(1f),
                    ) { Text(if (planning) strings.getString(R.string.editor_busy) else strings.getString(R.string.editor_plan)) }
                } else {
                    OutlinedButton(
                        onClick = { cancelSearch(); model.undo() },
                        enabled = actions.canUndo,
                        modifier = Modifier.weight(1f),
                    ) { Text(strings.getString(R.string.editor_undo)) }
                }
                OutlinedButton(
                    onClick = { clearDialog = true },
                    enabled = !restoring && hasGeometry,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(strings.getString(R.string.editor_clear))
                }
            }
            Spacer(Modifier.height(PortalSpacing.sm))
            Button(
                onClick = {
                    val current = model.state.value
                    if (RouteEditorActions.from(current).canSave) {
                        saveSnapshot = current.route?.frozen()
                        saveName = strings.getString(if (current.mode == DrawingMode.PLAN) R.string.editor_map_name else R.string.editor_manual_name)
                        saveMode = RouteMode.ONCE
                    }
                },
                enabled = actions.canSave,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(strings.getString(R.string.editor_save)) }
        }
    }
    val editorMap = remember {
        movableContentOf {
            AndroidView(factory = { ctx -> createMap(ctx) }, modifier = Modifier.fillMaxSize())
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Keep a usable map viewport when the toolbar, keyboard or large text reduces height.
            if (maxHeight < 480.dp && maxWidth >= 600.dp) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.width(320.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        editorHeader()
                        editorActions()
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) { editorMap() }
                }
            } else if (maxHeight < 600.dp) {
                // Scroll controls independently so a narrow screen still has a drawable map.
                // The map itself stays outside scrolling parents to preserve drawing gestures.
                val headerHeight = maxHeight * .38f
                val actionsHeight = maxHeight * .34f
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxWidth().heightIn(max = headerHeight).verticalScroll(rememberScrollState())) {
                        editorHeader()
                    }
                    Column(Modifier.weight(1f).fillMaxWidth()) { editorMap() }
                    Column(Modifier.fillMaxWidth().heightIn(max = actionsHeight).verticalScroll(rememberScrollState())) {
                        editorActions()
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    editorHeader()
                    Column(Modifier.weight(1f).fillMaxWidth()) { editorMap() }
                    editorActions()
                }
            }
        }
    }
}

private fun editorModeLabel(mode: DrawingMode) = when (mode) {
    DrawingMode.PLAN -> R.string.editor_plan
    DrawingMode.POINTS -> R.string.editor_add
    DrawingMode.FREEHAND -> R.string.editor_freehand
}

private fun modeLabel(mode: RouteMode) = when (mode) {
    RouteMode.ONCE -> R.string.route_once
    RouteMode.LOOP -> R.string.library_loop
    RouteMode.PING_PONG -> R.string.route_return
}
