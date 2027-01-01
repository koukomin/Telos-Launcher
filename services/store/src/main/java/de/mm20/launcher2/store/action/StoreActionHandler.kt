package de.mm20.launcher2.store.action

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import de.mm20.launcher2.store.security.ReleaseVerificationPolicy
import android.net.Uri
import de.mm20.launcher2.crashreporter.CrashReporter
import de.mm20.launcher2.store.fetcher.StoreFetcherRegistry
import de.mm20.launcher2.store.installer.AppInstaller
import de.mm20.launcher2.store.installer.DownloadResult
import de.mm20.launcher2.store.installer.StoreDownloadRedirectPolicy
import de.mm20.launcher2.store.installer.Downloader
import de.mm20.launcher2.store.installer.InstallResult
import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.model.StoreItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import de.mm20.launcher2.store.installer.InstallEvents
import de.mm20.launcher2.store.installer.InstallEvent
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
    ): StoreAction {
        val selected = options.global.value.installer
        return queue.run(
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
            if (!authorize(current) || options.global.value.installer != selected) return@run StoreAction.Skipped
            installNow(current, silentOnly, authorize, onInstalling, selected)
        } ?: StoreAction.Skipped
    }

    private suspend fun currentRequest(request: StoreItem): StoreItem? =
        repository.getAll().firstOrNull {
            it.id == request.id && it.packageName == request.packageName &&
                it.source == request.source && ReleaseVerificationPolicy.sameStoredRelease(request.latestRelease, it.latestRelease)
        }?.takeUnless {
            options.item(it.id).trackOnly ||
                (request.installedVersionCode != null && !it.hasUpdate) ||
                (request.installedVersionCode == null && it.installedVersionCode != null)
        }?.let { stored ->
            stored.copy(latestRelease = stored.latestRelease?.let { artifact ->
                artifact.copy(sha256 = request.latestRelease?.sha256 ?: artifact.sha256)
            })
        }

    private suspend fun installNow(
        item: StoreItem,
        silentOnly: Boolean,
        authorize: suspend (StoreItem) -> Boolean,
        onInstalling: () -> Unit,
        selectedInstaller: String,
    ): StoreAction {
        val source = item.source
        if (source is AppSource.AffiliatePlayStore) {
            if (silentOnly) return StoreAction.Skipped
            if (!queue.beginInstall(item.id, source.packageName)) return StoreAction.Skipped
            val current = currentRequest(item) ?: return StoreAction.Skipped
            if (!authorize(current)) return StoreAction.Skipped
            return launchPlayStore(source)
        }

        // Cached Room records do not yet persist digests. Re-resolve GitHub and F-Droid
        // before installing and reject a changed source asset rather than installing it silently.
        val cached = item.latestRelease
        val release = if (cached == null || source is AppSource.GitHub || source is AppSource.FDroid) {
            val fresh = fetcherRegistry.fetchLatestRelease(source)
                ?: return StoreAction.Failed("Could not verify current source release for ${item.packageName}")
            if (cached != null && !ReleaseVerificationPolicy.sameAsset(cached, fresh)) {
                return StoreAction.Failed("Source release changed; refresh the app before installing")
            }
            fresh
        } else cached
        if (source is AppSource.FDroid && release.sha256 == null) {
            return StoreAction.Failed("F-Droid source did not supply an authenticated APK digest")
        }

        val fileName = "${item.packageName}-${release.version}.apk"
        val download = downloader.download(
            release.downloadUrl, fileName, item.id,
            if (source is AppSource.FDroid) StoreDownloadRedirectPolicy.NO_REDIRECTS
            else StoreDownloadRedirectPolicy.HTTPS_ONLY,
        )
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
                ?: return@withDownloadedApk StoreAction.Failed("Downloaded file is not a readable APK")
            // Verify what the source promised: hash (when published) and versionCode.
            if (release.size != null && apkFile.length() != release.size) {
                return@withDownloadedApk StoreAction.Failed("Download size differs from source metadata")
            }
            release.sha256?.let { expected ->
                val coroutine = currentCoroutineContext()
                val actual = withContext(Dispatchers.IO) {
                    ReleaseVerificationPolicy.sha256(apkFile) { coroutine.ensureActive() }
                }
                if (!ReleaseVerificationPolicy.digestMatches(expected, actual)) {
                    return@withDownloadedApk StoreAction.Failed("SHA-256 verification failed for ${item.packageName}")
                }
            }
            val archiveCode = if (android.os.Build.VERSION.SDK_INT >= 28) archive.longVersionCode
                else @Suppress("DEPRECATION") archive.versionCode.toLong()
            if (release.versionCode != null && archiveCode != release.versionCode) {
                return@withDownloadedApk StoreAction.Failed(
                    "Version mismatch for ${item.packageName}: source promised ${release.versionCode}, APK is $archiveCode",
                )
            }
            val detected = archive.packageName?.takeIf { it.isNotBlank() }
                ?: return@withDownloadedApk StoreAction.Failed("APK package name unavailable")
            val known = item.packageName != UNKNOWN_PACKAGE && item.packageName.isNotBlank()
            if (known && detected != item.packageName) {
                return@withDownloadedApk StoreAction.Failed("This file is for $detected, not for ${item.packageName}")
            }
            val packageName = detected
            val installedCode = try {
                val installed = context.packageManager.getPackageInfo(
                    packageName, PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES,
                )
                if ((silentOnly || item.installedVersionCode != null) &&
                    (installed.applicationInfo?.flags ?: 0) and android.content.pm.ApplicationInfo.FLAG_INSTALLED == 0) {
                    return@withDownloadedApk StoreAction.Failed("Installed package unavailable; update blocked")
                }
                if (android.os.Build.VERSION.SDK_INT >= 28) installed.longVersionCode
                else @Suppress("DEPRECATION") installed.versionCode.toLong()
            } catch (_: PackageManager.NameNotFoundException) {
                null
            } catch (_: RuntimeException) {
                return@withDownloadedApk StoreAction.Failed("Installed package version unavailable")
            }
            if ((silentOnly || item.installedVersionCode != null) && installedCode == null) {
                return@withDownloadedApk StoreAction.Failed("Installed package version unavailable; update blocked")
            }
            if (installedCode != null && archiveCode < installedCode) {
                return@withDownloadedApk StoreAction.Failed(
                    "Version downgrade blocked; use the bundle installer with explicit downgrade confirmation",
                )
            }
            if (packageName == context.packageName && !StoreUpdatePolicy.isTelosLauncher(item, context.packageName))
                return@withDownloadedApk StoreAction.Skipped
            if (installer.hasPendingSystemInstall(packageName)) return@withDownloadedApk StoreAction.Skipped
            if (!queue.beginInstall(item.id, packageName)) return@withDownloadedApk StoreAction.Skipped
            val current = currentRequest(item) ?: return@withDownloadedApk StoreAction.Skipped
            if (!authorize(current) || options.global.value.installer != selectedInstaller) return@withDownloadedApk StoreAction.Skipped
            if (!known) repository.updatePackageName(item.id, detected)

            onInstalling()
            // Subscribe before the handoff so even an immediate PackageInstaller callback is
            // not lost. Once handed off, neither queue Cancel nor closing the screen may cancel
            // the install or free the package reservation while the system owns it.
            val results = Channel<InstallEvent>(Channel.BUFFERED)
            val completion = CoroutineScope(Dispatchers.Default).launch(start = CoroutineStart.UNDISPATCHED) {
                InstallEvents.events.collect { event ->
                    if (event.packageName == packageName) results.send(event)
                }
            }
            suspend fun terminal(pending: InstallResult.Pending): InstallEvent {
                while (true) {
                    val event = results.receive()
                    if (event.matches(pending)) return event
                }
            }
            var retained = false
            try {
                currentCoroutineContext().ensureActive()
                // The user explicitly requested this install (or automatic permission was
                // revalidated). Do not interrupt a privileged/freeze transaction mid-handoff
                // simply because the originating screen or Worker is cancelled.
                withContext(NonCancellable) {
                    when (val result = installer.installAuthorized(apkFile, packageName, selectedInstaller, silentOnly)) {
                        is InstallResult.Success -> StoreAction.Installed
                        is InstallResult.Pending -> {
                            val event = withTimeoutOrNull(PENDING_RESULT_TIMEOUT) { terminal(result) }
                            if (event != null) {
                                if (event.success) StoreAction.Installed else StoreAction.Failed(event.details)
                            } else {
                                // Transfer the visible reservation to the process-local monitor.
                                // A timeout alone is not evidence that Android released the install.
                                queue.retainPending(item.id) {
                                    try {
                                        if (result.sessionId == null) {
                                            terminal(result) // external activity owns its result
                                        } else {
                                            var missing = 0
                                            while (true) {
                                                if (withTimeoutOrNull(5_000) { terminal(result) } != null) break
                                                val stillActive = installer.hasPendingSystemInstall(packageName)
                                                missing = if (stillActive) 0 else missing + 1
                                                if (missing >= 3 && installer.reconcileRetiredSession(packageName, result)) break
                                            }
                                        }
                                    } finally { completion.cancel(); results.cancel() }
                                }
                                retained = true
                                StoreAction.Installing // never claim success from elapsed time
                            }
                        }
                        is InstallResult.Failed -> {
                            result.cause?.let { CrashReporter.logException(Exception(result.reason, it)) }
                            StoreAction.Failed(result.reason, result.cause, result.signatureMismatch)
                        }
                    }
                }
            } finally {
                if (!retained) { completion.cancel(); results.cancel() }
            }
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
