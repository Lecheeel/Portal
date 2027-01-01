package com.system.location.service.ui.home

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.location.LocationCompat
import androidx.core.location.LocationListenerCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.amap.api.location.AMapLocationClient
import com.amap.api.location.AMapLocationClientOption
import com.system.location.service.MainActivity
import com.system.location.service.R
import com.system.location.service.core.geo.CoordinateTransform
import com.system.location.service.core.geo.Gcj02
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.core.repository.SavedRoute
import com.system.location.service.data.repository.LibraryRepositories
import com.system.location.service.data.repository.toHistorical
import com.system.location.service.designsystem.theme.PortalTheme
import com.system.location.service.ext.lastKnownLat
import com.system.location.service.ext.lastKnownLng
import com.system.location.service.ext.wgs84
import com.system.location.service.maps.MapLine
import com.system.location.service.maps.MapLocationBadge
import com.system.location.service.maps.MapProvider
import com.system.location.service.maps.MapServices
import com.system.location.service.maps.PlaceSuggestion
import com.system.location.service.maps.PortalMapView
import com.system.location.service.maps.mapProvider
import com.system.location.service.maps.satelliteMap
import com.system.location.service.ui.mock.RockerOverlay
import com.system.location.service.ui.viewmodel.AMapViewModel
import com.system.location.service.ui.viewmodel.MockServiceViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Compose home screen; the map remains an AndroidView and owns its SDK lifecycle. */
open class HomeComposeFragment : Fragment() {
    private val replayModel by activityViewModels<com.system.location.service.ui.viewmodel.QuickReplayViewModel>()
    private val mapModel by activityViewModels<AMapViewModel>()
    private val mockModel by activityViewModels<MockServiceViewModel>()
    private val targetState = kotlinx.coroutines.flow.MutableStateFlow(HomeTarget())
    private val libraryState = kotlinx.coroutines.flow.MutableStateFlow(HomeLibraryState())
    private var libraryLoad: Job? = null
    private var libraryRequest = 0L
    private var startInFlight = false
    private var startCells by androidx.compose.runtime.mutableStateOf<StartCells?>(null)
    private var selectionRevision = 0L
    private var restoredKind: String? = null
    private var restoredId: String? = null
    private var map: PortalMapView? = null
    private var targetMarker: com.system.location.service.maps.MapOverlay? = null
    private var routeLine: MapLine? = null
    private var systemLocation: LocationManager? = null
    private var locationListener: android.location.LocationListener? = null

