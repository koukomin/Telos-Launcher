package de.mm20.launcher2.data.comms

import android.content.ComponentName
import android.content.Context
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.search.ResultScore
import de.mm20.launcher2.search.VirtualAppProvider
import de.mm20.launcher2.icons.LauncherIcon
import de.mm20.launcher2.search.VirtualAppIcon

internal class VirtualClockApp(private val context: Context) : VirtualSettingsApp("settings/clock") {
    override val key: String = "$Domain://clock"
    override val label: String get() = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, Domain)
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualClockApp",
    )
    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_clock_fg, 0xFF1F1A3A.toInt())

    companion object {
        const val Domain = "telos_clock_app"
    }
}

internal class VirtualAkouApp(private val context: Context) : VirtualSettingsApp("settings/akou") {
    override val key: String = "$Domain://akou"
    override val label: String get() = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, Domain)
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualAkouApp",
    )
    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_akou_fg, 0xFF8E24AA.toInt())

    companion object {
        const val Domain = "telos_akou_app"
    }
}

internal class VirtualMagnifierApp(private val context: Context) : VirtualSettingsApp("settings/magnifier") {
    override val key: String = "$Domain://magnifier"
    override val label: String get() = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, Domain)
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualMagnifierApp",
    )
    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_magnifier_fg, 0xFF3F51B5.toInt())

    companion object {
        const val Domain = "telos_magnifier_app"
    }
}

internal class VirtualFlashlightApp(private val context: Context) : VirtualSettingsApp("settings/flashlight") {
    override val key: String = "$Domain://flashlight"
    override val label: String get() = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, Domain)
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualFlashlightApp",
    )
    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_flashlight_fg, 0xFFFF9F00.toInt())

    companion object {
        const val Domain = "telos_flashlight_app"
    }
}

internal class VirtualFitApp(private val context: Context) : VirtualSettingsApp(SettingsDeepLinkContract.ROUTE_FIT) {
    override val key: String = "$Domain://fit"
    override val label: String get() = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, Domain)
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualFitApp",
    )
    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_fit_fg, 0xFF00E676.toInt())

    companion object {
        const val Domain = "telos_fit_app"
    }
}

internal class VirtualSyncApp(private val context: Context) : VirtualSettingsApp(SettingsDeepLinkContract.ROUTE_SYNC) {
    override val key: String = "$Domain://sync"
    override val label: String get() = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, Domain)
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualSyncApp",
    )
    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_sync_fg, 0xFF6366F1.toInt())

    companion object {
        const val Domain = "telos_sync_app"
    }
}

internal class VirtualWeatherApp(private val context: Context) : VirtualSettingsApp(SettingsDeepLinkContract.ROUTE_WEATHER) {
    override val key: String = "$Domain://weather"
    override val label: String get() = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, Domain)
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.tools.VirtualWeatherApp",
    )
    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_weather_fg, 0xFF0288D1.toInt())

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
        VirtualFitApp(context),
        VirtualSyncApp(context),
    )
}
