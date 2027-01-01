package de.mm20.launcher2.data.store.installer

import android.content.Context
import de.mm20.launcher2.i18n.R
import de.mm20.launcher2.crashreporter.CrashReporter
import de.mm20.launcher2.database.AppDatabase
import de.mm20.launcher2.store.installer.AppInstaller
import de.mm20.launcher2.store.installer.InstallResult
import java.io.File
import java.io.InputStream
import kotlin.text.startsWith
import kotlin.text.removePrefix

/** User-selected installation path, with journaled freeze restoration. */
class TelosPackageInstaller(
    private val context: Context,
    private val freezeManager: de.mm20.launcher2.freeze.FreezeManager,
    private val options: de.mm20.launcher2.store.options.StoreOptions,
    private val autoFreeze: de.mm20.launcher2.freeze.AutoFreezeController,
) : AppInstaller {

    private val shizuku = ShizukuInstallBackend(context)
    private val root = RootInstallBackend(context.packageName)
    private val sessionApi = SessionApiInstallBackend(context)

    override fun hasPendingSystemInstall(packageName: String): Boolean = try {
        context.packageManager.packageInstaller.mySessions.any { it.appPackageName == packageName }
    } catch (_: RuntimeException) { true }

    override suspend fun reconcileRetiredSession(packageName: String, pending: InstallResult.Pending): Boolean =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val sessionId = pending.sessionId ?: return@withContext false
            try {
                if (context.packageManager.packageInstaller.getSessionInfo(sessionId) != null)
                    return@withContext false
                // The exact session is gone, not necessarily successful. Restore our own
                // journal and refresh the actual installed version; never infer installation.
                val freezeToken = pending.freezeToken
                if (freezeToken != null &&
                    !freezeManager.finishFrozenUpdate(packageName, freezeToken) &&
                    freezeManager.hasPendingFrozenUpdate(packageName)) return@withContext false
                if (freezeManager.hasPendingFrozenUpdate(packageName)) return@withContext false
                autoFreeze.endNetworkIsolation(packageName)
                val versionCode = resolveInstalledVersionCode(context, packageName)
                AppDatabase.getInstance(context).storeItemDao()
                    .updateInstalledVersion(packageName, versionCode)
                true
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
              catch (_: Exception) { false }
        }

    override suspend fun isAvailable(): Boolean {
        // sessionApi.isAvailable() is always true - the standard API works unconditionally.
        return true
    }

    override suspend fun canInstallSilently(): Boolean {
        val selected = options.global.value.installer
        if (!StoreInstallPolicy.isPrivilegedSelection(selected)) return false
        val shizukuReady = selected != "root" && shizuku.isAvailable() && shizuku.hasPermission()
        val checkRoot = selected == "root" || (selected == "auto" && !shizukuReady)
        return StoreInstallPolicy.canInstallSilently(
            selected, shizukuReady, checkRoot && root.isAvailable() && root.hasPermission(), deviceOwner = false,
        )
    }

    override suspend fun canInstallSilentlyInBackground(): Boolean {
        val selected = options.global.value.installer
        if (selected != "shizuku" && selected != "auto") return false
        return StoreInstallPolicy.canInstallSilentlyInBackground(
            selected, shizuku.isAvailable() && shizuku.hasPermission(), deviceOwner = false,
        )
    }

    override fun externalInstallers(): List<de.mm20.launcher2.store.installer.InstallerChoice> =
        externalInstallerActivities(context).map { info ->
            de.mm20.launcher2.store.installer.InstallerChoice(
                "external:" + android.content.ComponentName(info.activityInfo.packageName, info.activityInfo.name).flattenToString(),
                info.loadLabel(context.packageManager).toString())
        }

    private suspend fun freezeBackend(selected: String): String? {
        // Restoring a frozen app is separate from selecting an installer. Never probe
        // su for a session/external selection: it can display an authorization prompt.
        return when {
            shizuku.isAvailable() && shizuku.hasPermission() -> "Shizuku"
            isDeviceOwner() -> "DeviceOwner"
            selected in setOf("root", "auto") && root.isAvailable() && root.hasPermission() -> "Root"
            else -> null
        }
    }

    private fun isDeviceOwner() = context.getSystemService(android.app.admin.DevicePolicyManager::class.java)
        ?.isDeviceOwnerApp(context.packageName) == true

    private fun failed(cause: Throwable? = null, details: String? = cause?.message) = InstallResult.Failed(
        context.getString(de.mm20.launcher2.i18n.R.string.au_store_msg_install_failed) +
            details?.takeIf { it.isNotBlank() }?.take(8192)?.let { "\n$it" }.orEmpty(), cause)

    override suspend fun install(apk: File, packageName: String): InstallResult =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { installOnIo(apk, packageName) }

    override suspend fun installSilently(apk: File, packageName: String): InstallResult =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            installOnIo(apk, packageName, silentOnly = true)
        }

    override suspend fun installAuthorized(apk: File, packageName: String, selectedInstaller: String, silentOnly: Boolean): InstallResult =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            installOnIo(apk, packageName, silentOnly, selectedInstaller)
        }

    private suspend fun installOnIo(apk: File, packageName: String, silentOnly: Boolean = false, selected: String = options.global.value.installer): InstallResult {
        if (options.global.value.installer != selected) return failed(IllegalStateException("Selected installer changed"))
        if (silentOnly && !canInstallSilentlyInBackground()) return failed()
        if (hasPendingSystemInstall(packageName)) return failed()
        if (freezeManager.hasPendingFrozenUpdate(packageName)) return InstallResult.Failed(context.getString(de.mm20.launcher2.i18n.R.string.hf_store_installing))
        val isolate = options.global.value.playUpdateBlockNetwork
        if (isolate) autoFreeze.isolateNetworkForUpdate(packageName)
        val result = try {
            installApkOnIo(apk, packageName, silentOnly, selected)
        } catch (error: Exception) {
            if (isolate) autoFreeze.endNetworkIsolation(packageName)
            throw error
        }
        if (isolate && result !is InstallResult.Pending) {
            autoFreeze.endNetworkIsolation(packageName)
        }
        return result
    }

    private suspend fun installApkOnIo(apk: File, packageName: String, silentOnly: Boolean, selected: String): InstallResult {
        val archive = context.packageManager.getPackageArchiveInfo(apk.path, 0)
            ?: return failed(IllegalArgumentException("Invalid APK"))
        if (archive.packageName != packageName) return failed(IllegalArgumentException("APK package does not match the selected app"))
        val archiveCode = if (android.os.Build.VERSION.SDK_INT >= 28) archive.longVersionCode
            else @Suppress("DEPRECATION") archive.versionCode.toLong()
        val installedCode = resolveInstalledVersionCode(context, packageName)
        if ((silentOnly && installedCode == null) || (installedCode != null && archiveCode < installedCode)) {
            return failed(IllegalStateException("Installed version unavailable for automatic update or downgrade not authorized"))
        }
        StoreInstallSecurity.scanAndLog(context, apk, packageName)
        if (!StoreInstallSecurity.signatureMatchesInstalled(context, apk, packageName, requireInstalled = silentOnly)) {
            return InstallResult.Failed("APK signer continuity could not be established.", signatureMismatch = true)
        }
        StoreInstallSecurity.backupInstalledApk(context, packageName)

        if (options.global.value.installer != selected) return failed(IllegalStateException("Selected installer changed"))
        if (silentOnly && selected != "shizuku" && selected != "auto") return failed()
        val shizukuReady = selected in setOf("shizuku", "auto") && shizuku.isAvailable()
        val rootReady = !silentOnly && (selected == "root" || (selected == "auto" && !shizukuReady)) && root.isAvailable()
        val privileged = StoreInstallPolicy.backends(selected, shizukuReady, rootReady).mapNotNull { id ->
            when (id) {
                "shizuku" -> shizuku
                "root" -> root
                else -> null
            }
        }
        if (StoreInstallPolicy.isPrivilegedSelection(selected) && privileged.isEmpty()) return failed(IllegalStateException("Selected installer is unavailable"))
        for (backend in privileged) {
            if (!backend.isAvailable() || !(if (silentOnly) backend.hasPermission() else backend.requestPermission())) {
                return failed(IllegalStateException("Selected privileged installer is not authorized"))
            }
            var result: BackendInstallResult = BackendInstallResult.Failed("Install did not start")
            var restored = true
            var lease: String? = null
            try {
                if (options.global.value.installer != selected) return failed(IllegalStateException("Selected installer changed"))
                lease = freezeManager.beginFrozenUpdate(packageName,
                    if (backend === shizuku) "Shizuku" else "Root", thawFirst = false)
                result = backend.install(apk, packageName, allowDowngrade = false)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                result = BackendInstallResult.Failed(error.message ?: "Frozen update failed", error)
            } finally {
                restored = lease?.let { freezeManager.finishFrozenUpdate(packageName, it) } ?: true
            }
            if (!restored) return InstallResult.Failed(
                context.getString(de.mm20.launcher2.i18n.R.string.freeze_restore_all) + ": " +
                    context.getString(de.mm20.launcher2.i18n.R.string.pdft_error_title))
            return when (val installed = result) {
                is BackendInstallResult.Success -> {
                    // Shizuku/root installs finish synchronously (unlike the session API path,
                    // whose result arrives later via InstallResultReceiver) - persist the new
                    // installedVersionCode to Room right here so the UI unsticks immediately.
                    val versionCode = resolveInstalledVersionCode(context, packageName)
                    AppDatabase.getInstance(context).storeItemDao()
                        .updateInstalledVersion(packageName, versionCode)
                    StoreApkCleanup.delete(apk)
                    File(context.cacheDir, "apk-backups/$packageName-backup.apk").let { StoreApkCleanup.delete(it) }
                    InstallResult.Success
                }
                is BackendInstallResult.Failed -> {
                    CrashReporter.logException(Exception("${backend::class.simpleName}: ${installed.reason}", installed.cause))
                    return failed(installed.cause, installed.reason)
                }
            }
        }

        // A session/external selection is never a privileged fallback, including device owners.
        if (silentOnly || (selected != "session" && !selected.startsWith("external:"))) return failed()

        var pending = false
        var lease: String? = null
        try {
            val frozen = freezeManager.isFrozen(packageName)
            // Journal before compatibility thaw; the separately authorized freeze backend
            // restores state but does not substitute the selected installer.
            val restorationBackend = if (frozen) freezeBackend(selected)
                ?: return InstallResult.Failed(context.getString(de.mm20.launcher2.i18n.R.string.freeze_no_backend_available))
                else "DeviceOwner"
            if (options.global.value.installer != selected) return failed(IllegalStateException("Selected installer changed"))
            lease = freezeManager.beginFrozenUpdate(packageName, restorationBackend)
            if (selected.startsWith("external:")) {
                val component = android.content.ComponentName.unflattenFromString(selected.removePrefix("external:"))
                    ?: return failed(IllegalStateException("Installer is no longer available"))
                val available = externalInstallerActivities(context).any {
                    it.activityInfo.packageName == component.packageName && it.activityInfo.name == component.className
                }
                if (!available) return failed(IllegalStateException("Installer is no longer available"))
                // Copy into our provider's cache; external apps cannot read a private download path.
                val shared = File(context.cacheDir, "store-handoff").apply { mkdirs() }
                shared.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 60 * 60 * 1000L }?.forEach { it.delete() }
                val copy = File(shared, java.util.UUID.randomUUID().toString() + ".apk")
                apk.inputStream().use { input -> copy.outputStream().use { input.copyTo(it, 64 * 1024) } }
                val handoffId = java.util.UUID.randomUUID().toString()
                context.startActivity(android.content.Intent(context, ExternalInstallActivity::class.java).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra("component", component.flattenToString())
                    putExtra("file", copy.path)
                    putExtra(InstallResultReceiver.EXTRA_PACKAGE_NAME, packageName)
                    putExtra(InstallResultReceiver.EXTRA_FREEZE_TOKEN, lease)
                    putExtra(InstallResultReceiver.EXTRA_HANDOFF_ID, handoffId)
                    putExtra("previousVersion", resolveInstalledVersionCode(context, packageName) ?: Long.MIN_VALUE)
                    putExtra("version", if (android.os.Build.VERSION.SDK_INT >= 28) archive.longVersionCode else archive.versionCode.toLong())
                })
                pending = true
                return InstallResult.Pending(handoffId = handoffId, freezeToken = lease)
            }
            var sessionId: Int? = null
            return when (val result = sessionApi.install(apk, packageName, lease, silentOnly = false, onCommitted = { sessionId = it })) {
                is BackendInstallResult.Success -> { pending = true; InstallResult.Pending(sessionId = sessionId, freezeToken = lease) }
                is BackendInstallResult.Failed -> failed(result.cause, result.reason)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            CrashReporter.logException(error)
            return failed(error)
        } finally {
            if (!pending) lease?.let { freezeManager.finishFrozenUpdate(packageName, it) }
        }
    }

    /** Spool in bounded chunks so streams use the same package validation and freeze policy. */
    suspend fun installFromStream(apkStream: InputStream, packageName: String, sizeBytes: Long = -1): InstallResult {
        val temporary = File.createTempFile("store-install-", ".apk", context.cacheDir)
        return try {
            temporary.outputStream().use { apkStream.copyTo(it, 64 * 1024) }
            install(temporary, packageName)
        } finally { temporary.delete() }
    }

    override suspend fun installSplits(
        apks: List<File>,
        packageName: String,
        installOptions: de.mm20.launcher2.store.installer.InstallOptions,
    ): InstallResult = installSplitsAuthorized(apks, packageName, installOptions, options.global.value.installer)

    suspend fun installSplitsAuthorized(
        apks: List<File>,
        packageName: String,
        installOptions: de.mm20.launcher2.store.installer.InstallOptions,
        selectedInstaller: String,
    ): InstallResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (apks.isEmpty()) return@withContext failed(IllegalArgumentException("No APK files selected"))
        if (options.global.value.installer != selectedInstaller) return@withContext failed(IllegalStateException("Selected installer changed"))
        if (selectedInstaller.startsWith("external:")) {
            if (apks.size != 1 || installOptions != de.mm20.launcher2.store.installer.InstallOptions()) {
                return@withContext failed(IllegalStateException("Selected external installer does not support bundles or advanced options"))
            }
            return@withContext installOnIo(apks.single(), packageName, selected = selectedInstaller)
        }
        if (selectedInstaller == "session" && installOptions != de.mm20.launcher2.store.installer.InstallOptions()) {
            return@withContext failed(IllegalStateException("Advanced options require an explicitly selected privileged installer"))
        }
        if (hasPendingSystemInstall(packageName)) return@withContext failed()
        if (freezeManager.hasPendingFrozenUpdate(packageName)) {
            return@withContext InstallResult.Failed(context.getString(de.mm20.launcher2.i18n.R.string.hf_store_installing))
        }
        val baseApk = apks.first()
        val isolate = options.global.value.playUpdateBlockNetwork
        if (isolate) autoFreeze.isolateNetworkForUpdate(packageName)
        val result = try {
            installSplitsOnIo(baseApk, apks, packageName, installOptions, selectedInstaller)
        } catch (error: Exception) {
            if (isolate) autoFreeze.endNetworkIsolation(packageName)
            throw error
        }
        if (isolate && result !is InstallResult.Pending) {
            autoFreeze.endNetworkIsolation(packageName)
        }
        result
    }

    private suspend fun installSplitsOnIo(
        baseApk: File,
        apks: List<File>,
        packageName: String,
        installOptions: de.mm20.launcher2.store.installer.InstallOptions,
        selected: String,
    ): InstallResult {
        val archive = context.packageManager.getPackageArchiveInfo(baseApk.path, 0)
            ?: return failed(IllegalArgumentException("Invalid base APK"))
        if (archive.packageName != packageName) return failed(IllegalArgumentException("APK package does not match the selected app"))
        val archiveCode = if (android.os.Build.VERSION.SDK_INT >= 28) archive.longVersionCode
            else @Suppress("DEPRECATION") archive.versionCode.toLong()
        val installedCode = resolveInstalledVersionCode(context, packageName)
        if (installedCode != null && archiveCode < installedCode && !installOptions.allowDowngrade) {
            return failed(IllegalStateException("Version downgrade not explicitly authorized for this APK"))
        }
        StoreInstallSecurity.scanAndLog(context, baseApk, packageName)
        if (!StoreInstallSecurity.signatureMatchesInstalled(context, baseApk, packageName)) {
            return InstallResult.Failed("APK signer continuity could not be established.", signatureMismatch = true)
        }
        StoreInstallSecurity.backupInstalledApk(context, packageName)

        // Never inherit a global downgrade switch into a per-APK decision.
        val effectiveOptions = installOptions
        if (options.global.value.installer != selected) return failed(IllegalStateException("Selected installer changed"))
        if (selected == "session" && installOptions != de.mm20.launcher2.store.installer.InstallOptions()) {
            return failed(IllegalStateException("Advanced options require an explicitly selected privileged installer"))
        }
        val shizukuReady = selected in setOf("shizuku", "auto") && shizuku.isAvailable()
        val rootReady = (selected == "root" || (selected == "auto" && !shizukuReady)) && root.isAvailable()
        val privileged = StoreInstallPolicy.backends(selected, shizukuReady, rootReady).mapNotNull { id ->
            when (id) {
                "shizuku" -> shizuku
                "root" -> root
                else -> null
            }
        }
        if (StoreInstallPolicy.isPrivilegedSelection(selected) && privileged.isEmpty()) return failed(IllegalStateException("Selected installer is unavailable"))

        for (backend in privileged) {
            if (!backend.isAvailable() || !backend.requestPermission()) return failed(IllegalStateException("Selected privileged installer is not authorized"))
            var result: BackendInstallResult = BackendInstallResult.Failed("Split install did not start")
            var restored = true
            var lease: String? = null
            try {
                if (options.global.value.installer != selected) return failed(IllegalStateException("Selected installer changed"))
                lease = freezeManager.beginFrozenUpdate(
                    packageName,
                    if (backend === shizuku) "Shizuku" else "Root",
                    thawFirst = false,
                )
                result = backend.installSplits(apks, packageName, effectiveOptions)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                result = BackendInstallResult.Failed(error.message ?: "Split install failed", error)
            } finally {
                restored = lease?.let { freezeManager.finishFrozenUpdate(packageName, it) } ?: true
            }
            if (!restored) {
                return InstallResult.Failed(
                    context.getString(de.mm20.launcher2.i18n.R.string.freeze_restore_all) + ": " +
                        context.getString(de.mm20.launcher2.i18n.R.string.pdft_error_title),
                )
            }
            return when (val installed = result) {
                is BackendInstallResult.Success -> {
                    val versionCode = resolveInstalledVersionCode(context, packageName)
                    AppDatabase.getInstance(context).storeItemDao()
                        .updateInstalledVersion(packageName, versionCode)
                    File(context.cacheDir, "apk-backups/$packageName-backup.apk").let { StoreApkCleanup.delete(it) }
                    InstallResult.Success
                }
                is BackendInstallResult.Failed -> {
                    CrashReporter.logException(Exception("${backend::class.simpleName}: ${installed.reason}", installed.cause))
                    failed(installed.cause, installed.reason)
                }
            }
        }

        // The native session is allowed only when it was explicitly selected.
        if (selected != "session") return failed(IllegalStateException("Selected installer cannot install this bundle"))
        var pending = false
        var lease: String? = null
        try {
            val frozen = freezeManager.isFrozen(packageName)
            // beginFrozenUpdate captures and journals the original state before thawing.
            val restorationBackend = if (frozen) freezeBackend(selected)
                ?: return InstallResult.Failed(context.getString(de.mm20.launcher2.i18n.R.string.freeze_no_backend_available))
                else "DeviceOwner"
            if (options.global.value.installer != selected) return failed(IllegalStateException("Selected installer changed"))
            lease = freezeManager.beginFrozenUpdate(packageName, restorationBackend)
            var sessionId: Int? = null
            return when (val result = sessionApi.installSplits(apks, packageName, lease, onCommitted = { sessionId = it })) {
                is BackendInstallResult.Success -> { pending = true; InstallResult.Pending(sessionId = sessionId, freezeToken = lease) }
                is BackendInstallResult.Failed -> failed(result.cause, result.reason)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            CrashReporter.logException(error)
            return failed(error)
        } finally {
            if (!pending) lease?.let { freezeManager.finishFrozenUpdate(packageName, it) }
        }
    }
}
