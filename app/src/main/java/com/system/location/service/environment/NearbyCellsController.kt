package com.system.location.service.environment

import android.content.Context
import android.os.SystemClock
import com.system.location.service.LocationServiceApp
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.environment.CellMode
import com.system.location.service.core.environment.NearbyCellArea
import com.system.location.service.core.environment.NearbyCellRecord
import com.system.location.service.core.environment.NearbyCellSnapshot
import com.system.location.service.core.geo.Wgs84
import com.system.location.service.core.runtime.RuntimePhase
import com.system.location.service.ext.cellMode
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.runtime.ScenarioRuntime
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One selection for the settings page, overlay and the running scenario. */
internal object NearbyCellsController {
    enum class Mode { DISABLED, AUTO, MANUAL }
    enum class Delivery { WAITING, APPLIED, FAILED, PREVIEW, CELL_MODE_DISABLED }

    data class UiState(
        val target: Wgs84? = null,
        val mode: Mode = Mode.DISABLED,
        val supplementNr: Boolean = false,
        val choices: List<NearbyCellChoice> = emptyList(),
        val selected: String? = null,
        val loading: Boolean = false,
        val cached: Boolean = false,
        val issue: NearbyLookupIssue? = null,
        val lookupKeySource: OpenCellIdKeySource? = null,
        val delivery: Delivery = Delivery.PREVIEW,
        val applied: NearbyCellSnapshot? = null,
    )

    private data class Target(val point: Wgs84, val session: Session? = null) {
        val area = NearbyCellArea.at(point)
    }
    private data class Session(val id: String, val startedAt: Long?, val backend: BackendType)
    private data class Selection(val mode: Mode, val manualId: String?, val supplementNr: Boolean)
    private data class Request(val area: NearbyCellArea?, val generation: Int)
    private data class Lookup(
        val area: NearbyCellArea? = null,
        val records: List<NearbyCellRecord> = emptyList(),
        val loading: Boolean = false,
        val cached: Boolean = false,
        val issue: NearbyLookupIssue? = null,
        val keySource: OpenCellIdKeySource? = null,
    )
    private data class Publication(val session: Session, val snapshot: NearbyCellSnapshot?, val generation: Int)

