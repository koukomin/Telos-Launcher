package de.mm20.launcher2.appmanagement.cloner

import android.content.Context
import android.content.pm.LauncherApps
import android.os.UserHandle

interface CloneEngine {
    val engineName: String
    val isAvailable: Boolean

    suspend fun getClonedInstances(context: Context): List<CloneInstance>

    suspend fun createClone(context: Context, packageName: String): Boolean

    suspend fun removeClone(context: Context, packageName: String, userId: Int): Boolean

    fun launchClone(context: Context, packageName: String, userId: Int)
}

internal fun launchProfileClone(context: Context, packageName: String, userId: Int) {
    val launcherApps = context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
    val profile = cloneProfileHandle(userId)
    val intent = launcherApps.getActivityList(packageName, profile).firstOrNull()?.componentName
    if (intent != null) {
        launcherApps.startMainActivity(intent, profile, null, null)
    }
}

internal fun cloneProfileHandle(userId: Int): UserHandle {
    val userHandleClass = UserHandle::class.java
    return try {
        userHandleClass.getConstructor(Int::class.java).newInstance(userId)
    } catch (e: Exception) {
        android.os.Process.myUserHandle()
    }
}
