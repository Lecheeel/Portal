package com.system.location.service.ui.viewmodel

import com.system.location.service.core.gpx.GpxCodec
import com.system.location.service.core.gpx.GpxText
import com.system.location.service.core.gpx.GpxLabel
import androidx.core.content.ContextCompat
import com.system.location.service.R
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.system.location.service.core.repository.*
import com.system.location.service.core.scenario.*
import com.system.location.service.data.repository.LibraryRepositories
import com.system.location.service.ext.*
import com.system.location.service.runtime.ScenarioRuntime
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class LibraryKind { ROUTES, SCENARIOS, LOCATIONS }
data class LibraryItem(val kind: LibraryKind, val id: String, val title: String, val detail: String)
data class LibraryUiState(val items: List<LibraryItem> = emptyList(),
    val message: String? = null, val busy: Boolean = false)

/** All persistence, import and scene construction occur off the UI thread. */
class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val localized get() = ContextCompat.getContextForLanguage(getApplication<Application>())
    private val gpxText = GpxText { label, number ->
        val res = when (label) {
            GpxLabel.LIMIT -> R.string.gpx_limit
            GpxLabel.DTD -> R.string.gpx_dtd
            GpxLabel.DEPTH -> R.string.gpx_depth
            GpxLabel.FORMAT -> R.string.gpx_format
            GpxLabel.TOTAL -> R.string.gpx_total
            GpxLabel.ROUTE_LIMIT -> R.string.gpx_route_limit
            GpxLabel.LAT -> R.string.gpx_lat
            GpxLabel.LNG -> R.string.gpx_lng
            GpxLabel.MANY -> R.string.gpx_many
            GpxLabel.DEFAULT_NAME -> R.string.gpx_default_name
            GpxLabel.EMPTY -> R.string.gpx_empty
            GpxLabel.NONE -> R.string.gpx_none
            GpxLabel.RANGE -> R.string.gpx_range
            GpxLabel.DISTINCT -> R.string.gpx_distinct
            GpxLabel.CHARS -> R.string.gpx_chars
            GpxLabel.EXPORT_LIMIT -> R.string.gpx_export_limit
        }
        localized.getString(res, number)
    }
    private val mutable = MutableStateFlow(LibraryUiState())
    val state = mutable.asStateFlow()
    private val events = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    init {
        viewModelScope.launch(Dispatchers.IO) {
            for (action in events) {
                mutable.value = state.value.copy(busy = true)
                try { LibraryRepositories.ensureMigrated(); action(); reload() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { mutable.value = state.value.copy(message = error.message ?: localized.getString(R.string.library_error)) }
                finally { mutable.value = state.value.copy(busy = false) }
            }
        }
        refresh()
    }
    private fun submit(action: suspend () -> Unit) { events.trySend(action) }
    fun refresh() = submit { }
    private fun reload() {
        val resources = localized.resources
        val items = buildList {
            LibraryRepositories.routes.list().forEach {
                add(LibraryItem(LibraryKind.ROUTES, it.route.id, (if (it.favorite) "★ " else "") + it.route.name,
                    resources.getString(R.string.library_route_detail, it.route.points.size, resources.getString(modeLabel(it.mode)))))
            }
            LibraryRepositories.locations.list().forEach {
                add(LibraryItem(LibraryKind.LOCATIONS, it.id, (if (it.favorite) "★ " else "") + it.name,
                    resources.getString(R.string.library_place_detail, it.coordinate.latitude.toString(), it.coordinate.longitude.toString(), it.address)))
            }
            LibraryRepositories.scenarios.list().forEach {
                add(LibraryItem(LibraryKind.SCENARIOS, it.id, it.name,
                    resources.getString(R.string.library_preset_detail,
                        resources.getString(if (it.route != null) R.string.library_route else R.string.library_point),
                        resources.getString(modeLabel(it.mode)), it.profile.speedMps.toString())))
            }
        }.sortedWith(compareByDescending<LibraryItem> { it.title.startsWith("★ ") }.thenBy { it.title })
        mutable.value = state.value.copy(items = items)
    }
    private fun modeLabel(mode: RouteMode) = when (mode) {
        RouteMode.ONCE -> R.string.route_once
        RouteMode.LOOP -> R.string.route_loop
        RouteMode.PING_PONG -> R.string.route_return
    }
    fun rename(kind: LibraryKind, id: String, name: String) = submit {
        require(name.isNotBlank()) { localized.getString(R.string.library_name_required) }
        when (kind) {
            LibraryKind.ROUTES -> LibraryRepositories.routes.rename(id, name)
            LibraryKind.SCENARIOS -> LibraryRepositories.scenarios.run { update(get(id)!!.copy(name = name)) }
            LibraryKind.LOCATIONS -> LibraryRepositories.locations.run { update(get(id)!!.copy(name = name)) }
        }
    }
    fun copy(kind: LibraryKind, id: String, name: String) = submit {
        when (kind) {
            LibraryKind.ROUTES -> LibraryRepositories.routes.copy(id, name)
            LibraryKind.SCENARIOS -> LibraryRepositories.scenarios.copy(id, name)
            LibraryKind.LOCATIONS -> LibraryRepositories.locations.copy(id, name)
        }
    }
    fun delete(kind: LibraryKind, id: String) = submit {
        when (kind) {
            LibraryKind.ROUTES -> LibraryRepositories.routes.delete(id)
            LibraryKind.SCENARIOS -> LibraryRepositories.scenarios.delete(id)
            LibraryKind.LOCATIONS -> LibraryRepositories.locations.delete(id)
        }
    }
    fun favorite(kind: LibraryKind, id: String) = submit {
        when (kind) {
            LibraryKind.ROUTES -> LibraryRepositories.routes.run { favorite(id, !get(id)!!.favorite) }
            LibraryKind.LOCATIONS -> LibraryRepositories.locations.run { get(id)!!.let { update(it.copy(favorite = !it.favorite)) } }
            LibraryKind.SCENARIOS -> error(localized.getString(R.string.library_no_favorite))
        }
    }
    fun mode(kind: LibraryKind, id: String, mode: RouteMode) = submit {
        when (kind) {
            LibraryKind.ROUTES -> LibraryRepositories.routes.mode(id, mode)
            LibraryKind.SCENARIOS -> LibraryRepositories.scenarios.run { update(get(id)!!.copy(mode = mode)) }
            LibraryKind.LOCATIONS -> error(localized.getString(R.string.library_no_mode))
        }
    }
    fun start(kind: LibraryKind, id: String) = submit {
        val context = getApplication<Application>()
        fun profile() = context.movementProfile()
        val scene = when (kind) {
            LibraryKind.ROUTES -> LibraryRepositories.routes.get(id)!!.let { Scenario(it.route.id, it.route.name, route = it.route, mode = it.mode, profile = profile()) }
            LibraryKind.SCENARIOS -> LibraryRepositories.scenarios.get(id)!!
            LibraryKind.LOCATIONS -> LibraryRepositories.locations.get(id)!!.let { Scenario(it.id, it.name, point = it.coordinate, profile = profile()) }
        }.frozen()
        mutable.value = state.value.copy(message = if (ScenarioRuntime.start(scene).await()) localized.getString(R.string.library_started)
            else ScenarioRuntime.state.value.error?.let { "${it.stage}: ${it.reason}\n${it.suggestion}" } ?: localized.getString(R.string.library_start_failed))
    }
    fun import(uri: Uri, kind: LibraryKind) = submit {
        val text = getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
            val output = StringBuilder(); val buffer = CharArray(8192)
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                require(output.length + count <= VersionedRepository.MAX_DOCUMENT_CHARS) { localized.getString(R.string.library_too_large) }
                output.append(buffer, 0, count)
            }
            output.toString()
        } ?: error(localized.getString(R.string.library_read_error))
        val count = when (kind) {
            LibraryKind.ROUTES -> LibraryRepositories.routes.importJson(text).size
            LibraryKind.SCENARIOS -> LibraryRepositories.scenarios.importJson(text).size
            LibraryKind.LOCATIONS -> LibraryRepositories.locations.importJson(text).size
        }
        mutable.value = state.value.copy(message = localized.getString(R.string.library_imported, count))
    }
    fun export(uri: Uri, kind: LibraryKind) = submit {
        val text = when (kind) {
            LibraryKind.ROUTES -> LibraryRepositories.routes.exportJson()
            LibraryKind.SCENARIOS -> LibraryRepositories.scenarios.exportJson()
            LibraryKind.LOCATIONS -> LibraryRepositories.locations.exportJson()
        }
        getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(text) }
            ?: error(localized.getString(R.string.library_write_error))
        mutable.value = state.value.copy(message = localized.getString(R.string.library_exported))
    }
    fun importGpx(uri: Uri) = submit {
        val text = getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
            val buffer = CharArray(8192); val output = StringBuilder()
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                require(output.length + count <= GpxCodec.MAX_CHARS) { localized.getString(R.string.library_gpx_size) }
                output.append(buffer, 0, count)
            }
            output.toString()
        } ?: error(localized.getString(R.string.library_gpx_read))
        val routes = GpxCodec.decode(text, gpxText).map { SavedRoute(it) }
        LibraryRepositories.routes.importItems(routes)
        mutable.value = state.value.copy(message = localized.getString(R.string.library_gpx_imported, routes.size))
    }
    fun exportGpx(uri: Uri, id: String? = null) = submit {
        val routes = if (id == null) LibraryRepositories.routes.list().map { it.route }
            else listOf(LibraryRepositories.routes.get(id)?.route ?: error(localized.getString(R.string.library_route_missing)))
        val text = GpxCodec.encode(routes, gpxText)
        getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.bufferedWriter()?.use { it.write(text) }
            ?: error(localized.getString(R.string.library_gpx_write))
        mutable.value = state.value.copy(message = localized.getString(R.string.library_gpx_exported))
    }
    override fun onCleared() { events.close(); super.onCleared() }
}
