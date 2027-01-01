package de.mm20.launcher2.store.action

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import de.mm20.launcher2.crashreporter.CrashReporter
import de.mm20.launcher2.store.fetcher.StoreFetcherRegistry
import de.mm20.launcher2.store.installer.AppInstaller
import de.mm20.launcher2.store.installer.DownloadResult
import de.mm20.launcher2.store.installer.Downloader
import de.mm20.launcher2.store.installer.InstallResult
import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.model.StoreItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import de.mm20.launcher2.store.installer.InstallEvents
import de.mm20.launcher2.store.options.StoreOptions
import de.mm20.launcher2.store.updater.StoreInstallQueue
import de.mm20.launcher2.store.updater.StoreQueueEntry
import de.mm20.launcher2.store.updater.StoreUpdatePolicy

sealed interface StoreAction {
    /** A duplicate, cancelled or no longer authorized queued request. */
    data object Skipped : StoreAction
    /** The install/update was handed off to the Play Store app; Telos has no further visibility. */
    data object LaunchedPlayStore : StoreAction
    data object Installing : StoreAction
    data object Installed : StoreAction
    data class Failed(val reason: String, val cause: Throwable? = null, val signatureMismatch: Boolean = false) : StoreAction
}

/**
 * Decides how to fulfill an install/update request for a [StoreItem], based on its [AppSource]:
 * - [AppSource.AffiliatePlayStore] never touches the network or [AppInstaller] directly - it
 *   launches the Play Store app with a `referrer` URI attached, so install attribution flows to
 *   whoever is credited for the referral.
 * - Every other source resolves a release (via [StoreFetcherRegistry] if the item doesn't already
 *   carry one), downloads it through [downloader], and installs it through [installer].
 */
