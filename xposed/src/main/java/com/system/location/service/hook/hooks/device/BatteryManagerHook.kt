package com.system.location.service.hook.hooks.device

import android.os.BatteryManager
import com.system.location.service.core.environment.BatteryLevelPolicy
import com.system.location.service.hook.scope.HookInstaller
import com.system.location.service.hook.utils.FakeLoc
import io.github.libxposed.api.XposedInterface.Hooker

/** Overrides BatteryManager capacity reads in selected, framework-authorized app processes. */
internal object BatteryManagerHook {
    fun install(classLoader: ClassLoader, packageName: String) {
        val batteryManager = runCatching { classLoader.loadClass(BatteryManager::class.java.name) }.getOrNull()
            ?: return
        HookInstaller.hookAllMethods(batteryManager, "getIntProperty", Hooker { chain ->
            val original = chain.proceed()
            val propertyId = chain.args.firstOrNull() as? Int ?: return@Hooker original
            val configuration = FakeLoc.runtimeSnapshots.current().configuration
            val level = BatteryLevelPolicy.reportedCapacity(
                propertyId = propertyId,
                capacityPropertyId = BatteryManager.BATTERY_PROPERTY_CAPACITY,
                enabled = configuration.batterySimulationEnabled,
                targetSelected = packageName in configuration.batteryTargets,
                level = configuration.batterySimulationLevel,
            ) ?: return@Hooker original
            if (original is Int) level else original
        })
        HookInstaller.hookAllMethods(batteryManager, "getLongProperty", Hooker { chain ->
            val original = chain.proceed()
            val propertyId = chain.args.firstOrNull() as? Int ?: return@Hooker original
            val configuration = FakeLoc.runtimeSnapshots.current().configuration
            val level = BatteryLevelPolicy.reportedCapacity(
                propertyId = propertyId,
                capacityPropertyId = BatteryManager.BATTERY_PROPERTY_CAPACITY,
                enabled = configuration.batterySimulationEnabled,
                targetSelected = packageName in configuration.batteryTargets,
                level = configuration.batterySimulationLevel,
            ) ?: return@Hooker original
            if (original is Long) level.toLong() else original
        })
    }
}
