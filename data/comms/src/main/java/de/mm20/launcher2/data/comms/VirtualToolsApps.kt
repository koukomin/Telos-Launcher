package de.mm20.launcher2.data.comms

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.search.NullSerializer
import de.mm20.launcher2.search.ResultScore
import de.mm20.launcher2.search.SavableSearchable
import de.mm20.launcher2.search.SearchableSerializer
import de.mm20.launcher2.search.VirtualAppProvider
import de.mm20.launcher2.icons.LauncherIcon
import de.mm20.launcher2.search.VirtualAppIcon

internal class VirtualClockApp(context: Context) : Application {
    override val key: String = "$Domain://clock"
    override val label: String = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, "telos_clock_app")
    override val labelOverride: String? = null
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualClockApp",
    )
    override val isSuspended: Boolean = false
    override val user: UserHandle = Process.myUserHandle()
    override val versionName: String? = null

    override val canUninstall: Boolean = false
    override fun uninstall(context: Context) {}
    override fun openAppDetails(context: Context) {}
    override val canShareApk: Boolean = false

    override fun overrideLabel(label: String): SavableSearchable = this

    override fun launch(context: Context, options: Bundle?): Boolean {
        return try {
            val intent = Intent().apply {
                setClassName(context.packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME)
                putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, "settings/clock")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent, options)
            true
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_clock_fg, 0xFF1F1A3A.toInt())

    override fun getSerializer(): SearchableSerializer = NullSerializer()

    companion object {
        const val Domain = "telos_clock_app"
    }
}

internal class VirtualAkouApp(context: Context) : Application {
    override val key: String = "$Domain://akou"
    override val label: String = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, "telos_akou_app")
    override val labelOverride: String? = null
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualAkouApp",
    )
    override val isSuspended: Boolean = false
    override val user: UserHandle = Process.myUserHandle()
    override val versionName: String? = null

    override val canUninstall: Boolean = false
    override fun uninstall(context: Context) {}
    override fun openAppDetails(context: Context) {}
    override val canShareApk: Boolean = false

    override fun overrideLabel(label: String): SavableSearchable = this

    override fun launch(context: Context, options: Bundle?): Boolean {
        return try {
            val intent = Intent().apply {
                setClassName(context.packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME)
                putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, "settings/akou")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent, options)
            true
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_akou_fg, 0xFF8E24AA.toInt())

    override fun getSerializer(): SearchableSerializer = NullSerializer()

    companion object {
        const val Domain = "telos_akou_app"
    }
}

internal class VirtualMagnifierApp(context: Context) : Application {
    override val key: String = "$Domain://magnifier"
    override val label: String = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, "telos_magnifier_app")
    override val labelOverride: String? = null
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualMagnifierApp",
    )
    override val isSuspended: Boolean = false
    override val user: UserHandle = Process.myUserHandle()
    override val versionName: String? = null

    override val canUninstall: Boolean = false
    override fun uninstall(context: Context) {}
    override fun openAppDetails(context: Context) {}
    override val canShareApk: Boolean = false

    override fun overrideLabel(label: String): SavableSearchable = this

    override fun launch(context: Context, options: Bundle?): Boolean {
        return try {
            val intent = Intent().apply {
                setClassName(context.packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME)
                putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, "settings/magnifier")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent, options)
            true
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_magnifier_fg, 0xFF3F51B5.toInt())

    override fun getSerializer(): SearchableSerializer = NullSerializer()

    companion object {
        const val Domain = "telos_magnifier_app"
    }
}

internal class VirtualFlashlightApp(context: Context) : Application {
    override val key: String = "$Domain://flashlight"
    override val label: String = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, "telos_flashlight_app")
    override val labelOverride: String? = null
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualFlashlightApp",
    )
    override val isSuspended: Boolean = false
    override val user: UserHandle = Process.myUserHandle()
    override val versionName: String? = null

    override val canUninstall: Boolean = false
    override fun uninstall(context: Context) {}
    override fun openAppDetails(context: Context) {}
    override val canShareApk: Boolean = false

    override fun overrideLabel(label: String): SavableSearchable = this

    override fun launch(context: Context, options: Bundle?): Boolean {
        return try {
            val intent = Intent().apply {
                setClassName(context.packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME)
                putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, "settings/flashlight")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent, options)
            true
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_flashlight_fg, 0xFFFF9F00.toInt())

    override fun getSerializer(): SearchableSerializer = NullSerializer()

    companion object {
        const val Domain = "telos_flashlight_app"
    }
}

internal class VirtualFitApp(context: Context) : Application {
    override val key: String = "$Domain://fit"
    override val label: String = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, "telos_fit_app")
    override val labelOverride: String? = null
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualFitApp",
    )
    override val isSuspended: Boolean = false
    override val user: UserHandle = Process.myUserHandle()
    override val versionName: String? = null

    override val canUninstall: Boolean = false
    override fun uninstall(context: Context) {}
    override fun openAppDetails(context: Context) {}
    override val canShareApk: Boolean = false

    override fun overrideLabel(label: String): SavableSearchable = this

    override fun launch(context: Context, options: Bundle?): Boolean {
        return try {
            val intent = Intent().apply {
                setClassName(context.packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME)
                putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, SettingsDeepLinkContract.ROUTE_FIT)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent, options)
            true
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_fit_fg, 0xFF00E676.toInt())

    override fun getSerializer(): SearchableSerializer = NullSerializer()

    companion object {
        const val Domain = "telos_fit_app"
    }
}

internal class VirtualWeatherApp(context: Context) : Application {
    override val key: String = "$Domain://weather"
    override val label: String = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, Domain)
    override val labelOverride: String? = null
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualWeatherApp",
    )
    override val isSuspended: Boolean = false
    override val user: UserHandle = Process.myUserHandle()
    override val versionName: String? = null

    override val canUninstall: Boolean = false
    override fun uninstall(context: Context) {}
    override fun openAppDetails(context: Context) {}
    override val canShareApk: Boolean = false

    override fun overrideLabel(label: String): SavableSearchable = this

    override fun launch(context: Context, options: Bundle?): Boolean {
        return try {
            val intent = Intent().apply {
                setClassName(context.packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME)
                putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, SettingsDeepLinkContract.ROUTE_WEATHER)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent, options)
            true
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_weather_fg, 0xFF0288D1.toInt())

    override fun getSerializer(): SearchableSerializer = NullSerializer()

    companion object {
        const val Domain = "telos_weather_app"
    }
}

internal class ToolsVirtualAppProvider(private val context: Context) : VirtualAppProvider {
    override fun getVirtualApps(): List<Application> = listOf(
        VirtualClockApp(context),
        VirtualWeatherApp(context),
        VirtualAkouApp(context),
        VirtualMagnifierApp(context),
        VirtualFlashlightApp(context),
        VirtualFitApp(context)
    )
}
