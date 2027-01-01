package de.mm20.launcher2.data.store.installer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log
import de.mm20.launcher2.ktx.isAtLeastApiLevel
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Installs an APK through the standard, unprivileged [PackageInstaller] session API. This always
 * shows the system's install confirmation UI (there is no way around that without Shizuku/root,
 * see [ShizukuInstallBackend]/[RootInstallBackend]) - it's the universal fallback that works on
 * every device regardless of privilege source.
 */
internal class SessionApiInstallBackend(private val context: Context) : InstallBackend {

    override suspend fun isAvailable(): Boolean = true
    override suspend fun hasPermission(): Boolean = true
    override suspend fun requestPermission(): Boolean = true

    override suspend fun install(apk: File, packageName: String, allowDowngrade: Boolean): BackendInstallResult = install(apk, packageName, null)

    override suspend fun installSplits(
        apks: List<File>,
        packageName: String,
        options: de.mm20.launcher2.store.installer.InstallOptions,
    ): BackendInstallResult = installSplits(apks, packageName, freezeToken = null)

    suspend fun installSplits(
        apks: List<File>,
        packageName: String,
        freezeToken: String?,
        onCommitted: (Int) -> Unit = {},
    ): BackendInstallResult {
        if (apks.isEmpty()) return BackendInstallResult.Failed("No APK files provided")
        val packageInstaller = context.packageManager.packageInstaller
        val totalSize = apks.sumOf { it.length() }
        val sessionId = try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(packageName)
                if (totalSize > 0L) setSize(totalSize)
                if (Build.VERSION.SDK_INT >= 34) setApplicationEnabledSettingPersistent()
                val owner = context.getSystemService(android.app.admin.DevicePolicyManager::class.java)
                    ?.isDeviceOwnerApp(context.packageName) == true
                if (owner && isAtLeastApiLevel(Build.VERSION_CODES.S))
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                if (isAtLeastApiLevel(Build.VERSION_CODES.O)) {
                    setInstallReason(android.content.pm.PackageManager.INSTALL_REASON_USER)
                }
            }
            packageInstaller.createSession(params)
        } catch (e: Exception) {
            return BackendInstallResult.Failed("Could not create split install session: ${e.message}", e)
        }

        return try {
            val session = packageInstaller.openSession(sessionId)
            session.use { s ->
                apks.forEachIndexed { index, apkFile ->
                    val entryName = if (index == 0) "base.apk" else "split_${index}_${apkFile.nameWithoutExtension.take(32)}.apk"
                    FileInputStream(apkFile).use { input ->
                        val out: OutputStream = s.openWrite(entryName, 0, apkFile.length())
                        out.use { output ->
                            input.copyTo(output)
                            s.fsync(output)
                        }
                    }
                }
                commitSession(s, sessionId, packageName, freezeToken).also {
                    if (it is BackendInstallResult.Success) onCommitted(sessionId)
                    if (it is BackendInstallResult.Failed) {
                        runCatching { packageInstaller.abandonSession(sessionId) }
                    }
                }
            }
        } catch (e: Exception) {
            runCatching { packageInstaller.abandonSession(sessionId) }
            Log.w(TAG, "Split session install failed for $packageName", e)
            BackendInstallResult.Failed("Split install session failed: ${e.message}", e)
        }
    }

    suspend fun install(apk: File, packageName: String, freezeToken: String?, silentOnly: Boolean = false, onCommitted: (Int) -> Unit = {}): BackendInstallResult {
        return try {
            FileInputStream(apk).use { install(it, packageName, apk.length(), freezeToken, silentOnly, onCommitted) }
        } catch (e: Exception) {
            Log.w(TAG, "Session install failed for $packageName", e)
            BackendInstallResult.Failed("Could not read APK file: ${e.message}", e)
        }
    }

    /**
     * Installs from an already-open [InputStream] (e.g. a download that was streamed straight
     * into the installer session rather than written to a file first). [sizeBytes], if known,
     * lets [PackageInstaller.Session] preallocate instead of growing the backing file on demand.
     */
    suspend fun install(
        apkStream: InputStream,
        packageName: String,
        sizeBytes: Long = -1,
        freezeToken: String? = null,
        silentOnly: Boolean = false,
        onCommitted: (Int) -> Unit = {},
    ): BackendInstallResult {
        if (silentOnly && context.getSystemService(android.app.admin.DevicePolicyManager::class.java)
                ?.isDeviceOwnerApp(context.packageName) != true) {
            return BackendInstallResult.Failed("Device owner is no longer available")
        }
        val packageInstaller = context.packageManager.packageInstaller
        val sessionId = try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(packageName)
                if (Build.VERSION.SDK_INT >= 34) setApplicationEnabledSettingPersistent()
                val owner = context.getSystemService(android.app.admin.DevicePolicyManager::class.java)
                    ?.isDeviceOwnerApp(context.packageName) == true
                if (owner && isAtLeastApiLevel(Build.VERSION_CODES.S))
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                if (isAtLeastApiLevel(Build.VERSION_CODES.O)) {
                    setInstallReason(android.content.pm.PackageManager.INSTALL_REASON_USER)
                }
            }
            packageInstaller.createSession(params)
        } catch (e: Exception) {
            return BackendInstallResult.Failed("Could not create install session: ${e.message}", e)
        }

        return try {
            val session = packageInstaller.openSession(sessionId)
            session.use { s ->
                writeApkIntoSession(s, apkStream, sizeBytes)
                commitSession(s, sessionId, packageName, freezeToken, silentOnly).also {
                    if (it is BackendInstallResult.Success) onCommitted(sessionId)
                    // a failed commit leaves the session (and its copy of the APK) behind otherwise
                    if (it is BackendInstallResult.Failed) {
                        runCatching { packageInstaller.abandonSession(sessionId) }
                    }
                }
            }
        } catch (e: Exception) {
            runCatching { packageInstaller.abandonSession(sessionId) }
            Log.w(TAG, "Session install failed for $packageName", e)
            BackendInstallResult.Failed("Install session failed: ${e.message}", e)
        }
    }

    private fun writeApkIntoSession(
        session: PackageInstaller.Session,
        apkStream: InputStream,
        sizeBytes: Long,
    ) {
        val out: OutputStream = session.openWrite("telos_store_$sessionWriteName", 0, sizeBytes)
        out.use { output ->
            apkStream.copyTo(output)
            session.fsync(output)
        }
    }

    /**
     * Commits the session and returns as soon as the commit call itself succeeds - this does
     * NOT wait for the actual install to finish. [PackageInstaller.Session.commit] is
     * fire-and-forget; the system reports the real outcome later via [InstallResultReceiver],
     * a manifest-registered receiver that writes the result straight to Room rather than
     * resolving some particular caller's suspended coroutine. That decouples the result from
     * whichever screen/process happened to start the install - it's still correct even if the
     * app was killed while the user was looking at the system's install confirmation UI.
     */
    private fun commitSession(
        session: PackageInstaller.Session,
        sessionId: Int,
        packageName: String,
        freezeToken: String?,
        silentOnly: Boolean = false,
    ): BackendInstallResult {
        val flags = if (isAtLeastApiLevel(Build.VERSION_CODES.S)) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val intent = Intent(context, InstallResultReceiver::class.java).apply {
            action = InstallResultReceiver.ACTION_INSTALL_STATUS
            putExtra(InstallResultReceiver.EXTRA_PACKAGE_NAME, packageName)
            putExtra(InstallResultReceiver.EXTRA_SILENT_ONLY, silentOnly)
            putExtra(InstallResultReceiver.EXTRA_SESSION_ID, sessionId)
            if (freezeToken != null) putExtra(InstallResultReceiver.EXTRA_FREEZE_TOKEN, freezeToken)
        }
        val pendingIntent = PendingIntent.getBroadcast(context, sessionId, intent, flags)
        return try {
            session.commit(pendingIntent.intentSender)
            BackendInstallResult.Success
        } catch (e: Exception) {
            BackendInstallResult.Failed("Could not commit install session: ${e.message}", e)
        }
    }

    // Monotonic per-call name suffix so concurrent installs don't collide on the same session
    // write name; the session itself already scopes writes, this is just defensive.
    private val sessionWriteName: String
        get() = System.nanoTime().toString()

    companion object {
        private const val TAG = "SessionApiInstallBackend"
    }
}
