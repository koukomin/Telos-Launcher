package de.mm20.launcher2.data.comms

import android.content.Context
import android.content.Intent
import android.os.Bundle
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.search.VirtualApplication

/** Common launcher behavior for built-in Telos virtual apps routed through SettingsActivity. */
internal abstract class VirtualSettingsApp(
    private val route: String,
) : VirtualApplication {
    override fun launch(context: Context, options: Bundle?): Boolean {
        return try {
            val intent = Intent().apply {
                setClassName(context.packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME)
                putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, route)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent, options)
            true
        } catch (_: Exception) {
            false
        }
    }
}
