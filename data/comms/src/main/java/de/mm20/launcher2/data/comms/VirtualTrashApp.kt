package de.mm20.launcher2.data.comms

import android.content.ComponentName
import android.content.Context
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.search.ResultScore
import de.mm20.launcher2.search.VirtualAppProvider
import de.mm20.launcher2.icons.LauncherIcon
import de.mm20.launcher2.search.VirtualAppIcon

internal class VirtualTrashApp(context: Context) : VirtualSettingsApp(SettingsDeepLinkContract.ROUTE_TRASH) {
    override val key: String = "$Domain://trash"
    override val label: String = de.mm20.launcher2.search.TelosAppLabels.forDomain(context, Domain)
    override val keywords: List<String> = de.mm20.launcher2.search.TelosAppKeywords.forDomain(Domain)
    override val domain: String = Domain
    override val score: ResultScore = ResultScore.Unspecified

    override val componentName: ComponentName = ComponentName(
        context.packageName,
        "de.mm20.launcher2.comms.VirtualTrashApp",
    )
    override suspend fun loadIcon(context: Context, size: Int, themed: Boolean): LauncherIcon? =
        VirtualAppIcon.adaptive(context, de.mm20.launcher2.base.R.drawable.ic_app_trash_fg, 0xFFE53935.toInt())

    companion object {
        const val Domain = "telos_trash_app"
    }
}

internal class TrashVirtualAppProvider(private val context: Context) : VirtualAppProvider {
    override fun getVirtualApps(): List<Application> = listOf(VirtualTrashApp(context))
}