    private var cameraPolicy = HomeCameraPolicy()
    private val locationState = kotlinx.coroutines.flow.MutableStateFlow(HomeLocationState())
    private var amapLocation: AMapLocationClient? = null
    private var locationTimeout: Job? = null
    private var providerReceiverRegistered = false
    private val providerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == LocationManager.PROVIDERS_CHANGED_ACTION) startRealLocation()
        }
    }
    private val locationPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasLocationPermission()) locate() else showLocationIssue(HomeLocationIssue.PERMISSION)
    }
    private val overlayPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (com.system.location.service.android.window.OverlayUtils.hasOverlayPermissions(requireContext())) {
            if (!RockerOverlay.setEnabled(true)) {
                Toast.makeText(requireContext(), getString(R.string.home_overlay_error), Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(requireContext(), getString(R.string.home_overlay_denied), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoredKind = savedInstanceState?.getString("home.target.kind")
        restoredId = savedInstanceState?.getString("home.target.id")
        if (restoredKind == "point" && restoredId == null && savedInstanceState != null) {
            val point = Wgs84(savedInstanceState.getDouble("home.target.lat"), savedInstanceState.getDouble("home.target.lon"))
            targetState.value = HomeTarget(HomeSelection.Point(point, savedInstanceState.getString("home.target.name"),
                address = savedInstanceState.getString("home.target.address").orEmpty()))
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                mockModel.runtimeState.collect { runtime ->
                    renderRuntimePosition()
                    if (runtime.isActive || startInFlight) {
                        stopRealLocation()
                        locationState.value = locationState.value.copy(loading = false, issue = null)
                    } else startRealLocation()
                }
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            PortalTheme {
                startCells?.let { StartCellDialog(it) }
                HomeScreen(
                    mockModel = mockModel,
                    replayModel = replayModel,
                    onManageReplay = { findNavController().navigate(R.id.nav_environment_library) },
                    targetFlow = targetState,
                    locationFlow = locationState,
                    libraryFlow = libraryState,
                    onLocate = ::locate,
                    onLocationRecovery = ::recoverLocation,
                    onBrowse = ::browseMap,
                    createMap = ::createMap,
                    onMenu = ::openDrawer,
                    onTarget = ::setTarget,
                    onSearch = ::search,
                    onSaveLocation = ::saveLocation,
                    onRocker = ::toggleRocker,
                    onOpenTargets = ::refreshLibrary,
                    onSelection = ::selectTarget,
                    onStart = ::startSelected,
                    onCreateRoute = { findNavController().navigate(R.id.nav_route_edit) },
                    onMapType = ::toggleMapType,
                )
            }
        }
    }

    private fun createMap(context: Context): View {
        map?.let { existing ->
            if (existing.provider == context.mapProvider) {
                // The home Fragment survives on the back stack. Reattach its paused map rather
                // than synchronously initializing the vendor SDK on every return from settings.
                (existing.parent as? ViewGroup)?.removeView(existing)
                existing.satellite(context.satelliteMap)
                existing.onStart()
                existing.onResume()
                renderRuntimePosition()
                return existing
            }
            releaseMap()
        }
        val view = PortalMapView(context)
        cameraPolicy = HomeCameraPolicy()
        locationState.value = HomeLocationState()
        map = view
        view.onCreate(null)
        if (targetState.value.selection == null && restoredKind == null) mapModel.markedLoc?.let { point ->
            targetState.value = HomeTarget(HomeSelection.Point(Wgs84(point.first, point.second), mapModel.markName, address = mapModel.markAddress))
        }
        renderSelection(moveCamera = true)
        renderRuntimePosition()
        if (targetState.value.selection == null && mapModel.markedLoc == null) {
            mockModel.runtimeState.value.takeIf { it.isActive }?.sample?.let { sample ->
                cameraPolicy.userMovedCamera()
                view.move(CoordinateTransform.toGcj02(sample.coordinate), 16.5f)
                locationState.value = locationState.value.copy(mapVisible = true, loading = false)
            }
        }
        view.onClick { point ->
            val wgs = CoordinateTransform.toWgs84(point)
            setTarget(wgs.latitude to wgs.longitude, null)
        }
        view.onStart()
        view.onResume()
        view.post {
            if (map === view && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) startRealLocation()
        }
        return view
    }

    private fun openDrawer() {
        val activity = activity as? MainActivity ?: return
        activity.openDrawer()
    }

    private fun setTarget(wgs: Pair<Double, Double>, name: String?, street: String = "") {
        val point = HomeSelection.Point(Wgs84(wgs.first, wgs.second), name, address = street)
        selectTarget(point)
        if (!name.isNullOrBlank() && street.isNotBlank()) return
        val revision = selectionRevision
        val map = map ?: return
        val gcj = CoordinateTransform.toGcj02(point.coordinate)
        viewLifecycleOwner.lifecycleScope.launch {
            val address = withContext(Dispatchers.IO) {
                runCatching { MapServices(map.context.applicationContext, map.provider).address(gcj) }.getOrNull()
            }
            if (address != null && selectionRevision == revision) {
                val resolved = point.copy(
                    name = name?.takeIf { it.isNotBlank() } ?: address.title.ifBlank { address.address },
                    address = street.ifBlank { address.address },
                )
                mapModel.markName = resolved.name
                mapModel.markAddress = resolved.address
                targetState.value = targetState.value.copy(selection = resolved)
            }
        }
    }

    private fun selectTarget(selection: HomeSelection) {
        selectionRevision++
        restoredKind = null
        restoredId = null
        targetState.value = HomeTarget(selection, busy = startInFlight)
        renderSelection(moveCamera = true)
    }

    private fun renderSelection(moveCamera: Boolean = false) {
        val selected = targetState.value.selection
        routeLine?.remove()
        routeLine = null
        targetMarker?.remove()
        targetMarker = null
        val point = when (selected) {
            is HomeSelection.Point -> selected.coordinate
            is HomeSelection.Route -> selected.saved.route.points.first()
            null -> null
        }
        com.system.location.service.environment.NearbyCellsController.setTarget(point)
        mapModel.markedLoc = (selected as? HomeSelection.Point)?.coordinate?.let { it.latitude to it.longitude }
        mapModel.markName = (selected as? HomeSelection.Point)?.name
        mapModel.markAddress = (selected as? HomeSelection.Point)?.address.orEmpty()

        if (point == null) return
        cameraPolicy.userMovedCamera()
        locationState.value = locationState.value.copy(mapVisible = true)
        val map = map ?: return
        val gcj = CoordinateTransform.toGcj02(point)
        targetMarker = map.marker(gcj, targetState.value.name ?: getString(R.string.home_pending),
            label = MapLocationBadge(map.context, false, getString(R.string.home_marker)), anchorY = 44f / 64f)
        if (selected is HomeSelection.Route) {
            val geometry = selected.saved.route.points.map(CoordinateTransform::toGcj02)
            routeLine = map.line(geometry, Color.argb(200, 59, 130, 246), 12f)
            if (moveCamera) map.fit(geometry, (72 * resources.displayMetrics.density).toInt())
        } else if (moveCamera) map.move(gcj, 16.5f, animate = true)
    }

    private fun refreshLibrary() {
        val request = ++libraryRequest
        libraryLoad?.cancel()
        val revision = selectionRevision
        libraryState.value = libraryState.value.copy(busy = true, error = null)
        targetState.value = targetState.value.copy(busy = true)
        libraryLoad = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    LibraryRepositories.ensureMigrated()
                    HomeLibraryState(
                        routes = LibraryRepositories.routes.list().sortedWith(compareByDescending<SavedRoute> { it.favorite }.thenBy { it.route.name }),
                        locations = LibraryRepositories.locations.list().sortedBy { it.name },
                    )
                }
                libraryState.value = loaded
                if (selectionRevision == revision) {
                    val old = targetState.value.selection
                    val selected = when (restoredKind) {
                        "route" -> loaded.routes.firstOrNull { it.route.id == restoredId }?.let(HomeSelection::Route)
                        "point" -> if (restoredId != null) loaded.locations.firstOrNull { it.id == restoredId }
                            ?.let { HomeSelection.Point(it.coordinate, it.name, it.id, it.address) } else old
                        else -> old?.refreshed(loaded.routes, loaded.locations)
                    }
                    val missing = selected == null && (old != null || restoredId != null)
                    restoredKind = null
                    restoredId = null
                    targetState.value = HomeTarget(selected, busy = startInFlight, message = if (missing) getString(R.string.home_deleted) else null)
                    renderSelection(moveCamera = old != selected)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                libraryState.value = libraryState.value.copy(busy = false, error = getString(R.string.home_library_error))
                if (selectionRevision == revision) targetState.value = targetState.value.copy(busy = startInFlight, message = getString(R.string.home_reselect))
            } finally {
                if (libraryRequest == request && selectionRevision == revision) targetState.value = targetState.value.copy(busy = startInFlight)
            }
        }
    }

    private fun startSelected() {
        val selected = targetState.value.selection ?: return
        if (startInFlight || targetState.value.busy) return
        startInFlight = true
        stopRealLocation()
        val revision = selectionRevision
        targetState.value = targetState.value.copy(busy = true)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val current = withContext(Dispatchers.IO) {
                    LibraryRepositories.ensureMigrated()
                    when (selected) {
                        is HomeSelection.Route -> LibraryRepositories.routes.get(selected.saved.route.id)?.let(HomeSelection::Route)
                        is HomeSelection.Point -> if (selected.savedId == null) selected else LibraryRepositories.locations.get(selected.savedId)
                            ?.let { HomeSelection.Point(it.coordinate, it.name, it.id, it.address) }
                    }
                }
                if (revision != selectionRevision) return@launch
                targetState.value = HomeTarget(current, busy = true,
                    message = if (current == null) getString(R.string.home_deleted) else null)
                renderSelection()
                current?.let {
                    val suggestion = StartCells(when (it) {
                        is HomeSelection.Point -> it.coordinate
                        is HomeSelection.Route -> it.saved.route.points.first()
                    })
                    if (suggestion.needed(requireContext())) {
                        startCells = suggestion
                        val action = try { suggestion.answer.await() } finally { startCells = null }
                        if (revision != selectionRevision || action == StartCells.Action.CANCEL ||
                            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@launch
                        if (action == StartCells.Action.ENABLE && suggestion.needed(requireContext())) {
                            com.system.location.service.environment.NearbyCellsController.chooseMode(
                                com.system.location.service.environment.NearbyCellsController.Mode.AUTO)
                        }
                    }
                    val started = it.start(
                        point = { point -> mockModel.startPoint(point.coordinate.latitude to point.coordinate.longitude, point.name ?: getString(R.string.target_location)) },
                        route = { route -> mockModel.startRoute(route.toHistorical()) },
                    )
                    if (!started) Toast.makeText(requireContext(), mockModel.failureMessage(), Toast.LENGTH_LONG).show()
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (revision == selectionRevision) targetState.value = targetState.value.copy(message = getString(R.string.home_start_error))
            } finally {
                startInFlight = false
                targetState.value = targetState.value.copy(busy = libraryState.value.busy)
                if (!mockModel.runtimeState.value.isActive) startRealLocation()
            }
        }
    }

    private fun search(query: String, result: (List<PlaceSuggestion>) -> Unit) {
        if (query.isBlank()) return
        val map = map ?: return
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val suggestions = try {
                withContext(Dispatchers.IO) { MapServices(appContext, map.provider).suggestions(query) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (_: Exception) { emptyList() }
            result(suggestions)
        }
    }

    private fun saveLocation(name: String, address: String, lat: Double, lon: Double) {
        lifecycleScope.launch {
            val result = mockModel.saveLocation(name, address, lat, lon).await()
            Toast.makeText(
                requireContext(),
                if (result.isSuccess) getString(R.string.home_saved_point) else getString(R.string.home_save_error, result.exceptionOrNull()?.message),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private fun toggleRocker() {
        if (!com.system.location.service.android.window.OverlayUtils.hasOverlayPermissions(requireContext())) {
            Toast.makeText(requireContext(), getString(R.string.home_overlay_permission), Toast.LENGTH_SHORT).show()
            runCatching {
                overlayPermission.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:${requireContext().packageName}")))
            }.onFailure {
                Toast.makeText(requireContext(), getString(R.string.home_overlay_settings), Toast.LENGTH_LONG).show()
            }
        } else if (RockerOverlay.isVisible) {
            RockerOverlay.setEnabled(false)
        } else if (!RockerOverlay.setEnabled(true)) {
            Toast.makeText(requireContext(), getString(R.string.home_overlay_error), Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggleMapType(): Boolean {
        val map = map ?: return false
        val next = !requireContext().satelliteMap
        map.satellite(next)
        requireContext().satelliteMap = next
        return next
    }

    override fun onStart() {
        super.onStart()
        map?.onStart()
        if (!providerReceiverRegistered) {
            ContextCompat.registerReceiver(requireContext(), providerReceiver,
                IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION), ContextCompat.RECEIVER_EXPORTED)
            providerReceiverRegistered = true
        }
        startRealLocation()
        refreshLibrary()
    }

    override fun onResume() {
        super.onResume()
        map?.onResume()
        startRealLocation()
    }

    override fun onStop() {
        startCells?.answer?.complete(StartCells.Action.CANCEL)
        if (providerReceiverRegistered) {
            requireContext().unregisterReceiver(providerReceiver)
            providerReceiverRegistered = false
        }
        stopRealLocation()
        // A paused Fragment can still be visible in the exit or predictive-back transition.
        // Stop the SDK only when its surface is no longer part of that visible page.
        map?.onStop()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        map?.onSaveInstanceState(outState)
        val selected = targetState.value.selection
        outState.putString("home.target.kind", when (selected) {
            is HomeSelection.Route -> "route"
            is HomeSelection.Point -> "point"
            null -> restoredKind
        })
        outState.putString("home.target.id", when (selected) {
            is HomeSelection.Route -> selected.saved.route.id
            is HomeSelection.Point -> selected.savedId
            null -> restoredId
        })
        if (selected is HomeSelection.Point) {
            outState.putDouble("home.target.lat", selected.coordinate.latitude)
            outState.putDouble("home.target.lon", selected.coordinate.longitude)
            outState.putString("home.target.name", selected.name)
            outState.putString("home.target.address", selected.address)
        }
    }

    override fun onDestroyView() {
        libraryLoad?.cancel()
        stopRealLocation()
        // onStop suspends rendering and location requests before the view is removed.
        // Keep only this Fragment's map; Activity recreation and Fragment removal release it.
        (map?.parent as? ViewGroup)?.removeView(map)
        super.onDestroyView()
    }

    override fun onDestroy() {
        releaseMap()
        super.onDestroy()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (view == null) releaseMap()
    }

    private fun releaseMap() {
        map?.onDestroy()
        map = null
        targetMarker = null
        routeLine = null
    }

    private fun hasLocationPermission() = listOf(
        Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
    ).any { ContextCompat.checkSelfPermission(requireContext(), it) == PackageManager.PERMISSION_GRANTED }

    private fun showLocationIssue(issue: HomeLocationIssue) {
        locationTimeout?.cancel()
        locationState.value = locationState.value.copy(loading = false, issue = issue)
    }

    private fun recoverLocation() {
        when (locationState.value.issue) {
            HomeLocationIssue.PERMISSION -> {
                val requested = requireContext().getSharedPreferences("home_location", Context.MODE_PRIVATE)
                val deniedPermanently = requested.getBoolean("requested", false) &&
                    !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) &&
                    !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (deniedPermanently) {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:${requireContext().packageName}")))
                } else {
                    requested.edit().putBoolean("requested", true).apply()
                    locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            }
            HomeLocationIssue.DISABLED -> startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            else -> locate()
        }
    }

    private fun browseMap() {
        cameraPolicy.userMovedCamera()
        // An explicit browse action uses a world overview, never an implied Beijing fix.
        map?.move(Gcj02(20.0, 0.0), 2f)
        locationState.value = locationState.value.copy(mapVisible = true)
    }

    private fun moveCamera(move: HomeCameraPolicy.Move) {
        map?.move(CoordinateTransform.toGcj02(Wgs84(move.position.latitude, move.position.longitude)), move.zoom,
            animate = locationState.value.mapVisible)
        locationState.value = locationState.value.copy(mapVisible = true)
    }

    private fun locate() {
        val runtime = mockModel.runtimeState.value
        if (runtime.isActive) {
            runtime.sample?.coordinate?.let { point ->
                cameraPolicy.userMovedCamera()
                map?.currentPosition(CoordinateTransform.toGcj02(point), simulated = true)
                moveCamera(HomeCameraPolicy.Move(HomeCameraPolicy.Position(point.latitude, point.longitude)))
            } ?: Toast.makeText(requireContext(), getString(R.string.home_waiting), Toast.LENGTH_SHORT).show()
            return
        }
        if (!hasLocationPermission()) { stopRealLocation(); showLocationIssue(HomeLocationIssue.PERMISSION); return }
        cameraPolicy.locate(SystemClock.elapsedRealtime())?.let {
            moveCamera(it)
            locationState.value = locationState.value.copy(loading = false, issue = null)
            return
        }
        stopRealLocation()
        startRealLocation()
    }

    private fun renderRuntimePosition() {
        val view = map ?: return
        val runtime = mockModel.runtimeState.value
        val original = mapModel.originalLocation?.let { (lat, lon) -> CoordinateTransform.toGcj02(Wgs84(lat, lon)) }
        view.originalPosition(if (runtime.isActive) original else null)
        if (runtime.isActive) {
            val sample = runtime.sample
            if (sample != null) {
                view.currentPosition(CoordinateTransform.toGcj02(sample.coordinate), simulated = true)
                locationState.value = locationState.value.copy(mapVisible = true, loading = false, issue = null)
            } else view.clearCurrentPosition()
        } else {
            mapModel.currentLocation?.let { (lat, lon) ->
                view.currentPosition(CoordinateTransform.toGcj02(Wgs84(lat, lon)))
            } ?: view.clearCurrentPosition()
        }
    }

    private fun acceptRealLocation(loc: Location, point: Pair<Double, Double>) {
        if (map == null || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        val active = mockModel.runtimeState.value.isActive
        val age = if (loc.elapsedRealtimeNanos > 0L) {
            (SystemClock.elapsedRealtimeNanos() - loc.elapsedRealtimeNanos) / 1_000_000
        } else {
            // Some fused network fixes omit elapsed time; still require a recent timestamp.
            System.currentTimeMillis() - loc.time
        }
        if (LocationCompat.isMock(loc) || active || age !in 0..HomeCameraPolicy.MAX_FIX_AGE_MILLIS ||
            point.first !in -90.0..90.0 || point.second !in -180.0..180.0 ||
            point.first == 0.0 && point.second == 0.0) return
        val move = cameraPolicy.accept(point.first, point.second, age, SystemClock.elapsedRealtime(), LocationCompat.isMock(loc), active)
        mapModel.currentLocation = point
        mapModel.rememberOriginalLocation(point, LocationCompat.isMock(loc), active)
        map?.currentPosition(CoordinateTransform.toGcj02(Wgs84(point.first, point.second)))
        requireContext().lastKnownLat = point.first
        requireContext().lastKnownLng = point.second
        move?.let(::moveCamera)
        locationTimeout?.cancel()
        locationState.value = locationState.value.copy(loading = false, issue = null)
    }

    @Suppress("MissingPermission")
    private fun startRealLocation() {
        val map = map ?: return
        if (mockModel.runtimeState.value.isActive || startInFlight) {
            stopRealLocation()
            locationState.value = locationState.value.copy(loading = false, issue = null)
            return
        }
        if (!hasLocationPermission()) { stopRealLocation(); showLocationIssue(HomeLocationIssue.PERMISSION); return }
        val manager = requireContext().getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager == null) { showLocationIssue(HomeLocationIssue.UNAVAILABLE); return }
        if (!manager.isLocationEnabled) { stopRealLocation(); showLocationIssue(HomeLocationIssue.DISABLED); return }
        if (amapLocation != null || locationListener != null) return
        locationState.value = locationState.value.copy(loading = true, issue = null)
        locationTimeout?.cancel()
        locationTimeout = viewLifecycleOwner.lifecycleScope.launch {
            delay(20_000)
            showLocationIssue(HomeLocationIssue.TIMEOUT)
        }
        systemLocation = manager
        // Consent is completed by MainActivity before this view is created. Only the selected
        // provider's client is initialized; Tencent never initializes AMap for positioning.
        if (map.provider == MapProvider.AMAP) {
            runCatching {
                AMapLocationClient(requireContext()).also { client ->
                    amapLocation = client
                    client.setLocationOption(AMapLocationClientOption().apply {
                        locationMode = AMapLocationClientOption.AMapLocationMode.Hight_Accuracy
                        isOnceLocation = false
                        isNeedAddress = false
                        isLocationCacheEnable = false
                        interval = 1_000
                    })
                    client.setLocationListener { loc ->
                        if (amapLocation !== client || loc == null) return@setLocationListener
                        if (loc.errorCode == 0) acceptRealLocation(loc, loc.wgs84)
                    }
                    client.startLocation()
                }
            }.onFailure { stopRealLocation(); showLocationIssue(HomeLocationIssue.UNAVAILABLE) }
        } else {
            val listener = object : LocationListenerCompat {
                override fun onLocationChanged(location: Location) {
                    if (locationListener === this) acceptRealLocation(location, location.latitude to location.longitude)
                }
                override fun onProviderDisabled(provider: String) {
                    if (!manager.isLocationEnabled) showLocationIssue(HomeLocationIssue.DISABLED)
                }
                override fun onProviderEnabled(provider: String) {
                    if (!locationState.value.loading && locationState.value.issue != null) locate()
                }
            }
            locationListener = listener
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .filter { it in manager.allProviders }
            val registered = providers.count { provider ->
                runCatching {
                    manager.requestLocationUpdates(provider, 1_000L, 0f, listener, android.os.Looper.getMainLooper())
                }.isSuccess
            }
            if (registered == 0) { stopRealLocation(); showLocationIssue(HomeLocationIssue.UNAVAILABLE) }
            // A recent system fix can avoid an unnecessary wait. Old and mock fixes are rejected.
            providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
                .sortedByDescending { it.elapsedRealtimeNanos }
                .firstOrNull { !LocationCompat.isMock(it) }?.let { acceptRealLocation(it, it.latitude to it.longitude) }
        }
    }

    private fun stopRealLocation() {
        locationTimeout?.cancel()
        locationTimeout = null
        val client = amapLocation
        amapLocation = null
        client?.let { runCatching { it.stopLocation(); it.onDestroy() } }
        locationListener?.let { listener -> runCatching { systemLocation?.removeUpdates(listener) } }
        locationListener = null
        systemLocation = null
    }
}
