package de.mm20.launcher2.ui.network.firewall

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.network.api.AppDirectory
import de.mm20.launcher2.ui.component.TelosInstalledAppIcon

/** The launcher icon of an installed app, loaded off the main thread via the shared LRU cache. */
@Composable
internal fun NetAppIcon(packageName: String?, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    TelosInstalledAppIcon(packageName = packageName, size = size, modifier = modifier)
}

/** Main package of the app with this uid, for [NetAppIcon]. */
internal fun AppDirectory.packageOf(uid: Int): String? = byUid(uid)?.packageName

internal fun formatDateTime(context: Context, ms: Long): String =
    DateUtils.formatDateTime(
        context, ms,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
    )

internal fun formatClock(context: Context, ms: Long): String =
    DateUtils.formatDateTime(context, ms, DateUtils.FORMAT_SHOW_TIME)
