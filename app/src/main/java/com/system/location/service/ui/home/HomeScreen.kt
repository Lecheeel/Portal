package com.system.location.service.ui.home

import android.content.Context
import android.graphics.Color
import android.view.View
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.system.location.service.R
import com.system.location.service.core.geo.CoordinateTransform
import com.system.location.service.core.runtime.RuntimePhase
import com.system.location.service.designsystem.components.PortalCard
import com.system.location.service.maps.PlaceSuggestion
import com.system.location.service.maps.PortalMapView
import com.system.location.service.runtime.ScenarioRuntime
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import com.system.location.service.ui.CallbackScheduler
import com.system.location.service.ui.mock.RockerOverlay
import com.system.location.service.ui.viewmodel.MockServiceViewModel
import java.util.Locale
import kotlinx.coroutines.launch

internal enum class HomeLocationIssue(val message: String, val action: String) {
    PERMISSION("允许访问位置后，可将地图定位到你附近。也可直接搜索或选择坐标。", "授权位置"),
    DISABLED("系统定位已关闭，可开启定位或直接选择目标位置。", "开启定位"),
    TIMEOUT("暂时未获取到真实位置，请检查定位和网络，或移至开阔处重试。", "重新定位"),
    UNAVAILABLE("定位暂不可用，可重试或直接选择目标位置。", "重试"),
}

internal data class HomeLocationState(
    val mapVisible: Boolean = false,
    val loading: Boolean = true,
    val issue: HomeLocationIssue? = null,
)

internal data class HomeTarget(
    val selection: HomeSelection? = null,
    val busy: Boolean = false,
    val message: String? = null,
) {
    val point get() = (selection as? HomeSelection.Point)?.coordinate?.let { it.latitude to it.longitude }
    val name get() = when (selection) {
        is HomeSelection.Point -> selection.name
        is HomeSelection.Route -> selection.saved.route.name
        null -> null
    }
}

