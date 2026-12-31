package de.mm20.launcher2.ui.common

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import de.mm20.launcher2.search.SavableSearchable

/**
 * Cross-feature activity contracts. Feature modules must not depend on the
 * launcher shell (:app:ui) or on each other just to open a screen, so the
 * activities that still live in the shell are addressed by component name.
 * Class names and extra keys are part of the contract: keep them in sync
 * with the activities in :app:ui.
 */
object TelosActivityIntents {
    private fun intent(context: Context, className: String): Intent =
        Intent().setComponent(ComponentName(context.packageName, className))

    fun photoViewer(context: Context, uris: List<String>, index: Int): Intent =
        intent(context, "de.mm20.launcher2.ui.media.photos.PhotoViewerActivity")
            .putStringArrayListExtra("de.mm20.launcher2.photos.URIS", ArrayList(uris))
            .putExtra("de.mm20.launcher2.photos.INDEX", index)

    fun settings(context: Context, route: String? = null): Intent =
        intent(context, "de.mm20.launcher2.ui.settings.SettingsActivity").apply {
            if (route != null) putExtra("de.mm20.launcher2.settings.ROUTE", route)
        }

    fun documentViewer(context: Context): Intent =
        intent(context, "de.mm20.launcher2.ui.media.docs.DocumentViewerActivity")

    fun apkInstall(context: Context): Intent =
        intent(context, "de.mm20.launcher2.ui.store.ApkInstallActivity")

    fun startMediaTrimmer(context: Context, uri: Uri, isVideo: Boolean) {
        context.startActivity(
            intent(context, "de.mm20.launcher2.ui.media.trim.MediaTrimmerActivity").apply {
                putExtra("extra_uri", uri.toString())
                putExtra("extra_is_video", isVideo)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
        )
    }
}

/**
 * Sync-managed trash hook. The sync engine lives in the shell; feature
 * modules ask through here. The shell registers its handler at startup
 * (see registerSyncTrashHook in :app:ui); unregistered means "not managed".
 */
object SyncTrash {
    @Volatile
    var handler: (suspend (Context, String) -> Boolean)? = null

    suspend fun trashSyncFile(context: Context, path: String): Boolean =
        handler?.invoke(context, path) ?: false
}

/**
 * App-launch hook. Launching a searchable (app lock, thawing, shortcuts)
 * lives in the launcher shell (:app:ui SearchableItemVM); feature modules
 * ask through here. The shell registers its handler at startup (see
 * registerAppLaunchHook in :app:ui); unregistered means "cannot launch".
 */
object AppLaunch {
    @Volatile
    var handler: ((Context, SavableSearchable) -> Boolean)? = null

    fun launch(context: Context, searchable: SavableSearchable): Boolean =
        handler?.invoke(context, searchable) ?: false
}

/**
 * Embedded system-dashboard tab hosts. The tweaks and security-hub bodies
 * still live in the shell (:app:ui) while the dashboard is in
 * :feature:system, so the shell registers them at startup (see
 * registerSystemDashboardHosts in :app:ui, called from LauncherApplication);
 * unregistered means the tab renders empty.
 */
object SystemDashboardHosts {
    @Volatile
    var tweaks: (@Composable () -> Unit)? = null

    @Volatile
    var securityHub: (@Composable (Modifier) -> Unit)? = null
}
