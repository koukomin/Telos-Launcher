package de.mm20.launcher2.appmanagement.cloner

import android.content.Context
import android.os.UserHandle
import android.content.pm.LauncherApps
import de.mm20.launcher2.ktx.TelosShellEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ShizukuCloneEngine : CloneEngine {
    override val engineName = "Shizuku Engine"

    override val isAvailable: Boolean = true

    override suspend fun getClonedInstances(context: Context): List<CloneInstance> = withContext(Dispatchers.IO) {
        val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        val clones = mutableListOf<CloneInstance>()

        val result = TelosShellEngine.execResult("pm list users")
        if (result.isSuccess) {
            val cloneUserIds = mutableListOf<Int>()
            val lines = result.stdout.lines()
            for (line in lines) {
                if (line.contains("LauncherClone")) {
                    val idStr = line.substringAfter("{").substringBefore(":")
                    val id = idStr.toIntOrNull()
                    if (id != null) {
                        cloneUserIds.add(id)
                    }
                }
            }

            for (userId in cloneUserIds) {
                val profile = getUserHandle(userId)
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
        clones
    }

    override suspend fun createClone(context: Context, packageName: String): Boolean = withContext(Dispatchers.IO) {
        val listResult = TelosShellEngine.execResult("pm list users")
        var cloneUserId = -1
        if (listResult.isSuccess) {
            val lines = listResult.stdout.lines()
            for (line in lines) {
                if (line.contains("LauncherClone")) {
                    cloneUserId = line.substringAfter("{").substringBefore(":").toIntOrNull() ?: -1
                    break
                }
            }
        }

        if (cloneUserId == -1) {
            val createCmd = "pm create-user --profileOf 0 --user-type android.os.usertype.profile.CLONE \"LauncherClone\" || pm create-user --profileOf 0 --managed \"LauncherClone\""
            val createResult = TelosShellEngine.execResult(createCmd)
            if (!createResult.isSuccess) return@withContext false

            val match = Regex("""Success: created user id (\d+)""").find(createResult.stdout)
            cloneUserId = match?.groupValues?.get(1)?.toIntOrNull() ?: -1
        }

        if (cloneUserId == -1) return@withContext false

        TelosShellEngine.execResult("am start-user $cloneUserId")

        val installResult = TelosShellEngine.execResult("pm install-existing --user $cloneUserId $packageName")
        installResult.isSuccess && installResult.stdout.contains("installed", ignoreCase = true)
    }

    override suspend fun removeClone(context: Context, packageName: String, userId: Int): Boolean = withContext(Dispatchers.IO) {
        val result = TelosShellEngine.execResult("pm uninstall --user $userId $packageName")
        result.isSuccess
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
