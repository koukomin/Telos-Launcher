package de.mm20.launcher2.applications

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.drawable.AdaptiveIconDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.getSystemService
import de.mm20.launcher2.compat.PackageManagerCompat
import de.mm20.launcher2.ktx.getApplicationIconOrNull
import de.mm20.launcher2.icons.ColorLayer
import de.mm20.launcher2.icons.LauncherIcon
import de.mm20.launcher2.icons.StaticIconLayer
import de.mm20.launcher2.icons.StaticLauncherIcon
import de.mm20.launcher2.icons.TintedIconLayer
import de.mm20.launcher2.icons.TransparentLayer
import de.mm20.launcher2.icons.toStaticLauncherIcon
import de.mm20.launcher2.ktx.getSerialNumber
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.search.ResultScore
import de.mm20.launcher2.search.SearchableSerializer
import de.mm20.launcher2.search.StoreLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class LauncherApp(
    override val componentName: ComponentName,
    override val label: String,
    override val user: UserHandle,
    private val launcherActivityInfo: LauncherActivityInfo?,
    private val applicationInfo: ApplicationInfo,
    override val versionName: String?,
    override val isSuspended: Boolean = false,
    internal val userSerialNumber: Long,
    override val labelOverride: String? = null,
    override val searchAliases: List<String> = emptyList(),
    override val score: ResultScore = ResultScore.Unspecified,
    /**
     * Set only for entries discovered through the disabled-components fallback scan (frozen
     * apps): [launcherActivityInfo] can't be resolved for a disabled component, but this
     * [ActivityInfo] - obtained via a MATCH_DISABLED_COMPONENTS-aware query - can still resolve
     * an icon for it.
     */
    private val disabledActivityInfo: ActivityInfo? = null,
) : Application {

    /**
     * Cached result of the normalized label.
     * First string is the normalizer ID
     * Second string is the normalized label
     */
    internal var cachedNormalizerResult: Pair<String, String>? = null


    constructor(
        context: Context,
        launcherActivityInfo: LauncherActivityInfo,
        score: ResultScore = ResultScore.Unspecified,
    ) : this(
        componentName = launcherActivityInfo.componentName,
        label = launcherActivityInfo.label.toString(),
        user = launcherActivityInfo.user,
        launcherActivityInfo = launcherActivityInfo,
        applicationInfo = launcherActivityInfo.applicationInfo,
        versionName = getPackageVersionName(
            context,
            launcherActivityInfo.applicationInfo.packageName
        ),
        isSuspended = launcherActivityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SUSPENDED != 0,
        userSerialNumber = launcherActivityInfo.user.getSerialNumber(context),
        searchAliases = extraSearchLabels(
            context,
            launcherActivityInfo.applicationInfo,
            launcherActivityInfo.label.toString(),
            activityLabelRes = if (android.os.Build.VERSION.SDK_INT >= 31) {
                launcherActivityInfo.activityInfo?.labelRes ?: 0
            } else 0,
        ),
        score = score,
    )

    private val isMainProfile = user == Process.myUserHandle()

    private val isSystemApp: Boolean =
        applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0

    override val canUninstall: Boolean
        get() = !isSystemApp && isMainProfile

    override val domain: String = Domain
    override val preferDetailsOverLaunch: Boolean = false

    override fun overrideLabel(label: String): LauncherApp {
        return this.copy(labelOverride = label)
    }

    override val key: String
        // For backwards compatibility, user serial number is not included in main profile
        get() = if (isMainProfile) "${domain}://${componentName.packageName}:${componentName.className}"
        else "${domain}://${componentName.packageName}:${componentName.className}:${userSerialNumber}_${user.hashCode()}"


    override suspend fun loadIcon(
        context: Context,
        size: Int,
        themed: Boolean,
    ): LauncherIcon? {
        try {
            var icon =
                withContext(Dispatchers.IO) {
                    if (launcherActivityInfo != null) {
                        launcherActivityInfo.getIcon(0)
                    } else if (disabledActivityInfo != null) {
                        disabledActivityInfo.loadIcon(context.packageManager)
                    } else if (componentName.className.isNotEmpty()) {
                        runCatching { context.packageManager.getActivityIcon(componentName) }.getOrElse {
                            val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
                            runCatching { context.packageManager.getActivityInfo(componentName, flags).loadIcon(context.packageManager) }
                                .getOrElse { context.packageManager.getApplicationIconOrNull(componentName.packageName) }
                        }
                    } else {
                        runCatching { applicationInfo.loadIcon(context.packageManager) }
                            .getOrElse { context.packageManager.getApplicationIconOrNull(componentName.packageName) }
                    }
                } ?: return null

            // Work / Dual / Private copies use the same AdaptiveIconDrawable (and icon-pack
            // mask) as Personal. Profile identity is the briefcase / lock / person badge,
            // not PackageManager.getUserBadgedIcon, which flattens adaptive icons to a
            // bitmap and drops circular packs.

            if (icon is AdaptiveIconDrawable) {
                val monochrome = if (themed && isAtLeastApiLevel(33)) icon.monochrome else null
                if (monochrome != null) {
                    return StaticLauncherIcon(
                        foregroundLayer = TintedIconLayer(
                            scale = 1.5f,
                            icon = monochrome,
                        ),
                        backgroundLayer = ColorLayer()
                    )
                }
                val missingPlate = de.mm20.launcher2.icons.adaptiveBackgroundIsMissing(icon.background)
                return icon.toStaticLauncherIcon(
                    foregroundScale = if (missingPlate) 1f else 1.5f,
                    includeBackground = !missingPlate,
                )
            } else {
                return StaticLauncherIcon(
                    foregroundLayer = StaticIconLayer(
                        icon = icon,
                        scale = 1f,
                    ),
                    backgroundLayer = TransparentLayer
                )
            }
        } catch (e: PackageManager.NameNotFoundException) {
            return null
        }
    }

    override fun launch(context: Context, options: Bundle?): Boolean {
        de.mm20.launcher2.security.AppLaunchGate.notifyPreLaunch(context, componentName.packageName)
        val launcherApps = context.getSystemService<LauncherApps>() ?: return false
        try {
            launcherApps.startMainActivity(
                componentName,
                user,
                null,
                options
            )
        } catch (e: SecurityException) {
            Log.e("MM20", "Could not launch app", e)
            return false
        } catch (e: ActivityNotFoundException) {
            Log.e("MM20", "Could not launch app", e)
            return false
        }
        return true
    }

    override fun getStoreDetails(context: Context): StoreLink? {
        val pm = context.packageManager
        return try {
            val installSourceInfo =
                PackageManagerCompat.getInstallSource(pm, componentName.packageName)
            getStoreLinkForInstaller(
                installSourceInfo.initiatingPackageName,
                componentName.packageName
            )
        } catch (e: PackageManager.NameNotFoundException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    override fun uninstall(context: Context) {
        val intent = Intent(Intent.ACTION_DELETE)
        intent.data = Uri.parse("package:${componentName.packageName}")
        context.startActivity(intent)
    }

    override fun openAppDetails(context: Context) {
        if (componentName.className.isNotEmpty()) {
            val launcherApps = context.getSystemService<LauncherApps>() ?: return

            launcherApps.startAppDetailsActivity(
                componentName,
                user,
                null,
                null
            )
        } else {
            val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${componentName.packageName}")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }
    }

    override val canShareApk: Boolean = true
    override suspend fun shareApkFile(context: Context) {
        val launcherApps = context.getSystemService<LauncherApps>() ?: return
        var prepared: PreparedApkShare? = null
        var handedOff = false
        try {
            withContext(Dispatchers.IO) {
                val execution = coroutineContext
                // The selected profile's public APK files are the only source; never fall back
                // to another user's package or silently omit an inaccessible split.
                val info = launcherApps.getApplicationInfo(componentName.packageName, 0, user)
                prepared = prepareApkShare(
                    cacheDir = context.cacheDir,
                    packageName = componentName.packageName,
                    versionName = versionName,
                    publicBasePath = info.publicSourceDir,
                    publicSplitPaths = info.splitPublicSourceDirs?.toList().orEmpty(),
                    expectedSplitCount = info.splitSourceDirs?.size,
                    checkActive = { execution.ensureActive() },
                )
            }
            val share = prepared ?: return
            val uri = FileProvider.getUriForFile(
                context,
                context.applicationContext.packageName + ".fileprovider",
                share.file,
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = android.content.ClipData.newRawUri(null, uri)
                type = share.mime
            }
            withContext(Dispatchers.Main) {
                val chooser = Intent.createChooser(shareIntent, null)
                if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooser)
                // The receiving activity may read later; retain the completed cache file.
                handedOff = true
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("LauncherApp", "Unable to prepare complete APK for sharing", error)
        } finally {
            // Cancellation can occur during the IO→Main handoff, before a local result is returned.
            // Delete only this private temporary directory unless the chooser was launched.
            if (!handedOff) withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                prepared?.discard()
            }
        }
    }

    override fun getActivityInfo(context: Context): ActivityInfo? {
        if (isAtLeastApiLevel(31)) {
            return launcherActivityInfo?.activityInfo
        }
        return super.getActivityInfo(context)
    }

    companion object {
        internal fun extraSearchLabels(
            context: Context,
            applicationInfo: ApplicationInfo,
            localizedLabel: String,
            activityLabelRes: Int = 0,
        ): List<String> {
            val extras = LinkedHashSet<String>()
            applicationInfo.nonLocalizedLabel?.toString()?.trim()?.let { name ->
                if (name.isNotEmpty() && !name.equals(localizedLabel, ignoreCase = true)) extras += name
            }
            val res = activityLabelRes.takeIf { it != 0 } ?: applicationInfo.labelRes
            val english = labelInLocale(context, applicationInfo.packageName, res, java.util.Locale.ENGLISH)
            if (!english.isNullOrBlank() && !english.equals(localizedLabel, ignoreCase = true)) {
                extras += english
            }
            return extras.toList()
        }

        private fun labelInLocale(
            context: Context,
            packageName: String,
            labelRes: Int,
            locale: java.util.Locale,
        ): String? {
            if (labelRes == 0) return null
            return runCatching {
                val pkg = context.createPackageContext(packageName, 0)
                val config = android.content.res.Configuration(pkg.resources.configuration)
                config.setLocale(locale)
                pkg.createConfigurationContext(config).resources.getString(labelRes)
            }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        }

        private fun getStoreLinkForInstaller(
            installerPackage: String?,
            packageName: String?
        ): StoreLink? {
            if (packageName == null) return null
            return when (installerPackage) {
                "de.amazon.mShop.android", "com.amazon.venezia" -> {
                    StoreLink(
                        "Amazon App Shop",
                        "http://www.amazon.com/gp/mas/dl/android?p=${packageName}"
                    )
                }

                "com.android.vending" -> {
                    StoreLink(
                        "Google Play Store",
                        "https://play.google.com/store/apps/details?id=${packageName}"
                    )
                }

                "org.fdroid.fdroid", "com.aurora.adroid" -> {
                    StoreLink(
                        "F-Droid",
                        "https://f-droid.org/packages/${packageName}"
                    )
                }

                else -> null
            }
        }

        fun getPackageVersionName(context: Context, packageName: String): String? {
            return try {
                context.packageManager.getPackageInfo(packageName, 0).versionName
            } catch (e: PackageManager.NameNotFoundException) {
                null
            }
        }

        fun isSuspended(context: Context, packageName: String, user: UserHandle = Process.myUserHandle()): Boolean {
            return try {
                val launcherApps = context.getSystemService<LauncherApps>()
                if (launcherApps != null) {
                    val infoList = launcherApps.getActivityList(packageName, user)
                    if (infoList.isNotEmpty()) {
                        return (infoList[0].applicationInfo.flags and ApplicationInfo.FLAG_SUSPENDED) != 0
                    }
                }
                context.packageManager.getApplicationInfo(
                    packageName,
                    0
                ).flags and ApplicationInfo.FLAG_SUSPENDED != 0
            } catch (e: Exception) {
                false
            }
        }

        const val Domain = "app"
    }

    override fun getSerializer(): SearchableSerializer {
        return LauncherAppSerializer()
    }
}