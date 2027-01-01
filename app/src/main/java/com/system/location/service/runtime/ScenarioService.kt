package com.system.location.service.runtime

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.system.location.service.MainActivity
import com.system.location.service.R
import com.system.location.service.core.backend.BackendType
import com.system.location.service.core.gnss.GnssSimulationMode
import com.system.location.service.core.gnss.GnssSimulationPolicy
import com.system.location.service.ext.sharedPrefs
import com.system.location.service.gnss.GnssNavigationRepository
import com.system.location.service.gnss.GnssNavigationSyncStatus
import com.system.location.service.hook.utils.Logger
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.selects.onTimeout

/** The service owns the tick loop and wake lock, never a Fragment or ViewModel. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ScenarioService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var wakeLock: PowerManager.WakeLock? = null
    private var startupError: Exception? = null
    private val scheduleChanges = Channel<Unit>(Channel.CONFLATED)
    internal fun reschedule() { scheduleChanges.trySend(Unit) }
    private var notificationLocales: String? = null

    private fun playbackNotification(localized: Context): Notification {
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, localized.getString(R.string.notify_channel), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, ScenarioService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL).setOnlyAlertOnce(true)
            .setSmallIcon(R.drawable.baseline_play_24).setContentTitle(localized.getString(R.string.notify_scenario))
            .setContentText(localized.getString(R.string.notify_detail))
            .setContentIntent(open).addAction(R.drawable.baseline_stop_24, localized.getString(R.string.notify_stop), stop).setOngoing(true).build()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshLanguage(ContextCompat.getContextForLanguage(this))
    }

    internal fun refreshLanguage(localized: Context) {
        val locales = localized.resources.configuration.locales.toLanguageTags()
        if (notificationLocales == null || notificationLocales == locales) return
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.areNotificationsEnabled()) {
            manager.notify(NOTIFICATION_ID, playbackNotification(localized))
        }
        notificationLocales = locales
        ScenarioRuntime.refreshDiagnostics()
    }

    override fun onCreate() {
        super.onCreate()
        val localized = ContextCompat.getContextForLanguage(this)
        val notification = playbackNotification(localized)
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            notificationLocales = localized.resources.configuration.locales.toLanguageTags()
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LocationService:Playback").apply {
                    setReferenceCounted(false)
                    acquire(600_000)
                }
            scope.launch {
                var renewedAt = android.os.SystemClock.elapsedRealtime()
                while (isActive) {
                    val interval = ScenarioRuntime.nextTickDelay(this@ScenarioService)
                    val tickDue = select<Boolean> {
                        scheduleChanges.onReceive { false }
                        onTimeout(interval) { true }
                    }
                    if (!tickDue) continue
                    ScenarioRuntime.tick(this@ScenarioService)
                    val now = android.os.SystemClock.elapsedRealtime()
                    val phase = ScenarioRuntime.state.value.phase
                    if (phase == com.system.location.service.core.runtime.RuntimePhase.HOLDING) {
                        wakeLock?.let { if (it.isHeld) it.release() }
                    } else if (ScenarioRuntime.state.value.isActive &&
                        (wakeLock?.isHeld != true || now - renewedAt >= 300_000)) {
                        wakeLock?.acquire(600_000)
                        renewedAt = now
                    }
                }
            }
            // Independent of location ticks: offline startup immediately uses bundled/fallback
            // resources. The service owns cancellation; no detached network job survives stop.
            scope.launch {
                val navigation = GnssNavigationRepository(File(noBackupFilesDir, "gnss/navigation-resource.json"))
                while (isActive) {
                    val state = ScenarioRuntime.state.value
                    val mode = sharedPrefs.getString("gnssSimulationMode", GnssSimulationPolicy().mode.name)
                    if (!state.isActive || state.backend == BackendType.MOCK_PROVIDER ||
                        mode !in setOf(GnssSimulationMode.AUTO.name, GnssSimulationMode.AUTONOMOUS.name)) {
                        delay(5000)
                        continue
                    }
                    var cached = false
                    val refreshed = try {
                        navigation.refresh()
                        cached = true
                        // Retry config synchronization even if the file digest is unchanged.
                        // Runtime command serialization checks that a Hook session is still active.
                        ScenarioRuntime.applyConfigNow().also { applied ->
                            if (!applied) GnssNavigationSyncStatus.shared.synchronizationFailed()
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        if (cached) GnssNavigationSyncStatus.shared.synchronizationFailed()
                        Logger.error("GNSS navigation refresh failed: ${error.javaClass.simpleName}")
                        false
                    }
                    delay(if (refreshed) 30 * 60_000L else 5 * 60_000L)
                }
            }
        } catch (error: Exception) {
            startupError = error
        }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) ScenarioRuntime.stop().invokeOnCompletion {
            // A notification action can recreate the service after its process was killed.
            scope.launch(Dispatchers.Main) { if (!ScenarioRuntime.state.value.isActive) finishPlayback() }
        }
        else {
            val request = intent?.getLongExtra(REQUEST, -1) ?: -1
            val error = startupError
            if (error != null) { ScenarioRuntime.attachmentFailed(request, error); finishPlayback() }
            else if (!ScenarioRuntime.attached(this, request)) finishPlayback()
        }
        // A dead process is reported as interrupted, never silently restored as running.
        return START_NOT_STICKY
    }
    internal fun finishPlayback() {
        notificationLocales = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    override fun onDestroy() {
        ScenarioRuntime.detached(this)
        scope.cancel()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
    companion object {
        internal const val NOTIFICATION_ID = 201
        private const val CHANNEL = "scenario_playback"
        private const val STOP = "com.system.location.service.STOP_SCENARIO"
        const val REQUEST = "request_id"
    }
}
