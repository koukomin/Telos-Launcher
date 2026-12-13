package de.mm20.launcher2.data.store.installer

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed interface WorkProfileInstallResult {
    data object Success : WorkProfileInstallResult
    data class Failed(val reason: String) : WorkProfileInstallResult
}

/** Installs only in the requested profile and never replaces shared package code. */
class WorkProfileApkInstaller(private val context: Context) {
    suspend fun install(apk: File, packageName: String, target: UserHandle): WorkProfileInstallResult {
        return try {
            installChecked(apk, packageName, target)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            WorkProfileInstallResult.Failed("Profile or installer is unavailable")
        }
    }

    private suspend fun installChecked(apk: File, packageName: String, target: UserHandle): WorkProfileInstallResult {
        val manager = context.getSystemService(UserManager::class.java)
        val launcher = context.getSystemService(LauncherApps::class.java)
        val validTarget = target != Process.myUserHandle() &&
            runCatching { target in launcher.profiles }.getOrDefault(false) &&
            (Build.VERSION.SDK_INT < 35 || runCatching {
                launcher.getLauncherUserInfo(target)?.userType == UserManager.USER_TYPE_PROFILE_MANAGED
            }.getOrDefault(false))
        if (!validTarget || !manager.isUserUnlocked(target) || manager.isQuietModeEnabled(target)) {
            return WorkProfileInstallResult.Failed("Work profile is unavailable or locked")
        }
        val validApk = withContext(Dispatchers.IO) {
            apk.isFile && apk.length() > 0 &&
                context.packageManager.getPackageArchiveInfo(apk.path, 0)?.packageName == packageName
        }
        if (!validApk) return WorkProfileInstallResult.Failed("Invalid APK")
        val shizuku = ShizukuInstallBackend(context)
        val root = RootInstallBackend()
        val result = when {
            shizuku.isAvailable() -> {
                if (!shizuku.requestPermission()) return WorkProfileInstallResult.Failed("Shizuku permission was not granted")
                shizuku.installForUser(apk, packageName, target.hashCode(), allowDowngrade = false, replaceExisting = false)
            }
            root.requestPermission() -> root.installForUser(apk, packageName, target.hashCode(), allowDowngrade = false, replaceExisting = false)
            else -> return WorkProfileInstallResult.Failed("Authorized Shizuku or root is required")
        }
        return when (result) {
            BackendInstallResult.Success -> WorkProfileInstallResult.Success
            is BackendInstallResult.Failed -> WorkProfileInstallResult.Failed(result.reason.take(1000))
        }
    }
}
