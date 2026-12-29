package com.system.location.service.hook.hooks.telephony

import com.system.location.service.core.routing.RouteContent
import android.telephony.TelephonyManager
import com.system.location.service.core.environment.CellType
import com.system.location.service.hook.utils.BinderUtils
import com.system.location.service.hook.utils.FakeLoc
import io.github.libxposed.api.XposedInterface.Hooker
import com.system.location.service.hook.utils.hookAllMethods
import com.system.location.service.hook.hooks.ListenerRouting

/** Returns radio types derived from the caller's applicable target cell profile. */
object PhoneTypeHooks {
    fun hook(classLoader: ClassLoader) {
        val manager = com.system.location.service.hook.runtime.Reflection
            .findClassIfExists("com.android.phone.PhoneInterfaceManager", classLoader) ?: return

        val gsmPhoneType = Hooker { chain ->
            val original = chain.proceed()
            val state = FakeLoc.runtimeSnapshots.current()
            if (state.configuration.carrierIdentityEnabled) {
                val carrier = CarrierIdentityRuntime.profileForCall(chain.executable.name, chain.args)
                if (carrier != null) return@Hooker TelephonyManager.PHONE_TYPE_GSM
                if (original == 0) return@Hooker original
            }
            val route = ListenerRouting.decisionFor(null, BinderUtils.getCallerUid(), state.routing, RouteContent.CARRIER)
            if (!TelephonyCallerPolicy.shouldRewrite(
                    state.configuration.enabled,
                    BinderUtils.isSystemAppsCall(),
                    route,
                )
            ) return@Hooker original
            val profile = CellInfoSynthesis.profileForRoute(state, route)
            telephonyTargetIdentity(profile)?.phoneType ?: TelephonyManager.PHONE_TYPE_NONE
        }
        listOf("getActivePhoneType", "getActivePhoneTypeForSlot").forEach {
            manager.hookAllMethods(it, gsmPhoneType)
        }

        val networkType = Hooker { chain ->
            val original = chain.proceed()
            val state = FakeLoc.runtimeSnapshots.current()
            val route = ListenerRouting.decisionFor(null, BinderUtils.getCallerUid(), state.routing, RouteContent.CARRIER)
            val rewrite = TelephonyCallerPolicy.shouldRewrite(state.configuration.enabled, BinderUtils.isSystemAppsCall(), route)
            val carrier = if (state.configuration.carrierIdentityEnabled)
                CarrierIdentityRuntime.profileForCall(chain.executable.name, chain.args) else null
            if (rewrite) {
                when (CellInfoSynthesis.nearbyServing(state, route, carrier?.virtual == true)?.type) {
                    CellType.NR -> return@Hooker TelephonyManager.NETWORK_TYPE_NR
                    CellType.LTE -> return@Hooker TelephonyManager.NETWORK_TYPE_LTE
                    else -> Unit
                }
            }
            if (state.configuration.carrierIdentityEnabled) {
                if (carrier != null) return@Hooker if (carrier.radio ==
                    com.system.location.service.core.carrier.CarrierRadio.NR)
                    TelephonyManager.NETWORK_TYPE_NR else TelephonyManager.NETWORK_TYPE_LTE
                if (original == 0) return@Hooker original
            }
            if (!rewrite) return@Hooker original
            val profile = CellInfoSynthesis.profileForRoute(state, route)
            telephonyTargetIdentity(profile)?.networkType ?: TelephonyManager.NETWORK_TYPE_UNKNOWN
        }
        listOf(
            "getNetworkType",
            "getDataNetworkType",
            "getNetworkTypeForSubscriber",
            "getDataNetworkTypeForSubscriber",
        ).forEach { manager.hookAllMethods(it, networkType) }
    }
}
