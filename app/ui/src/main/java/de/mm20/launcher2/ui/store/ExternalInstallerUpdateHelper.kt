package de.mm20.launcher2.ui.store

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.pm.PackageInfoCompat
import de.mm20.launcher2.appmanagement.shizuku.TelosShizukuHost
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.ktx.PrivilegedShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Coordinates updates for apps installed by external stores (Aurora, Obtainium, F-Droid, Play Store):
 * - When Shizuku/Root is active and Telos Store knows the upstream release (GitHub/GitLab/F-Droid),
 *   updates directly inside Telos Store via Shizuku.
 * - Otherwise unfreezes the original installer app (even if frozen), opens it, and automatically
 *   re-freezes it once the target app's versionCode increases after a successful update.
 */
internal object ExternalInstallerUpdateHelper {
    private val watchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val THAW_WAIT_MS = 5_000L
    private const val UPDATE_WATCH_TIMEOUT_MS = 15 * 60 * 1000L
    private const val UPDATE_POLL_INTERVAL_MS = 3_000L

    private val systemInstallers = setOf(
        "com.android.shell",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
    )

    suspend fun canDirectShizukuUpdate(): Boolean = withContext(Dispatchers.IO) {
        TelosShizukuHost.status.value.running || runCatching { PrivilegedShell.rootAvailable() }.getOrDefault(false)
    }

    fun isSystemShellInstaller(installerPkg: String?): Boolean =
        installerPkg.isNullOrBlank() || installerPkg in systemInstallers

    suspend fun openInstallerWithAutoRefreeze(
        context: Context,
        freezeManager: FreezeManager,
        targetPackage: String,
        installerPackage: String,
        onFallbackDirectUpdate: (() -> Unit)? = null,
    ) {
        val appContext = context.applicationContext
        val initialVersionCode = getVersionCode(appContext, targetPackage)
        val wasInstallerFrozen = withContext(Dispatchers.IO) { freezeManager.isFrozen(installerPackage) }
        val wasTargetFrozen = withContext(Dispatchers.IO) { freezeManager.isFrozen(targetPackage) }

        val toUnfreeze = buildList {
            if (wasInstallerFrozen) add(installerPackage)
            if (wasTargetFrozen) add(targetPackage)
        }
        if (toUnfreeze.isNotEmpty()) {
            freezeManager.unfreeze(toUnfreeze, fromUser = true)
            waitUntilUnfrozen(freezeManager, toUnfreeze)
        }

        val launched = launchInstallerForApp(context, installerPackage, targetPackage)
        if (!launched) {
            if (wasInstallerFrozen || wasTargetFrozen) {
                freezeManager.freeze(toUnfreeze)
            }
            onFallbackDirectUpdate?.invoke()
            return
        }

        if (wasInstallerFrozen || wasTargetFrozen) {
            watchScope.launch {
                val deadline = System.currentTimeMillis() + UPDATE_WATCH_TIMEOUT_MS
                while (System.currentTimeMillis() < deadline) {
                    delay(UPDATE_POLL_INTERVAL_MS)
                    val currentVersion = getVersionCode(appContext, targetPackage)
                    if (initialVersionCode > 0L && currentVersion > initialVersionCode) {
                        // Brief settle delay so the installer finishes cleanup before re-freezing.
                        delay(2_500L)
                        val refreeze = buildList {
                            if (wasInstallerFrozen) add(installerPackage)
                            if (wasTargetFrozen) add(targetPackage)
                        }
                        if (refreeze.isNotEmpty()) {
                            runCatching { freezeManager.freeze(refreeze) }
                        }
                        break
                    }
                }
            }
        }
    }

    private suspend fun waitUntilUnfrozen(freezeManager: FreezeManager, packages: List<String>) {
        val deadline = System.currentTimeMillis() + THAW_WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            val stillFrozen = withContext(Dispatchers.IO) { packages.any { freezeManager.isFrozen(it) } }
            if (!stillFrozen) return
            delay(200L)
        }
    }

    private fun launchInstallerForApp(context: Context, installerPackage: String, targetPackage: String): Boolean {
        val pm = context.packageManager
        // Prefer direct market:// deep link for Play Store / Aurora Store so user lands straight on Update.
        if (installerPackage == PlayStoreInventory.PLAY_PACKAGE || installerPackage == PlayStoreInventory.AURORA_PACKAGE) {
            val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$targetPackage"))
                .setPackage(installerPackage)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(marketIntent) }.isSuccess) return true
        }
        val launchIntent = pm.getLaunchIntentForPackage(installerPackage)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } ?: return false
        return runCatching { context.startActivity(launchIntent) }.isSuccess
    }

    private fun getVersionCode(context: Context, packageName: String): Long = runCatching {
        val flags = PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS
        val info = context.packageManager.getPackageInfo(packageName, flags)
        PackageInfoCompat.getLongVersionCode(info)
    }.getOrDefault(-1L)
}
