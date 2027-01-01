package de.mm20.launcher2.base

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** Remembers verified browsers whose disabled activities disappear from Android's resolver. */
object BrowserPackageCache {
    const val ALIAS = "de.mm20.launcher2.ui.appmanagement.TelosLinkRouter"
    private const val DEFAULT_BROWSER = "default_browser"
    private const val BROWSERS = "browsers"

    private fun prefs(context: Context) = context.getSharedPreferences("telos_link_router", Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean =
        context.packageManager.getComponentEnabledSetting(ComponentName(context, ALIAS)) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    fun setEnabled(context: Context, enabled: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context, ALIAS),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    fun defaultBrowser(context: Context): String? = prefs(context).getString(DEFAULT_BROWSER, null)

    fun setDefaultBrowser(context: Context, packageName: String?) {
        prefs(context).edit().putString(DEFAULT_BROWSER, packageName).apply()
    }

    @Suppress("DEPRECATION")
    fun browserLabel(context: Context, packageName: String): String? =
        try {
            val pm = context.packageManager
            pm.getApplicationInfo(packageName, PackageManager.MATCH_DISABLED_COMPONENTS).loadLabel(pm).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

    @Suppress("DEPRECATION")
    @Synchronized
    fun refresh(context: Context): Set<String> {
        val pm = context.packageManager
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        val active = pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            .map { it.activityInfo.packageName }
        val preferences = prefs(context)
        val previous = preferences.getStringSet(BROWSERS, emptySet()).orEmpty()
        val known = mergeBrowserPackages(context.packageName, active, previous) { packageName ->
            try {
                pm.getApplicationInfo(packageName, PackageManager.MATCH_DISABLED_COMPONENTS)
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
        }
        if (known != previous) preferences.edit().putStringSet(BROWSERS, known).apply()
        return known
    }
}

internal fun mergeBrowserPackages(
    ownPackage: String,
    discovered: Collection<String>,
    cached: Set<String>,
    isInstalled: (String) -> Boolean,
): Set<String> = (discovered + cached.filter(isInstalled)).toSet() - ownPackage
