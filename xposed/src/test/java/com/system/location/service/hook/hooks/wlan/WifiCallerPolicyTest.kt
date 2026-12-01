package com.system.location.service.hook.hooks.wlan

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiCallerPolicyTest {
    @Test fun frameworkAndRadioKeepPhysicalWifiRegardlessOfPackageName() {
        for (uid in listOf(-1, 0, 1000, 1001, 101000, 101001, 99901000)) {
            assertFalse("uid=$uid", WifiCallerPolicy.mayRewrite("example.client", uid) { _, _ ->
                error("Core UIDs do not need package verification")
            })
        }
    }

    @Test fun installedSystemPackagesKeepPhysicalWifi() {
        for (uid in listOf(10225, 110225)) {
            assertFalse(WifiCallerPolicy.mayRewrite("com.oplus.wifi", uid) { name, callerUid ->
                name == "com.oplus.wifi" && callerUid == uid
            })
        }
    }

    @Test fun packageNamesAloneDoNotGrantAnExemption() {
        for (packageName in listOf("example.client", "com.oplus.client", "com.android.client")) {
            assertTrue(WifiCallerPolicy.mayRewrite(packageName, 10225) { _, _ -> false })
        }
    }
}
