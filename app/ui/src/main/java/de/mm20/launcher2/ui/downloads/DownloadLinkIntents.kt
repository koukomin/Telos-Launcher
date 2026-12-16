package de.mm20.launcher2.ui.downloads

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import de.mm20.launcher2.applock.SettingsDeepLinkContract

private const val EXTRA_DOWNLOAD_REQUEST = "de.mm20.launcher2.settings.DOWNLOAD_REQUEST"

internal fun openInTelosDownloads(context: Context, url: String) =
    openInTelosDownloads(context, listOf(url))

/** Hands links to the existing Downloads task for confirmation. */
internal fun openInTelosDownloads(context: Context, urls: List<String>) {
    context.startActivity(downloadLinksIntent(context, urls))
}

// INVARIANT: A new handoff replaces the route even for identical links. The task identity stays stable.
internal fun downloadLinksIntent(context: Context, urls: List<String>): Intent =
    SettingsDeepLinkContract.virtualAppIntent(context, SettingsDeepLinkContract.ROUTE_DOWNLOADS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
        .putStringArrayListExtra(SettingsDeepLinkContract.EXTRA_DOWNLOAD_URLS, ArrayList(urls))
        .putExtra(EXTRA_DOWNLOAD_REQUEST, SystemClock.elapsedRealtimeNanos())

internal fun downloadsRouteFromIntent(intent: Intent): DownloadsRoute = DownloadsRoute(
    initialUrls = intent.getStringArrayListExtra(SettingsDeepLinkContract.EXTRA_DOWNLOAD_URLS).orEmpty(),
    requestId = intent.getLongExtra(EXTRA_DOWNLOAD_REQUEST, 0L),
)
