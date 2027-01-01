package com.system.location.service.hook.hooks

import android.os.IBinder
import com.system.location.service.core.routing.CallerRouter
import com.system.location.service.core.routing.PackageUidLookup
import com.system.location.service.core.routing.RoutingConfig
import com.system.location.service.core.routing.RoutingDecision
import com.system.location.service.core.routing.RoutingMode
import com.system.location.service.core.routing.RoutingTable
import com.system.location.service.core.routing.RouteContent
import com.system.location.service.hook.utils.BinderUtils
import com.system.location.service.hook.utils.FakeLoc
import java.util.concurrent.ConcurrentHashMap

/**
 * P5-02 listener-side routing.
 *
 * The UID is captured at registration because Binder.getCallingUid() is no longer the app when the
 * callback runs. Routing mode only changes behavior for PER_APP configs; default/global configs
 * keep the current fake fix for every listener. Denied packages stop receiving fake updates; a
 * matched scenario still uses the single active fake until the multi-scenario store lands.
 */
object ListenerRouting {
    private val callerUids = ConcurrentHashMap<IBinder, Int>()
    private var cachedConfig: RoutingConfig? = null
    private var cachedRouter: CallerRouter? = null

    fun register(listener: android.os.IInterface) {
        register(listener, BinderUtils.getCallerUid())
    }

    fun register(listener: android.os.IInterface, uid: Int) {
        if (uid > 0) callerUids[listener.asBinder()] = uid
    }

    fun unregister(listener: android.os.IInterface) {
        callerUids.remove(listener.asBinder())
    }

    fun unregisterBinder(binder: IBinder) {
        callerUids.remove(binder)
    }

    /** Fixed point for an environment caller (WiFi/cell), or null when no point route matches. */
    fun fixedPointFor(packageName: String?, uid: Int = BinderUtils.getCallerUid()): com.system.location.service.core.geo.Wgs84? {
        return (decisionFor(packageName, uid) as? RoutingDecision.Point)?.point
    }

    /** Full environment routing result so explicit denial is not confused with the global route. */
    fun decisionFor(packageName: String?, uid: Int = BinderUtils.getCallerUid(),
        content: RouteContent = RouteContent.LOCATION): RoutingDecision =
        decisionFor(packageName, uid, FakeLoc.runtimeSnapshots.current().routing, content)

    /** Resolve against a caller-captured config so one request cannot mix routing revisions. */
    fun decisionFor(packageName: String?, uid: Int, config: RoutingConfig?,
        content: RouteContent = RouteContent.LOCATION): RoutingDecision {
        config ?: return RoutingDecision.Global
        if (config.mode == RoutingMode.GLOBAL) return RoutingDecision.Global
        if (BinderUtils.isCoreUid(uid)) return RoutingDecision.Global
        val packages = packageName?.takeIf { it.isNotBlank() }?.let { listOf(it) }
            ?: runCatching { BinderUtils.getUidPackageNames(uid = uid)?.toList().orEmpty() }.getOrDefault(emptyList())
        return decisionForPackages(uid, config, packages, content) { packageNameToCheck ->
            runCatching { BinderUtils.isSystemPackages(packageNameToCheck) }.getOrDefault(false)
        }
    }

    internal fun decisionForPackages(
        uid: Int,
        config: RoutingConfig,
        packages: Collection<String>,
        content: RouteContent = RouteContent.LOCATION,
        isSystemPackage: (String) -> Boolean = { false },
    ): RoutingDecision {
        if (BinderUtils.isCoreUid(uid)) return RoutingDecision.Global
        if (packages.isEmpty()) return RoutingDecision.Deny
        if (packages.any(isSystemPackage)) return RoutingDecision.Global
        val table = runCatching { RoutingTable(config, content) }.getOrNull() ?: return RoutingDecision.Deny
        return table.decision(uid, packages, false)
    }

    fun shouldDeliver(listener: android.os.IInterface): Boolean = route(listener) !is Route.Denied

    fun route(listener: android.os.IInterface, routing: RoutingConfig? = FakeLoc.runtimeSnapshots.current().routing): Route {
        val config = routing ?: return Route.Default
        if (config.mode == RoutingMode.GLOBAL) return Route.Default
        val uid = callerUids[listener.asBinder()] ?: return Route.Default
        if (BinderUtils.isCoreUid(uid)) return Route.Default
        val router = routerFor(config) ?: return Route.Default
        return when (val decision = router.decision(uid)) {
            RoutingDecision.Deny -> Route.Denied
            is RoutingDecision.Scenario -> Route.Scenario(decision.scenarioId)
            is RoutingDecision.Point -> Route.Point(decision.point)
            RoutingDecision.Global -> Route.Default
        }
    }

    sealed class Route {
        data object Default : Route()
        data object Denied : Route()
        data class Scenario(val scenarioId: String) : Route()
        data class Point(val point: com.system.location.service.core.geo.Wgs84) : Route()
    }

    @Synchronized
    private fun routerFor(config: RoutingConfig): CallerRouter? {
        if (cachedConfig !== config) {
            cachedRouter = runCatching { CallerRouter(RoutingTable(config), Lookup) }.getOrNull()
            cachedConfig = config
        }
        return cachedRouter
    }

    private object Lookup : PackageUidLookup {
        override fun packagesForUid(uid: Int): List<String> =
            runCatching { BinderUtils.getUidPackageNames(uid = uid)?.toList().orEmpty() }.getOrDefault(emptyList())

        override fun isSystemPackage(packageName: String): Boolean =
            runCatching { BinderUtils.isSystemPackages(packageName) }.getOrDefault(false)
    }
}
