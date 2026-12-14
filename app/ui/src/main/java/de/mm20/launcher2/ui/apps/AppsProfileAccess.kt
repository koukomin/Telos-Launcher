package de.mm20.launcher2.ui.apps

import de.mm20.launcher2.profiles.Profile

internal fun appsProfileLockId(profile: Profile.Type?): String? = when (profile) {
    Profile.Type.Work -> "apps:work"
    Profile.Type.Private -> "apps:private"
    Profile.Type.Clone -> "apps:clone"
    else -> null
}

/** INVARIANT: All-profile views cannot expose a locked profile before authentication. */
internal fun blockedAppsProfiles(lockedTabs: Set<String>, unlockedProfiles: Set<String>): Set<Profile.Type> =
    Profile.Type.entries.filterTo(mutableSetOf()) { type ->
        appsProfileLockId(type)?.let { it in lockedTabs && type.name !in unlockedProfiles } == true
    }
