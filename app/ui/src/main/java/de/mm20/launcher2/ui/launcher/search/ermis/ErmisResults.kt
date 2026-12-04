package de.mm20.launcher2.ui.launcher.search.ermis

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.comms.ermis.ErmisMessage
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ktx.tryStartActivity
import de.mm20.launcher2.ui.launcher.search.common.list.ListItemSurface

fun LazyListScope.ErmisResults(
    messages: List<ErmisMessage>,
    isLocked: Boolean,
    reverse: Boolean,
) {
    if (isLocked) {
        item(key = "ermis-locked") {
            val context = LocalContext.current
            ListItemSurface(isFirst = true, isLast = true, reverse = reverse) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            context.tryStartActivity(Intent().apply {
                                setClassName(context.packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME)
                                putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, SettingsDeepLinkContract.ROUTE_ERMIS)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            })
                        }
                        .padding(16.dp)
                ) {
                    Text(
                        stringResource(I18nR.string.ermis_search_locked_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(I18nR.string.ermis_search_locked_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        return
    }

    messages.forEachIndexed { index, msg ->
        item(key = "ermis-${msg.accountId}-${msg.uid}") {
            val context = LocalContext.current
            ListItemSurface(isFirst = index == 0, isLast = index == messages.lastIndex, reverse = reverse) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            context.tryStartActivity(Intent().apply {
                                setClassName(context.packageName, SettingsDeepLinkContract.ACTIVITY_CLASS_NAME)
                                putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, SettingsDeepLinkContract.ROUTE_ERMIS)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            })
                        }
                        .padding(16.dp)
                ) {
                    Text(
                        msg.subject.ifBlank { msg.from },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${msg.from} • ${msg.body}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
