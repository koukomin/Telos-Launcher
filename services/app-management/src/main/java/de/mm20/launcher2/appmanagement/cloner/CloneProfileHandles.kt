package de.mm20.launcher2.appmanagement.cloner

import android.content.pm.LauncherApps
import android.os.UserHandle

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
    return profiles.firstOrNull { it.hashCode() == userId }
}
