package de.mm20.launcher2.appmanagement.cloner

import android.content.pm.LauncherApps
import android.os.UserHandle
import android.os.Process
import android.os.Build
import android.os.UserManager
import android.content.Context

/**
 * Resolves a clone user id to the real [UserHandle] the system reports.
 *
 * INVARIANT: never fabricate a handle by reflection and never fall back to
 * the personal user. The hidden `UserHandle(Int)` constructor is blocked on
 * modern Android, and the old fallback silently launched the personal
 * instance of an app when the user tapped its clone.
 */
internal fun LauncherApps.profileHandleForUserId(userId: Int): UserHandle? {
    if (!CloneLogic.isValidCloneUserId(userId)) return null
    // UserHandle.hashCode() is the user identifier (same contract
    // WorkProfileInstall relies on).
    return profiles.firstOrNull { it.hashCode() == userId && it != Process.myUserHandle() }
}

/** Reject unknown state; a locked or quiet profile cannot be enumerated or launched. */
internal fun LauncherApps.availableCloneHandle(
    context: Context, userId: Int, verifiedLegacyType: Boolean = false,
): UserHandle? = runCatching {
    val profile = profileHandleForUserId(userId) ?: return null
    val manager = context.getSystemService(Context.USER_SERVICE) as? UserManager ?: return null
    if (Build.MANUFACTURER.equals("samsung", ignoreCase = true) &&
        manager.getSerialNumberForUser(profile) == 150L) return null
    if (Build.VERSION.SDK_INT >= 35) {
        if (!CloneLogic.isCloneType(getLauncherUserInfo(profile)?.userType)) return null
    } else if (!verifiedLegacyType) return null
    if ((Build.VERSION.SDK_INT >= 24 && manager.isQuietModeEnabled(profile)) ||
        !manager.isUserUnlocked(profile)) return null
    profile
}.getOrNull()

internal fun Context.profileSerial(profile: UserHandle): Long = runCatching {
    (getSystemService(Context.USER_SERVICE) as UserManager).getSerialNumberForUser(profile)
}.getOrDefault(-1L)