class StoreActionHandler(
    private val context: Context,
    private val installer: AppInstaller,
    private val downloader: Downloader,
    private val fetcherRegistry: StoreFetcherRegistry,
    private val repository: de.mm20.launcher2.store.repository.StoreRepository,
    private val options: StoreOptions,
) {
    val queue = StoreInstallQueue(
        parallel = { options.global.value.parallelUpdates },
        pauseTransfer = downloader::pause,
        resumeTransfer = downloader::resume,
    )

    suspend fun install(
        item: StoreItem,
        silentOnly: Boolean = false,
        authorize: suspend (StoreItem) -> Boolean = { true },
        onInstalling: () -> Unit = {},
    ): StoreAction = queue.run(
        StoreQueueEntry(
            id = item.id,
            packageName = item.packageName.takeUnless { it.isBlank() || it == UNKNOWN_PACKAGE },
            label = item.displayName,
            launcher = StoreUpdatePolicy.isTelosLauncher(item, context.packageName),
        ),
    ) {
        // The queued request identifies a particular source and release, not permission to
        // install a different APK if the user re-points/removes the tracked item meanwhile.
        val current = currentRequest(item) ?: return@run StoreAction.Skipped
        if (!authorize(current)) return@run StoreAction.Skipped
        installNow(current, silentOnly, authorize, onInstalling)
    } ?: StoreAction.Skipped

    private suspend fun currentRequest(request: StoreItem): StoreItem? =
        repository.getAll().firstOrNull {
            it.id == request.id && it.packageName == request.packageName &&
                it.source == request.source && it.latestRelease == request.latestRelease
        }?.takeUnless {
            options.item(it.id).trackOnly ||
                (request.installedVersionCode != null && !it.hasUpdate) ||
                (request.installedVersionCode == null && it.installedVersionCode != null)
        }

    private suspend fun installNow(
        item: StoreItem,
        silentOnly: Boolean,
        authorize: suspend (StoreItem) -> Boolean,
        onInstalling: () -> Unit,
    ): StoreAction {
        val source = item.source
        if (source is AppSource.AffiliatePlayStore) {
            if (silentOnly) return StoreAction.Skipped
            if (!queue.beginInstall(item.id, source.packageName)) return StoreAction.Skipped
            val current = currentRequest(item) ?: return StoreAction.Skipped
            if (!authorize(current)) return StoreAction.Skipped
            return launchPlayStore(source)
        }

        val release = item.latestRelease ?: fetcherRegistry.fetchLatestRelease(source)
            ?: return StoreAction.Failed("Could not resolve a release for ${item.packageName}")

        val fileName = "${item.packageName}-${release.version}.apk"
        val download = downloader.download(release.downloadUrl, fileName, item.id)
        val apkFile = when (download) {
            is DownloadResult.Success -> download.file
            is DownloadResult.Failed -> {
                download.cause?.let { CrashReporter.logException(Exception(download.reason, it)) }
                return StoreAction.Failed(download.reason, download.cause)
            }
        }

        return withDownloadedApk(apkFile) {
            // The APK says which app it is: remember it for apps added from a web address, and refuse a
            // file that is for another app than the one tracked here.
            val archive = context.packageManager.getPackageArchiveInfo(apkFile.path, 0)
            val detected = archive?.packageName
            val known = item.packageName != UNKNOWN_PACKAGE
            if (detected != null && known && detected != item.packageName) {
                return@withDownloadedApk StoreAction.Failed("This file is for $detected, not for ${item.packageName}")
            }
            val packageName = detected ?: item.packageName
            if (packageName == context.packageName && !StoreUpdatePolicy.isTelosLauncher(item, context.packageName))
                return@withDownloadedApk StoreAction.Skipped
            if (!queue.beginInstall(item.id, packageName)) return@withDownloadedApk StoreAction.Skipped
            val current = currentRequest(item) ?: return@withDownloadedApk StoreAction.Skipped
            if (!authorize(current)) return@withDownloadedApk StoreAction.Skipped
            if (detected != null && !known) repository.updatePackageName(item.id, detected)

            onInstalling()
            // Subscribe before the handoff so even an immediate PackageInstaller callback is
            // not lost. Once handed off, neither queue Cancel nor closing the screen may cancel
            // the install or free the package reservation while the system owns it.
            val completion = CoroutineScope(Dispatchers.Default).async(start = CoroutineStart.UNDISPATCHED) {
                InstallEvents.events.first { it.packageName == packageName }
            }
            try {
                currentCoroutineContext().ensureActive()
                // The user explicitly requested this install (or automatic permission was
                // revalidated). Do not interrupt a privileged/freeze transaction mid-handoff
                // simply because the originating screen or Worker is cancelled.
                withContext(NonCancellable) {
                    when (val result = if (silentOnly) installer.installSilently(apkFile, packageName) else installer.install(apkFile, packageName)) {
                        is InstallResult.Success -> StoreAction.Installed
                        is InstallResult.Pending -> {
                            val event = withTimeoutOrNull(PENDING_RESULT_TIMEOUT) { completion.await() }
                            when {
                                event == null -> StoreAction.Installing // unknown, never claim success
                                event.success -> StoreAction.Installed
                                else -> StoreAction.Failed(event.details)
                            }
                        }
                        is InstallResult.Failed -> {
                            result.cause?.let { CrashReporter.logException(Exception(result.reason, it)) }
                            StoreAction.Failed(result.reason, result.cause, result.signatureMismatch)
                        }
                    }
                }
            } finally { completion.cancel() }
        }
    }

    /** Asks Android to uninstall [packageName] (the system shows its confirmation). */
    fun uninstall(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        }
    }

    companion object {
        private const val PENDING_RESULT_TIMEOUT = 30 * 60 * 1000L
        /** Placeholder package name of an app added by web address, until its first download */
        const val UNKNOWN_PACKAGE = "unknown.package"
    }

    /**
     * `market://details?id=<pkg>&referrer=<referrer>` with `com.android.vending` targeted
     * explicitly - without `setPackage`, a bare `market://` intent can be picked up by any app
     * registered as a handler for it, which would silently drop the referral.
     */
    private suspend fun launchPlayStore(source: AppSource.AffiliatePlayStore): StoreAction =
        withContext(Dispatchers.Main) {
            val uri = Uri.parse("market://details")
                .buildUpon()
                .appendQueryParameter("id", source.packageName)
                .appendQueryParameter("referrer", source.referrer)
                .build()
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                setPackage("com.android.vending")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(intent)
                StoreAction.LaunchedPlayStore
            } catch (e: ActivityNotFoundException) {
                StoreAction.Failed("Play Store is not installed", e)
            }
        }
}