    private val context get() = LocationServiceApp.appContext
    private val prefs get() = context.getSharedPreferences("nearby_cells", Context.MODE_PRIVATE)
    private val cache by lazy { NearbyCellCache(File(context.noBackupFilesDir, NearbyCellCache.DIRECTORY_NAME)) }
    private val api = OpenCellIdClient()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val preview = MutableStateFlow<Wgs84?>(null)
    private val viewers = MutableStateFlow(0)
    private val generation = MutableStateFlow(0)
    private val selected by lazy { MutableStateFlow(readSelection()) }
    private val cellMode by lazy { MutableStateFlow(context.cellMode) }
    private val cellModeListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == "cellMode") cellMode.value = context.cellMode
    }
    private val lookup = MutableStateFlow(Lookup())
    private val mutableState = MutableStateFlow(UiState())
    val state = mutableState.asStateFlow()
    private var lastOnlineRequest = -5_000L

    fun initialize() {
        context.sharedPrefs.registerOnSharedPreferenceChangeListener(cellModeListener)
        val target = combine(ScenarioRuntime.state, preview) { runtime, pending ->
            val live = runtime.phase in setOf(RuntimePhase.RUNNING, RuntimePhase.PAUSED, RuntimePhase.HOLDING)
            val sample = runtime.sample
            val id = runtime.scenarioId
            if (live && sample != null && id != null) {
                Target(sample.coordinate, Session(id, runtime.startedAt, runtime.backend))
            } else pending?.let { Target(it) }
        }.distinctUntilChanged { old, new -> old?.area == new?.area && old?.session == new?.session }
            .stateIn(scope, SharingStarted.Eagerly, null)

        scope.launch {
            combine(target, selected, viewers, generation) { current, selection, count, retry ->
                Request(current?.area?.takeIf { count > 0 || selection.mode != Mode.DISABLED }, retry)
            }.distinctUntilChanged().collectLatest(::load)
        }
        scope.launch {
            var previous: Publication? = null
            var lastPublished: Publication? = null
            var delivery = Delivery.PREVIEW
            var automatic: String? = null
            combine(target, selected, lookup, generation, cellMode, ::SelectionUpdate).collect { update ->
                val current = update.target
                val data = update.lookup.takeIf { it.area == current?.area }
                val selection = update.selection
                val choices = if (current == null || data == null) emptyList() else
                    NearbyCellChoices.list(current.area, current.point, data.records, selection.supplementNr)
                val choice = when (selection.mode) {
                    Mode.DISABLED -> null
                    Mode.AUTO -> NearbyCellChoices.auto(choices, selection.supplementNr, automatic)
                        .also { automatic = it?.id ?: automatic }
                    Mode.MANUAL -> choices.firstOrNull { it.id == selection.manualId }
                }
                val session = current?.session
                val supportedCellMode = update.cellMode != CellMode.NO_SIM_WIFI_ONLY.name &&
                    update.cellMode != CellMode.LEGACY_CDMA.name
                val baseState = UiState(current?.point, selection.mode, selection.supplementNr, choices, choice?.id,
                    loading = current != null && (data == null || data.loading),
                    cached = data?.cached == true, issue = data?.issue, lookupKeySource = data?.keySource)
                if (session == null || session.backend == BackendType.MOCK_PROVIDER) {
                    previous = null
                    lastPublished = null
                    delivery = Delivery.PREVIEW
                } else {
                    val snapshot = choice?.takeIf { supportedCellMode }?.let {
                        NearbyCellChoices.snapshot(current.area, it, choices)
                    }
                    val attempted = Publication(session, snapshot, update.generation)
                    val needsClear = lastPublished?.let { it.session == session && it.snapshot != null } == true
                    if (attempted != previous && (snapshot != null || needsClear)) {
                        mutableState.value = baseState.copy(delivery = Delivery.WAITING)
                        val applied = ScenarioRuntime.applyNearbyCells(session.id, session.startedAt, current.area, snapshot)
                        if (applied != null) previous = attempted
                        if (applied == true) lastPublished = attempted
                        delivery = when (applied) {
                            true -> if (snapshot == null) Delivery.PREVIEW else Delivery.APPLIED
                            false -> Delivery.FAILED
                            null -> Delivery.WAITING
                        }
                    } else if (snapshot == null && !needsClear && delivery != Delivery.FAILED) {
                        delivery = Delivery.PREVIEW
                    }
                }
                mutableState.value = baseState.copy(
                    delivery = if (supportedCellMode) delivery else Delivery.CELL_MODE_DISABLED,
                    applied = lastPublished?.takeIf {
                        supportedCellMode && delivery == Delivery.APPLIED && it.session == session
                    }?.snapshot,
                )
            }
        }
    }

    private data class SelectionUpdate(
        val target: Target?, val selection: Selection, val lookup: Lookup, val generation: Int, val cellMode: String,
    )

    fun setTarget(point: Wgs84?) { preview.value = point }
    fun openPicker() { viewers.update { it + 1 } }
    fun closePicker() { viewers.update { (it - 1).coerceAtLeast(0) } }
    fun retry() { generation.update { it + 1 } }

    fun chooseMode(mode: Mode) {
        require(mode != Mode.MANUAL)
        persist(selected.value.copy(mode = mode, manualId = null))
    }

    fun chooseCell(id: String) {
        if (state.value.choices.any { it.id == id }) persist(selected.value.copy(mode = Mode.MANUAL, manualId = id))
    }

    fun supplementNr(enabled: Boolean) { persist(selected.value.copy(supplementNr = enabled)) }

    suspend fun keySource(): OpenCellIdKeySource? = withContext(Dispatchers.IO) {
        OpenCellIdKeySettings.effectiveKey(context)?.source
    }

    suspend fun saveKey(value: String): Boolean {
        val saved = withContext(Dispatchers.IO) {
            runCatching { OpenCellIdKeySettings.saveCustomKey(context, value) }.isSuccess
        }
        if (saved) retry()
        return saved
    }

    private fun readSelection(): Selection {
        val mode = Mode.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: Mode.DISABLED
        return Selection(mode, prefs.getString("manual_id", null), prefs.getBoolean("supplement_nr", false))
    }

    private fun persist(value: Selection) {
        prefs.edit().putString("mode", value.mode.name).putString("manual_id", value.manualId)
            .putBoolean("supplement_nr", value.supplementNr).apply()
        selected.value = value
    }

    private suspend fun load(request: Request) {
        val area = request.area
        if (area == null) {
            lookup.value = Lookup()
            return
        }
        val entry = withContext(Dispatchers.IO) { cache.read(area, System.currentTimeMillis()) }
        val fresh = entry?.fresh(System.currentTimeMillis()) == true
        lookup.value = Lookup(area, entry?.records.orEmpty(), loading = !fresh, cached = entry != null)
        if (fresh) return
        val key = withContext(Dispatchers.IO) { OpenCellIdKeySettings.effectiveKey(context) }
        if (key == null) {
            lookup.value = lookup.value.copy(loading = false, issue = NearbyLookupIssue.KEY_REQUIRED)
            return
        }
        try {
            delay(maxOf(350L, 3_000L - (SystemClock.elapsedRealtime() - lastOnlineRequest)))
            lastOnlineRequest = SystemClock.elapsedRealtime()
            val rows = withContext(Dispatchers.IO) {
                api.cells(area, key.value).also { runCatching { cache.save(area, System.currentTimeMillis(), it) } }
            }
            lookup.value = Lookup(area, rows)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            lookup.value = lookup.value.copy(loading = false, keySource = key.source,
                issue = (error as? NearbyLookupException)?.issue ?: NearbyLookupIssue.NETWORK)
        }
    }
}