/** Consistent 48 dp touch targets with 24 dp vectors, independent of font scaling. */
@Composable
private fun HomeMapButton(icon: Int, description: String, onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )) {
        Icon(painterResource(icon), contentDescription = description, modifier = Modifier.size(24.dp))
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun HomeScreen(
    mockModel: MockServiceViewModel,
    replayModel: com.system.location.service.ui.viewmodel.QuickReplayViewModel,
    onManageReplay: () -> Unit,
    targetFlow: kotlinx.coroutines.flow.Flow<HomeTarget>,
    locationFlow: kotlinx.coroutines.flow.StateFlow<HomeLocationState>,
    libraryFlow: kotlinx.coroutines.flow.StateFlow<HomeLibraryState>,
    onLocate: () -> Unit,
    onLocationRecovery: () -> Unit,
    onBrowse: () -> Unit,
    createMap: (Context) -> View,
    onMenu: () -> Unit,
    onTarget: (Pair<Double, Double>, String?, String) -> Unit,
    onSearch: (String, (List<PlaceSuggestion>) -> Unit) -> Unit,
    onSaveLocation: (String, String, Double, Double) -> Unit,
    onRocker: () -> Unit,
    onOpenTargets: () -> Unit,
    onSelection: (HomeSelection) -> Unit,
    onStart: () -> Unit,
    onCreateRoute: () -> Unit,
    onMapType: () -> Boolean,
) {
    val context = LocalContext.current
    val runtime by remember(mockModel) {
        mockModel.runtimeState.map { HomeRuntimeUi(it.phase) }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = remember(mockModel) { HomeRuntimeUi(mockModel.runtimeState.value.phase) })
    val location by locationFlow.collectAsStateWithLifecycle()
    val target by targetFlow.collectAsStateWithLifecycle(initialValue = HomeTarget())
    val library by libraryFlow.collectAsStateWithLifecycle()
    var targetPicker by rememberSaveable { mutableStateOf(false) }
    var replayPicker by rememberSaveable { mutableStateOf(false) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    val queryState = rememberSaveable { mutableStateOf("") }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var query by queryState
    var suggestions by remember { mutableStateOf<List<PlaceSuggestion>>(emptyList()) }
    var saveDialog by remember { mutableStateOf(false) }
    var coordinateDialog by remember { mutableStateOf(false) }
    var latInput by remember { mutableStateOf("") }
    var lonInput by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    if (replayPicker) ModalBottomSheet(onDismissRequest = { replayPicker = false }) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(20.dp, 0.dp, 20.dp, 24.dp)) {
            item {
                com.system.location.service.ui.mock.QuickReplayCard(replayModel, onManage = {
                    replayPicker = false
                    onManageReplay()
                })
            }
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val requestSearch by rememberUpdatedState(onSearch)
    val searchIsExpanded by rememberUpdatedState(searchExpanded)
    val search = remember(lifecycle, context) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        DebouncedSearch<List<PlaceSuggestion>>(
            scheduler = object : CallbackScheduler {
                override fun post(delayMillis: Long, callback: Runnable) { handler.postDelayed(callback, delayMillis) }
                override fun remove(callback: Runnable) { handler.removeCallbacks(callback) }
            },
            query = { queryState.value },
            viewActive = { searchIsExpanded && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) },
            request = { text, reply -> requestSearch(text, reply) },
            render = { result ->
                suggestions = result
                if (result.isEmpty()) Toast.makeText(context, "未找到地点，请修改搜索词后重试", Toast.LENGTH_SHORT).show()
            },
        )
    }
    DisposableEffect(search, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) search.select { suggestions = emptyList() }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); search.destroy() }
    }
    fun dismissSearch() { search.select { suggestions = emptyList() } }
    fun collapseSearch() {
        dismissSearch()
        searchExpanded = false
        focusManager.clearFocus()
        keyboard?.hide()
    }
    fun submitSearch() {
        focusManager.clearFocus()
        keyboard?.hide()
        search.submit()
    }
    androidx.activity.compose.BackHandler(enabled = searchExpanded) { collapseSearch() }

    if (targetPicker) HomeTargetPicker(
        library = library,
        onSelect = { onSelection(it); targetPicker = false },
        onDismiss = { targetPicker = false },
        onRetry = onOpenTargets,
        onCreateRoute = { targetPicker = false; onCreateRoute() },
    )

    if (suggestions.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = ::dismissSearch,
            title = { Text("选择地点") },
            text = {
                LazyColumn(Modifier.height(300.dp)) {
                    items(suggestions) { suggestion ->
                        TextButton(onClick = {
                            search.select { suggestions = emptyList(); query = suggestion.name }
                            collapseSearch()
                            val wgs = CoordinateTransform.toWgs84(suggestion.point)
                            onTarget(wgs.latitude to wgs.longitude, suggestion.name, suggestion.address)
                        }) { Text("${suggestion.name}\n${suggestion.address}") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = ::dismissSearch) { Text("取消") } },
        )
    }

    val point = target.selection as? HomeSelection.Point
    if (saveDialog && point != null) {
        // Null follows the selected point as its address arrives. An explicit edit, even empty, wins.
        var editedName by remember(point.coordinate, point.savedId) { mutableStateOf<String?>(null) }
        var editedAddress by remember(point.coordinate, point.savedId) { mutableStateOf<String?>(null) }
        val coordinates = String.format(Locale.ROOT, "%.6f, %.6f", point.coordinate.latitude, point.coordinate.longitude)
        val saveName = editedName ?: point.name.orEmpty().ifBlank { point.address.ifBlank { "位置 $coordinates" } }
        val saveAddress = editedAddress ?: point.address.ifBlank { coordinates }
        AlertDialog(
            onDismissRequest = { saveDialog = false },
            title = { Text("保存至位置库") },
            text = {
                Column {
                    OutlinedTextField(saveName, { editedName = it }, label = { Text("名称") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(saveAddress, { editedAddress = it }, label = { Text("地址") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (saveName.isBlank()) {
                        Toast.makeText(context, "请填写名称并选择位置", Toast.LENGTH_SHORT).show()
                    } else {
                        onSaveLocation(saveName, saveAddress.ifBlank { saveName }, point.coordinate.latitude, point.coordinate.longitude)
                        saveDialog = false
                    }
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { saveDialog = false }) { Text("取消") } },
        )
    }

    if (coordinateDialog) {
        AlertDialog(
            onDismissRequest = { coordinateDialog = false },
            title = { Text("跳转位置") },
            text = {
                Column {
                    OutlinedTextField(latInput, { latInput = it }, label = { Text("纬度") }, singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(lonInput, { lonInput = it }, label = { Text("经度") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val lat = latInput.toDoubleOrNull()
                    val lon = lonInput.toDoubleOrNull()
                    if (lat == null || lon == null || lat !in -90.0..90.0 || lon !in -180.0..180.0) {
                        Toast.makeText(context, "坐标格式错误", Toast.LENGTH_SHORT).show()
                    } else {
                        onTarget(lat to lon, null, "")
                        coordinateDialog = false
                    }
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { coordinateDialog = false }) { Text("取消") } },
        )
    }

    var bottomPanelHeight by remember { mutableStateOf(0) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val mapTopInset = with(density) {
        (72.dp + WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()).roundToPx()
    }
    val mapBottomInset = bottomPanelHeight + with(density) {
        (24.dp + WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding()).roundToPx()
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxHeight < 500.dp
        AndroidView(
            factory = { ctx -> createMap(ctx) },
            update = {
                it.visibility = if (location.mapVisible) View.VISIBLE else View.INVISIBLE
                (it as PortalMapView).setControlInsets(mapTopInset, mapBottomInset)
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (!location.mapVisible) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {}
        }
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            HomeSearchBar(searchExpanded, query,
                onQuery = { text -> search.select { query = text; suggestions = emptyList() } },
                onExpand = { searchExpanded = true }, onCollapse = ::collapseSearch,
                onSubmit = ::submitSearch, onMenu = { collapseSearch(); onMenu() })
            if (!runtime.isActive && (location.loading || location.issue != null || !location.mapVisible)) {
                Card(modifier = Modifier.padding(end = if (compact) 64.dp else 0.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    if (compact) Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (location.loading) "正在获取真实位置" else location.issue?.message ?: "可直接浏览地图",
                            modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        location.issue?.let { issue -> TextButton(onClick = onLocationRecovery) { Text(issue.action) } }
                        if (!location.mapVisible) TextButton(onClick = onBrowse) { Text("先浏览地图") }
                    } else Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (location.loading) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                Text("正在获取真实位置", style = MaterialTheme.typography.titleSmall)
                            }
                            Text("仅用于显示当前位置，不会修改模拟目标。", style = MaterialTheme.typography.bodySmall)
                        } else {
                            Text(location.issue?.message ?: "可搜索地点或直接浏览地图", style = MaterialTheme.typography.bodyMedium)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            location.issue?.let { issue ->
                                TextButton(onClick = onLocationRecovery) { Text(issue.action) }
                            }
                            if (!location.mapVisible) TextButton(onClick = onBrowse) { Text("先浏览地图") }
                        }
                    }
                }
            }
            PortalCard(
                modifier = Modifier
                    .padding(end = if (compact) 64.dp else 0.dp)
                    .testTag("home-runtime-panel")
                    .onSizeChanged { bottomPanelHeight = it.height },
                contentPadding = PaddingValues(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            target.name ?: "目标位置",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            (target.selection as? HomeSelection.Route)?.saved?.let { "${it.route.points.size} 个点 · ${it.mode.homeLabel()}" }
                                ?: target.point?.let { (lat, lon) -> String.format(Locale.ROOT, "%.6f, %.6f", lat, lon) }
                                ?: "点击地图选择位置",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { saveDialog = true }, enabled = target.point != null) {
                        Icon(painterResource(R.drawable.ic_home_save), contentDescription = "保存位置")
                    }
                    IconButton(onClick = onRocker) {
                        Icon(painterResource(R.drawable.ic_home_rocker),
                            contentDescription = if (RockerOverlay.isVisible) "关闭悬浮窗" else "打开悬浮窗")
                    }
                }
                target.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.height(8.dp))
                HomeRuntimeControls(
                    runtime = runtime,
                    canStart = target.selection != null && !target.busy,
                    onStart = onStart,
                    onPauseResume = {
                        if (runtime.phase == RuntimePhase.PAUSED) ScenarioRuntime.resume()
                        else ScenarioRuntime.pause()
                    },
                    onStop = { scope.launch { mockModel.stopScenario() } },
                )
            }
        }
        Column(
            Modifier.align(Alignment.CenterEnd).windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(end = 16.dp, top = if (compact) 72.dp else 0.dp)
                .testTag("home-map-tools"),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HomeMapButton(R.drawable.ic_home_layers, "切换地图图层") { onMapType() }
            HomeMapButton(R.drawable.ic_home_route, "选择模拟目标") {
                targetPicker = true
                onOpenTargets()
            }
            HomeMapButton(R.drawable.baseline_satellite_alt_24, "环境 / 卫星快捷回放") { replayPicker = true }
            HomeMapButton(R.drawable.ic_home_coordinates, "输入坐标") { coordinateDialog = true }
            HomeMapButton(R.drawable.ic_home_locate, if (runtime.isActive) "定位到模拟位置" else "定位到真实位置", onLocate)
        }

    }
}
