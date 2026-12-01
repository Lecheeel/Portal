package com.system.location.service.hook.hooks.wlan

import com.system.location.service.hook.utils.BinderUtils

internal object WifiCallerPolicy {
    fun mayRewrite(
        packageName: String,
        uid: Int,
        isVerifiedSystemPackage: (String, Int) -> Boolean = BinderUtils::isVerifiedSystemPackage,
    ): Boolean = !BinderUtils.isCoreUid(uid) && !isVerifiedSystemPackage(packageName, uid)
}
