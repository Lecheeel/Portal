package com.system.location.service.runtime

import androidx.core.content.ContextCompat
import com.system.location.service.R
import android.util.Log
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.HotReloadResult
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Module-app side libxposed service: exposes running targets and requests hot reload. */
object XposedServiceBridge : XposedServiceHelper.OnServiceListener {
    private const val TAG = "XposedServiceBridge"

    @Volatile private var service: XposedService? = null
    @Volatile var lastResult: String = "service not bound"
        private set

    fun register() {
        runCatching { XposedServiceHelper.registerListener(this) }
            .onFailure { Log.e(TAG, "register listener failed", it) }
    }

    fun bound(): Boolean = service != null

    /** A system-capable framework is available even if the root manager hides su from the app. */
    fun supportsSystemScope(): Boolean = runCatching {
        val current = service ?: return false
        current.getFrameworkProperties() and XposedService.PROP_CAP_SYSTEM != 0L
    }.getOrDefault(false)

    override fun onServiceBind(service: XposedService) {
        this.service = service
        lastResult = "service bound: ${runCatching { service.getFrameworkName() }.getOrDefault("unknown")}"
        Log.i(TAG, lastResult)
    }

    override fun onServiceDied(service: XposedService) {
        if (this.service === service) this.service = null
        lastResult = "service died"
        Log.i(TAG, lastResult)
    }

    fun runningTargets(): List<HookedTarget> =
        service?.getRunningTargets() ?: emptyList()

    /** Requests module scope only for user-selected application packages. */
    suspend fun requestAppScope(packages: Set<String>): Set<String> {
        val current = service ?: error(ContextCompat.getContextForLanguage(com.system.location.service.LocationServiceApp.appContext).getString(R.string.consent_manager))
        val requested = packages.toList().distinct().sorted()
        val alreadyApproved = current.scope.toSet().intersect(requested.toSet())
        val missing = requested.filterNot(alreadyApproved::contains)
        if (missing.isEmpty()) return alreadyApproved

        return suspendCancellableCoroutine { continuation ->
            runCatching {
                current.requestScope(missing, object : XposedService.OnScopeEventListener {
                    override fun onScopeRequestApproved(approved: List<String>) {
                        if (continuation.isActive) {
                            continuation.resume(alreadyApproved + approved.filter(missing::contains))
                        }
                    }

                    override fun onScopeRequestFailed(message: String) {
                        if (continuation.isActive) {
                            continuation.resumeWithException(IllegalStateException(message))
                        }
                    }
                })
            }.onFailure { error ->
                if (continuation.isActive) continuation.resumeWithException(error)
            }
        }
    }

    fun hotReloadSystemServer(): String {
        val current = service ?: return "service not bound".also { lastResult = it }
        val targets = runCatching { current.getRunningTargets() }
            .getOrElse { error ->
                return "getRunningTargets failed: ${error.javaClass.simpleName}: ${error.message}"
                    .also { lastResult = it }
            }
        val target = targets.firstOrNull { it.processName == "system_server" || it.processName == "system" }
            ?: return "system_server target not running".also { lastResult = it }
        val outcome = AtomicReference<HotReloadResult?>(null)
        val latch = CountDownLatch(1)
        return runCatching {
            current.hotReloadModule(target, null, object : XposedService.HotReloadCallback {
                override fun onHotReloadResult(target: HookedTarget, result: HotReloadResult) {
                    this@XposedServiceBridge.lastResult =
                        "hot reload ${result.status}${result.message?.let { ": $it" } ?: ""}"
                    outcome.set(result)
                    latch.countDown()
                }
            })
            val completed = latch.await(40, TimeUnit.SECONDS)
            val answer = outcome.get()
            val message = when {
                !completed -> "hot reload timed out"
                answer == null -> "hot reload returned no result"
                else -> "hot reload ${answer.status}${answer.message?.let { ": $it" } ?: ""}"
            }
            lastResult = message
            message
        }.getOrElse { error ->
            val message = "hot reload failed: ${error.javaClass.simpleName}: ${error.message}"
            lastResult = message
            message
        }
    }
}
