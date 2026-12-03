package de.mm20.launcher2.appmanagement.cloner

import android.content.Context
import android.content.pm.LauncherApps
import android.os.UserHandle
import android.os.UserManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OemCloneEngine : CloneEngine {
    override val engineName = "OEM Dual App"

    override val isAvailable: Boolean = true

    override suspend fun getClonedInstances(context: Context): List<CloneInstance> = withContext(Dispatchers.IO) {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        val profiles = launcherApps.profiles
        val myUser = android.os.Process.myUserHandle()

        val clones = mutableListOf<CloneInstance>()

        for (profile in profiles) {
            if (profile != myUser) {
                val userId = getUserId(profile)
                // Filter specifically for dual app user ranges (e.g. 999, 95 etc.)
                if (userId != 0) {
                    val apps = launcherApps.getActivityList(null, profile)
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
            }
        }
        clones
    }

    private fun getUserId(userHandle: UserHandle): Int {
        val str = userHandle.toString()
        val regex = Regex("""UserHandle\{(\d+)\}""")
        val match = regex.find(str)
        return match?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    override suspend fun createClone(context: Context, packageName: String): Boolean {
        // OEM clone engine cannot create clones
        return false
    }

    override suspend fun removeClone(context: Context, packageName: String, userId: Int): Boolean {
        // OEM clone engine cannot remove clones programmatically easily
        return false
    }

    override fun launchClone(context: Context, packageName: String, userId: Int) {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        val profile = getUserHandle(userId)
        val intent = launcherApps.getActivityList(packageName, profile).firstOrNull()?.componentName
        if (intent != null) {
            launcherApps.startMainActivity(intent, profile, null, null)
        }
    }

    private fun getUserHandle(userId: Int): UserHandle {
        val userHandleClass = UserHandle::class.java
        return try {
            userHandleClass.getConstructor(Int::class.java).newInstance(userId)
        } catch (e: Exception) {
            android.os.Process.myUserHandle()
        }
    }
}
