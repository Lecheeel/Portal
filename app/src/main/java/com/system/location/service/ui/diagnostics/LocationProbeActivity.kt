package com.system.location.service.ui.diagnostics

import com.system.location.service.R
import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.*
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.location.LocationCompat
import androidx.core.location.LocationListenerCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.*
import com.google.android.gms.tasks.CancellationTokenSource
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import com.system.location.service.designsystem.theme.PortalTheme

/** Separate process, same package/UID. This observer never writes providers or mock AppOps. */
class LocationProbeActivity : AppCompatActivity() {
    class State : ViewModel() { val journal = LocationProbeJournal() }
    private var statusText by mutableStateOf("")
    private var reportText by mutableStateOf("")
    private val journal by lazy { ViewModelProvider(this)[State::class.java].journal }
    private val manager by lazy { getSystemService(LocationManager::class.java) }
    private val handler = Handler(Looper.getMainLooper())
    private val listeners = mutableListOf<LocationListener>()
    private val cancellations = mutableListOf<CancellationSignal>()
    private val timeouts = mutableListOf<Runnable>()
    private var gmsClient: FusedLocationProviderClient? = null
    private var gmsCallback: LocationCallback? = null
    private var gmsCancellation: CancellationTokenSource? = null
    private var gmsRegistration: com.google.android.gms.tasks.Task<Void>? = null
    private var active = false
    private var wanted = true
    private var generation = 0L
    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (wanted && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) startReceiving()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            PortalTheme {
                LocationProbeScreen(statusText, reportText, onBack = ::finish,
                    onStart = {
                        wanted = true
                        if (!hasPermission()) permissions.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
                        else { stopReceiving(); startReceiving() }
                    },
                    onStop = { wanted = false; stopReceiving(); render() },
                    onCopy = {
                        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.probe_name), report()))
                        Toast.makeText(this, getString(R.string.probe_copied), Toast.LENGTH_SHORT).show()
                    })
            }
        }
        render()
    }

    override fun onStart() { super.onStart(); if (wanted) startReceiving() }
    override fun onStop() { stopReceiving(); super.onStop() }
    private fun hasPermission() = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    private fun current(token: Long) = active && token == generation
    private fun event(source: String, detail: String) { journal.message(source, detail); render() }
    private fun receive(source: String, location: Location?, token: Long) {
        if (!current(token)) return
        val fix = location?.let { ProbeFix(it.provider, it.latitude, it.longitude, LocationCompat.isMock(it), it.elapsedRealtimeNanos, it.time, it.accuracy) }
        journal.receive(source, fix, SystemClock.elapsedRealtimeNanos(), getString(R.string.probe_empty)); render()
    }
    private fun report() = getString(R.string.probe_version, com.system.location.service.BuildConfig.VERSION_NAME) +
        "\nAndroid ${Build.VERSION.RELEASE} API ${Build.VERSION.SDK_INT} ROM=${Build.DISPLAY}\nprocess=${android.app.Application.getProcessName()} uid=${Process.myUid()}\n" + journal.report(getString(R.string.probe_summary, journal.sampleCount, journal.mockCount, journal.nonMockCount, journal.capacity))
    private fun render() {
        statusText = if (active) getString(R.string.probe_running, journal.sampleCount, journal.mockCount) else getString(R.string.probe_stopped)
        reportText = report()
    }

    @SuppressLint("MissingPermission")
    private fun startReceiving() {
        if (active) return
        if (!hasPermission()) { event("permission", getString(R.string.probe_permission)); return }
        active = true
        val token = ++generation
        event("session", getString(R.string.probe_subscribe, token))
        for (provider in listOf("gps", "network", "passive", "fused")) {
            if (!manager.allProviders.contains(provider)) { event(provider, getString(R.string.probe_absent)); continue }
            runCatching { manager.getLastKnownLocation(provider) }
                .onSuccess { receive("lastKnown/$provider", it, token) }.onFailure { event(provider, getString(R.string.probe_cache, it.javaClass.simpleName)) }
            val listener = object : LocationListenerCompat {
                override fun onLocationChanged(location: Location) { receive("updates/$provider", location, token) }
                override fun onProviderDisabled(name: String) { if (current(token)) event(provider, getString(R.string.probe_disabled)) }
            }
            listeners += listener
            runCatching { manager.requestLocationUpdates(provider, 1000L, 0f, listener, Looper.getMainLooper()) }
                .onFailure { event(provider, getString(R.string.probe_updates, it.javaClass.simpleName)) }
            if (provider == "passive") continue // Passive observes other requests, it is not an independent fix source.
            val signal = CancellationSignal().also { cancellations += it }
            var complete = false
            val timeout = Runnable {
                if (current(token) && !complete) { complete = true; signal.cancel(); event("current/$provider", getString(R.string.probe_timeout)) }
            }
            timeouts += timeout; handler.postDelayed(timeout, 10_000)
            runCatching {
                LocationManagerCompat.getCurrentLocation(manager, provider, signal, mainExecutor) { location ->
                    if (!complete) { complete = true; handler.removeCallbacks(timeout); receive("current/$provider", location, token) }
                }
            }.onFailure { complete = true; handler.removeCallbacks(timeout); event(provider, getString(R.string.probe_single, it.javaClass.simpleName)) }
        }
        startGms(token)
    }

    @SuppressLint("MissingPermission")
    private fun startGms(token: Long) {
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this) != ConnectionResult.SUCCESS) {
            event("FLP", getString(R.string.probe_google)); return
        }
        runCatching {
            val client = LocationServices.getFusedLocationProviderClient(this).also { gmsClient = it }
            client.lastLocation.addOnSuccessListener { receive("lastKnown/FLP", it, token) }
                .addOnFailureListener { if (current(token)) event("FLP", getString(R.string.probe_cache, it.javaClass.simpleName)) }
            val cancellation = CancellationTokenSource().also { gmsCancellation = it }
            client.getCurrentLocation(CurrentLocationRequest.Builder().setPriority(Priority.PRIORITY_HIGH_ACCURACY)
                .setMaxUpdateAgeMillis(0).setDurationMillis(10_000).build(), cancellation.token)
                .addOnSuccessListener { receive("current/FLP", it, token) }
                .addOnFailureListener { if (current(token)) event("FLP", getString(R.string.probe_single, it.javaClass.simpleName)) }
            val callback = object : LocationCallback() {
                override fun onLocationResult(result: LocationResult) { result.locations.forEach { receive("updates/FLP", it, token) } }
            }.also { gmsCallback = it }
            gmsRegistration = client.requestLocationUpdates(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L).build(), callback, Looper.getMainLooper())
                .addOnFailureListener { if (current(token)) event("FLP", getString(R.string.probe_updates, it.javaClass.simpleName)) }
        }.onFailure { event("FLP", getString(R.string.probe_init, it.javaClass.simpleName)) }
    }

    private fun stopReceiving() {
        val wasActive = active
        active = false; generation++
        timeouts.forEach(handler::removeCallbacks); timeouts.clear()
        cancellations.forEach { runCatching { it.cancel() } }; cancellations.clear()
        listeners.forEach { runCatching { manager.removeUpdates(it) } }; listeners.clear()
        gmsCancellation?.cancel(); gmsCancellation = null
        val client = gmsClient
        gmsCallback?.let { callback ->
            if (client != null) runCatching {
                // A subscription can finish after onStop; queue removal after that task.
                gmsRegistration?.continueWithTask(java.util.concurrent.Executor { it.run() }) { client.removeLocationUpdates(callback) }
                    ?: client.removeLocationUpdates(callback)
            }
        }
        gmsRegistration = null
        gmsCallback = null; gmsClient = null
        if (wasActive) event("session", getString(R.string.probe_unsubscribe))
    }
}
