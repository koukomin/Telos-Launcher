package de.mm20.launcher2.appmanagement.cloner

import android.content.Context
import android.content.pm.LauncherApps
import android.os.Process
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
            val myUser = Process.myUserHandle()
            val clones = mutableListOf<CloneInstance>()

            for (profile in launcherApps.profiles) {
                if (profile == myUser) continue
                val userId = profile.hashCode()
                if (!CloneLogic.isValidCloneUserId(userId)) continue
                if (launcherApps.availableCloneHandle(context, userId) == null) continue
                val serial = context.profileSerial(profile)
                if (serial < 0) continue
                val apps = runCatching { launcherApps.getActivityList(null, profile) }
                    .getOrDefault(emptyList())
                for (app in apps) {
                    clones.add(
                        CloneInstance(
                            packageName = app.applicationInfo.packageName,
                            userId = userId,
                            label = app.label,
                            engineName = engineName,
                            userSerial = serial
                        )
                    )
                }
            }
            clones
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
        val profile = launcherApps.availableCloneHandle(context, userId) ?: return
        val component = runCatching {
            launcherApps.getActivityList(packageName, profile).firstOrNull()?.componentName
        }.getOrNull() ?: return
        launcherApps.startMainActivity(component, profile, null, null)
    }
}
