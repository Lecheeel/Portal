package com.system.location.service.hook.hooks.provider

import android.location.Location
import com.system.location.service.core.routing.RoutingDecision
import com.system.location.service.hook.BaseLocationHook
import com.system.location.service.hook.hooks.ListenerRouting
import com.system.location.service.hook.runtime.CurrentLocationDelivery
import com.system.location.service.hook.runtime.Reflection
import com.system.location.service.hook.utils.BinderUtils
import com.system.location.service.hook.utils.FakeLoc
import com.system.location.service.hook.utils.Logger
import com.system.location.service.hook.utils.ProviderReadContext
import com.system.location.service.hook.utils.ProviderView
import com.system.location.service.hook.utils.hook
import com.system.location.service.hook.utils.onceHook
import io.github.libxposed.api.XposedInterface

/** Supplies a cache candidate for a single request while Android controls access and coarse filtering. */
internal object CurrentLocationProviderHook : BaseLocationHook() {
    fun install(loader: ClassLoader) {
        val manager = Reflection.findClassIfExists(
            "com.android.server.location.provider.LocationProviderManager", loader,
        ) ?: return
        val registration = Reflection.findClassIfExists(
            manager.name + "\$GetCurrentLocationListenerRegistration", loader,
        )
        val activate = registration?.let { Reflection.findMethodExactIfExists(it, "onActive") }
        val requestClass = Reflection.findClassIfExists("android.location.LastLocationRequest", loader)
        val identityClass = Reflection.findClassIfExists("android.location.util.identity.CallerIdentity", loader)
        val last = if (requestClass != null && identityClass != null) {
            Reflection.findMethodExactIfExists(manager, "getLastLocation",
                requestClass, identityClass, Int::class.javaPrimitiveType!!)
        } else null
        if (activate == null && last == null) return
        val cache = Reflection.findMethodExactIfExists(manager, "getLastLocationUnsafe",
            Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!,
            Boolean::class.javaPrimitiveType!!, Long::class.javaPrimitiveType!!) ?: return
        // Confine the replacement to the provider serving the active single request.
        cache.hook(XposedInterface.Hooker { chain ->
            val original = chain.proceed()
            CurrentLocationDelivery.sampleFor(chain.thisObject) ?: original
        })
        activate?.onceHook(XposedInterface.Hooker { chain ->
            if (!FakeLoc.enable || FakeLoc.disableGetCurrentLocation) return@Hooker chain.proceed()
            val target = chain.thisObject ?: return@Hooker chain.proceed()
            // onActive is reached after the platform checks the provider switch, permissions,
            // background policy and AppOps eligibility. Never manufacture a null callback result.
            val request = runCatching {
                val owner = requireNotNull(Reflection.callMethod(target, "getOwner"))
                val identity = requireNotNull(Reflection.callMethod(target, "getIdentity"))
                request(owner, identity)
            }.onFailure { Logger.error("Cannot resolve current-location registration", it) }
                .getOrNull() ?: return@Hooker chain.proceed()
            CurrentLocationDelivery.during(request.owner, { sample(request) }) { chain.proceed() }
        })
        last?.onceHook(XposedInterface.Hooker { chain ->
            if (!FakeLoc.enable) return@Hooker chain.proceed()
            val owner = chain.thisObject ?: return@Hooker chain.proceed()
            val identity = chain.args.getOrNull(1) ?: return@Hooker null
            val request = runCatching { request(owner, identity) }.getOrNull() ?: return@Hooker null
            val context = ProviderView.capture()
            if (!context.state.configuration.enabled) return@Hooker chain.proceed()
            val route = context.state.routing?.let { routing ->
                ListenerRouting.decisionForPackages(request.uid, routing, listOf(request.pkg)) {
                    BinderUtils.isVerifiedSystemPackage(it, request.uid)
                }
            } ?: RoutingDecision.Global
            if (route is RoutingDecision.Deny) return@Hooker null
            CurrentLocationDelivery.during(owner, { sample(request, context, route) }) { chain.proceed() }
        })
        Logger.info("single-request provider cache candidates installed")
    }

    private fun sample(request: Request): Location? {
        if (!FakeLoc.enable || FakeLoc.disableGetCurrentLocation) return null
        val context = ProviderView.capture()
        if (!context.state.configuration.enabled) return null
        val route = ListenerRouting.decisionFor(request.pkg, request.uid, context.state.routing)
        if (route is RoutingDecision.Deny) return null
        return sample(request, context, route)
    }

    private fun sample(request: Request, context: ProviderReadContext, route: RoutingDecision): Location =
        locationForProvider(request.provider,
            scenarioId = (route as? RoutingDecision.Scenario)?.scenarioId,
            point = (route as? RoutingDecision.Point)?.point, context = context)

    private fun request(owner: Any, identity: Any): Request = Request(
        owner, Reflection.callMethod(owner, "getName") as String,
        Reflection.callMethod(identity, "getUid") as Int,
        Reflection.callMethod(identity, "getPackageName") as String,
    )

    private data class Request(val owner: Any, val provider: String, val uid: Int, val pkg: String)
}
