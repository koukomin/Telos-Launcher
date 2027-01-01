package de.mm20.launcher2.appmanagement.cloner

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Read-only listing of OEM dual-app profiles. This engine cannot create or
 * remove clones; it must not claim work/private profiles as clones, because
 * the UI offers launch/remove actions on every row it returns.
 */
class OemCloneEngine : CloneEngine {
    override val engineName = "OEM Dual App"

    override val isAvailable: Boolean = true

    override suspend fun getClonedInstances(context: Context): List<CloneInstance> =
        withContext(Dispatchers.IO) {
            val launcherApps =
                context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps
                    ?: return@withContext emptyList()
            val userManager =
                context.getSystemService(Context.USER_SERVICE) as? UserManager
            val myUser = Process.myUserHandle()
            val clones = mutableListOf<CloneInstance>()

            for (profile in launcherApps.profiles) {
                if (profile == myUser) continue
                val userId = profile.hashCode()
                if (!CloneLogic.isValidCloneUserId(userId)) continue
                if (!isCloneLikeProfile(launcherApps, userManager, profile)) continue
                // A locked/quiet profile must not leak its app list here and
                // getActivityList may throw for it on some OEMs.
                if (userManager != null && !isProfileUnlocked(userManager, profile)) continue
                val apps = runCatching { launcherApps.getActivityList(null, profile) }
                    .getOrDefault(emptyList())
                for (app in apps) {
                    clones.add(
                        CloneInstance(
                            packageName = app.applicationInfo.packageName,
                            userId = userId,
                            label = app.label,
                            engineName = engineName
                        )
                    )
                }
            }
            clones
        }

    private fun isCloneLikeProfile(
        launcherApps: LauncherApps,
        userManager: UserManager?,
        profile: UserHandle,
    ): Boolean {
        // Mirror ProfileManager: Samsung Secure Folder (serial 150) is a
        // private space, never a dual-app clone.
        if (Build.MANUFACTURER.equals("samsung", ignoreCase = true) &&
            userManager?.getSerialNumberForUser(profile) == 150L
        ) {
            return false
        }
        if (Build.VERSION.SDK_INT >= 35) {
            val userType = runCatching {
                launcherApps.getLauncherUserInfo(profile)?.userType
            }.getOrNull()
            if (userType == UserManager.USER_TYPE_PROFILE_MANAGED ||
                userType == UserManager.USER_TYPE_PROFILE_PRIVATE
            ) {
                return false
            }
        }
        return true
    }

    private fun isProfileUnlocked(userManager: UserManager, profile: UserHandle): Boolean {
        val quiet = Build.VERSION.SDK_INT >= 24 &&
            runCatching { userManager.isQuietModeEnabled(profile) }.getOrDefault(false)
        val unlocked = runCatching { userManager.isUserUnlocked(profile) }.getOrDefault(false)
        return unlocked && !quiet
    }

    override suspend fun createClone(context: Context, packageName: String): Boolean {
        // OEM clone engine cannot create clones.
        return false
    }

    override suspend fun removeClone(context: Context, packageName: String, userId: Int): Boolean {
        // OEM clone engine cannot remove clones programmatically.
        return false
    }

    override fun launchClone(context: Context, packageName: String, userId: Int) {
        val launcherApps =
            context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps ?: return
        // No handle, no launch: never fall back to the personal instance.
        val profile = launcherApps.profileHandleForUserId(userId) ?: return
        val component = runCatching {
            launcherApps.getActivityList(packageName, profile).firstOrNull()?.componentName
        }.getOrNull() ?: return
        launcherApps.startMainActivity(component, profile, null, null)
    }
}
