package de.mm20.launcher2.data.store.installer

import android.content.pm.PackageManager
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File
import kotlin.coroutines.resume

/** Uses Android install sessions through the authorized Shizuku process. */
internal class ShizukuInstallBackend(private val context: android.content.Context) : InstallBackend {

    companion object {
        private const val REQUEST_CODE = 9317
        private const val TAG = "ShizukuInstallBackend"
    }

    override suspend fun isAvailable(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (e: Throwable) {
            false
        }
    }

    override suspend fun hasPermission(): Boolean {
        if (!isAvailable()) return false
        return try {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (e: Throwable) {
            false
        }
    }

    override suspend fun requestPermission(): Boolean {
        if (!isAvailable()) return false
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true

        return kotlinx.coroutines.withTimeoutOrNull(60_000) {
            withContext(Dispatchers.Main.immediate) { awaitPermission() }
        } ?: false
    }

    private suspend fun awaitPermission(): Boolean = suspendCancellableCoroutine { cont ->
            val listener = object : Shizuku.OnRequestPermissionResultListener {
                override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                    if (requestCode != REQUEST_CODE) return
                    Shizuku.removeRequestPermissionResultListener(this)
                    if (cont.isActive) {
                        cont.resume(grantResult == PackageManager.PERMISSION_GRANTED)
                    }
                }
            }
            Shizuku.addRequestPermissionResultListener(listener)
            cont.invokeOnCancellation {
                Shizuku.removeRequestPermissionResultListener(listener)
            }
            try {
                Shizuku.requestPermission(REQUEST_CODE)
            } catch (e: RuntimeException) {
                Shizuku.removeRequestPermissionResultListener(listener)
                Log.w(TAG, "Could not request Shizuku permission", e)
                if (cont.isActive) cont.resume(false)
            }
        }

    override suspend fun install(apk: File, packageName: String, allowDowngrade: Boolean): BackendInstallResult =
        installForUser(apk, packageName, android.os.Process.myUid() / 100000, allowDowngrade, replaceExisting = true)

    override suspend fun installSplits(
        apks: List<File>,
        packageName: String,
        options: de.mm20.launcher2.store.installer.InstallOptions,
    ): BackendInstallResult = withContext(Dispatchers.IO) {
        if (!hasPermission()) {
            return@withContext BackendInstallResult.Failed("Shizuku is not authorized")
        }
        try {
            de.mm20.launcher2.ktx.ShizukuProcesses.init(context.applicationContext)
            installPrivilegedSession(
                apks = apks,
                userId = android.os.Process.myUid() / 100000,
                preserveEnabled = true,
                allowDowngrade = options.allowDowngrade,
                replaceExisting = options.replaceExisting,
                grantAllPermissions = options.grantAllPermissions,
                allUsers = options.allUsers,
                installerPackageName = options.installerPackageName ?: context.packageName,
            ) { command, input ->
                runInstallCommand(input, de.mm20.launcher2.ktx.ShizukuProcesses.start(command.toTypedArray()))
            }
        } catch (e: Exception) {
            Log.w(TAG, "Shizuku split install failed for $packageName", e)
            BackendInstallResult.Failed("Shizuku install failed: ${e.message}", e)
        }
    }

    suspend fun installForUser(apk: File, packageName: String, userId: Int, allowDowngrade: Boolean, replaceExisting: Boolean): BackendInstallResult =
        withContext(Dispatchers.IO) {
            if (!hasPermission()) {
                return@withContext BackendInstallResult.Failed("Shizuku is not authorized")
            }
            try {
                de.mm20.launcher2.ktx.ShizukuProcesses.init(context.applicationContext)

                installPrivilegedSession(
                    apk = apk,
                    userId = userId,
                    preserveEnabled = true,
                    allowDowngrade = allowDowngrade,
                    replaceExisting = replaceExisting,
                    grantAllPermissions = false,
                    allUsers = false,
                    installerPackageName = context.packageName,
                ) { command, input ->
                    runInstallCommand(input, de.mm20.launcher2.ktx.ShizukuProcesses.start(command.toTypedArray()))
                }
            } catch (e: Exception) {
                Log.w(TAG, "Shizuku install failed for $packageName", e)
                BackendInstallResult.Failed("Shizuku install failed: ${e.message}", e)
            }
        }
}
