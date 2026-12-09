package de.mm20.launcher2.ktx

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

fun PackageManager.getApplicationInfoOrNull(
    packageName: String,
    flags: Int = 0,
): ApplicationInfo? {
    return try {
        getApplicationInfo(packageName, flags)
    } catch (e: PackageManager.NameNotFoundException) {
        try {
            getApplicationInfo(packageName, flags or PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES)
        } catch (e2: Exception) {
            null
        }
    }
}

fun PackageManager.getApplicationIconOrNull(
    packageName: String,
): Drawable? {
    return try {
        getApplicationIcon(packageName)
    } catch (e: Exception) {
        try {
            val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
            val appInfo = getApplicationInfo(packageName, flags)
            appInfo.loadIcon(this)
        } catch (e2: Exception) {
            null
        }
    }
}