package com.system.location.service.hook.hooks

import android.location.Location
import android.location.LocationManager
import android.os.DeadObjectException
import android.os.IInterface
import com.system.location.service.core.runtime.RuntimeSnapshotObservation
import com.system.location.service.hook.BaseLocationHook
import com.system.location.service.hook.runtime.HookRuntime
import com.system.location.service.hook.runtime.Reflection
import com.system.location.service.hook.utils.BinderUtils
import com.system.location.service.hook.utils.FakeLoc
import com.system.location.service.hook.utils.Logger
import com.system.location.service.hook.utils.ProviderView
import java.lang.reflect.InvocationTargetException
import java.util.function.Predicate

/** Sends the current provider view through the listener's original implementation. */
internal object LocationListenerDelivery : BaseLocationHook() {
    fun deliver(locationListeners: Collection<Pair<String, IInterface>>, publication: RuntimeSnapshotObservation?) {
        if (locationListeners.isEmpty()) return
        val observation = FakeLoc.runtimeSnapshots.observation()
        if (!observation.state.configuration.enabled) return
        val generation = observation.simulationGeneration
        if (publication != null && publication.simulationGeneration != generation) return
        val context = ProviderView.capture(force = true)
        if (!context.state.configuration.enabled || !isCurrent(generation)) return
        if (publication != null && context.state.sample?.elapsedNanos != publication.state.sample?.elapsedNanos) return
        if (context.state.configuration.debugLog) {
            Logger.debug("==> callOnLocationChanged: ${locationListeners.size}")
        }
        val service = runCatching {
            val manager = BinderUtils.getSystemContext()?.getSystemService(LocationManager::class.java)
            Reflection.getObjectField(manager, "mService")
        }.getOrNull() ?: return
        val providers = mutableMapOf<String, Any?>()
        locationListeners.forEach { (subscriptionProvider, listener) ->
            if (!isCurrent(generation)) return
            val route = ListenerRouting.route(listener, context.state.routing)
            if (route is ListenerRouting.Route.Denied) return@forEach
            val scenarioId = (route as? ListenerRouting.Route.Scenario)?.scenarioId
            val point = (route as? ListenerRouting.Route.Point)?.point
            val provider = if (subscriptionProvider == "GnssBatch") LocationManager.GPS_PROVIDER else subscriptionProvider
            val manager = providers.getOrPut(provider) {
                runCatching { Reflection.callMethod(service, "getLocationProviderManager", provider) }.getOrNull()
            } ?: return@forEach
            val candidate = runCatching {
                locationForProvider(provider, scenarioId, point, context)
            }.getOrNull() ?: return@forEach
            val location = permittedLocation(manager, listener, candidate) ?: return@forEach
            if (!isCurrent(generation)) return
            var called = false
            var error: Throwable? = null
            kotlin
                .runCatching {
                    val locations = listOf(location)
                    val mOnLocationChanged =
                        Reflection.findMethodBestMatch(
                            listener.javaClass,
                            "onLocationChanged",
                            locations,
                            null,
                        )
                    HookRuntime.invokeOriginalMethod(
                        mOnLocationChanged,
                        listener,
                        arrayOf(locations, null),
                    )
                    called = true
                }
                .onFailure {
                    if (
                        it is DeadObjectException ||
                            (it is InvocationTargetException &&
                                it.targetException is DeadObjectException)
                    ) {
                        return@forEach
                    }
                    error = it
                }

            if (!called && isCurrent(generation))
                runCatching {
                        val mOnLocationChanged =
                            Reflection.findMethodBestMatch(
                                listener.javaClass,
                                "onLocationChanged",
                                location,
                            )
                        HookRuntime.invokeOriginalMethod(
                            mOnLocationChanged,
                            listener,
                            arrayOf(location),
                        )
                        called = true
                    }
                    .onFailure {
                        if (
                            it is DeadObjectException ||
                                (it is InvocationTargetException &&
                                    it.targetException is DeadObjectException)
                        ) {
                            return@forEach
                        }
                        error = it
                    }

            if (!called) {
                Logger.error(
                    "Location listener delivery failed",
                    error ?: IllegalStateException("No supported listener method"),
                )
            }
        }

        if (context.state.configuration.debugLog) {
            Logger.debug("==> callOnLocationChanged: end")
        }
    }

    private fun permittedLocation(manager: Any, listener: IInterface, location: Location): Location? = runCatching {
        val appOps = Reflection.getObjectField(manager, "mAppOpsHelper") ?: return null
        val permissions = Reflection.findClass("com.android.server.location.LocationPermissions", manager.javaClass.classLoader)
        var permitted: Location? = null
        // The predicate runs under the provider's registration lock. Return false to leave it unchanged.
        val check = Predicate<Any> { registration ->
            if (Reflection.callMethod(registration, "isActive") != true) return@Predicate false
            val identity = Reflection.callMethod(registration, "getIdentity") ?: return@Predicate false
            val level = Reflection.callMethod(registration, "getPermissionLevel") as? Int ?: return@Predicate false
            val op = Reflection.callStaticMethod(permissions, "asAppOp", level) as? Int ?: return@Predicate false
            if (Reflection.callMethod(appOps, "noteOpNoThrow", op, identity) == true) {
                permitted = Reflection.callMethod(manager, "getPermittedLocation", location, level) as? Location
            }
            false
        }
        Reflection.callMethod(manager, "updateRegistration", listener.asBinder(), check)
        permitted
    }.getOrNull()

    private fun isCurrent(generation: Long): Boolean = FakeLoc.runtimeSnapshots.observation().let {
        it.simulationGeneration == generation && it.state.configuration.enabled
    }

}
