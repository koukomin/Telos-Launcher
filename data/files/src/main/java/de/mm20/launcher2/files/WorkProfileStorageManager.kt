package de.mm20.launcher2.files

import android.content.Context
import android.os.Build
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ManagedProfile(
    val userHandle: UserHandle,
    val userId: Int,
    val type: ProfileType,
    val isLocked: Boolean,
) {
    enum class ProfileType { Work, DualApps, PrivateSpace }
}

class WorkProfileStorageManager(private val context: Context) {
    private val userManager = context.getSystemService(Context.USER_SERVICE) as UserManager
    private val _profiles = MutableStateFlow<List<ManagedProfile>>(kotlin.collections.emptyList())
    val profiles: StateFlow<List<ManagedProfile>> = _profiles.asStateFlow()

    fun refreshProfiles() {
        val userProfiles = userManager.userProfiles
        val myHandle = android.os.Process.myUserHandle()

        val list = userProfiles.filter { h: UserHandle -> h != myHandle }.map { handle: UserHandle ->
            val userId = handle.hashCode() // Approximation for ID since reflection/hidden API is needed for exact getIdentifier()
            val isLocked = userManager.isQuietModeEnabled(handle) || !userManager.isUserUnlocked(handle)

            val type = when {
                userId == 999 || userId == 95 -> ManagedProfile.ProfileType.DualApps
                Build.VERSION.SDK_INT >= 35 && userManager.isQuietModeEnabled(handle) -> ManagedProfile.ProfileType.PrivateSpace // Heuristic for private space
                else -> ManagedProfile.ProfileType.Work
            }

            ManagedProfile(handle, userId, type, isLocked)
        }
        _profiles.value = list
    }

    fun unlockProfile(handle: UserHandle): Boolean {
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                userManager.requestQuietModeEnabled(false, handle)
                refreshProfiles()
                return true
            } catch (e: SecurityException) {
                Log.e("WorkProfileStorageManager", "Failed to unlock profile", e)
            }
        }
        return false
    }

    init {
        refreshProfiles()
    }
}
