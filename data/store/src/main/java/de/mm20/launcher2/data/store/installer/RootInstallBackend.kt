package de.mm20.launcher2.data.store.installer

import android.util.Log
import de.mm20.launcher2.ktx.TelosShellEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Installs an APK by shelling out to `pm install` through a root shell. Same mechanism as
 * `RootProvider` in `:services:freeze`: invoking `su` is itself what triggers the device's
 * superuser-grant prompt (Magisk, KernelSU, ...) on first use, so availability and permission are
 * the same check here.
 */
internal class RootInstallBackend(private val ownPackageName: String? = null) : InstallBackend {

    private var hasRoot: Boolean? = null

    override suspend fun isAvailable(): Boolean {
        hasRoot?.let { return it }
        val granted = runAsRoot("id")
        if (granted) hasRoot = true
        return granted
    }

    override suspend fun hasPermission(): Boolean = isAvailable()

    override suspend fun requestPermission(): Boolean = isAvailable()

    override suspend fun install(apk: File, packageName: String, allowDowngrade: Boolean): BackendInstallResult =
        installForUser(apk, packageName, android.os.Process.myUid() / 100000, allowDowngrade, replaceExisting = true)

    override suspend fun installSplits(
        apks: List<File>,
        packageName: String,
        options: de.mm20.launcher2.store.installer.InstallOptions,
    ): BackendInstallResult {
        if (!hasPermission()) {
            return BackendInstallResult.Failed("Root is not available")
        }
        return withContext(Dispatchers.IO) {
            try {
                installPrivilegedSession(
                    apks = apks,
                    userId = android.os.Process.myUid() / 100000,
                    preserveEnabled = true,
                    allowDowngrade = options.allowDowngrade,
                    replaceExisting = options.replaceExisting,
                    grantAllPermissions = options.grantAllPermissions,
                    allUsers = options.allUsers,
                    installerPackageName = options.installerPackageName ?: ownPackageName,
                ) { command, input ->
                    runInstallCommand(input, startRootShell(command))
                }
            } catch (error: Exception) {
                BackendInstallResult.Failed("Root split install failed", error)
            }
        }
    }

    suspend fun installForUser(apk: File, packageName: String, userId: Int, allowDowngrade: Boolean, replaceExisting: Boolean): BackendInstallResult {
        if (!hasPermission()) {
            return BackendInstallResult.Failed("Root is not available")
        }
        return withContext(Dispatchers.IO) {
            try {
                installPrivilegedSession(
                    apk = apk,
                    userId = userId,
                    preserveEnabled = true,
                    allowDowngrade = allowDowngrade,
                    replaceExisting = replaceExisting,
                    installerPackageName = ownPackageName,
                ) { command, input ->
                    runInstallCommand(input, startRootShell(command))
                }
            } catch (error: Exception) {
                BackendInstallResult.Failed("Root install failed", error)
            }
        }
    }

    /** `su -c` does not pass stdin to `pm install-write -`. Keep a shell and write the command first. */
    private fun startRootShell(command: List<String>): Process {
        val process = Runtime.getRuntime().exec("su")
        process.outputStream.write((command.joinToString(" ") + "\n").toByteArray(Charsets.UTF_8))
        process.outputStream.flush()
        return process
    }

    private suspend fun runAsRoot(command: String): Boolean = withContext(Dispatchers.IO) {
        try {
            TelosShellEngine.execRootResult(command, timeoutMs = 30_000L).isSuccess
        } catch (e: Exception) {
            Log.w(TAG, "su command failed: $command", e)
            false
        }
    }

    companion object {
        private const val TAG = "RootInstallBackend"
    }
}
