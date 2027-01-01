package de.mm20.launcher2.appmanagement.cloner

/**
 * Pure, Android-free clone-profile logic so the parsing and isolation rules
 * can be unit-tested on the JVM.
 */
internal object CloneLogic {

    /** Exact profile name created by [ShizukuCloneEngine]; never a substring match. */
    const val CLONE_PROFILE_NAME = "LauncherClone"

    // INVARIANT: a clone target is never the personal/primary user (0) and
    // never a negative sentinel. Launching or removing user 0 by accident
    // would break the isolation the user asked for.
    fun isValidCloneUserId(userId: Int): Boolean = userId > 0

    fun isValidPackageName(packageName: String): Boolean =
        packageName.matches(Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$"))

    /**
     * Parses `pm list users` output. Lines look like:
     * `UserInfo{10:LauncherClone:1010} running`
     * Only an exact [CLONE_PROFILE_NAME] match counts, so a profile named
     * e.g. `LauncherCloneEvil` or a work profile is never treated as a clone.
     */
    fun parseCloneUserIds(pmListUsersOutput: String): List<Int> {
        val linePattern = Regex("""UserInfo\{(\d+):([^:}]*):""")
        return pmListUsersOutput.lineSequence()
            .mapNotNull { line -> linePattern.find(line) }
            .filter { match -> match.groupValues[2] == CLONE_PROFILE_NAME }
            .mapNotNull { match -> match.groupValues[1].toIntOrNull() }
            .filter { isValidCloneUserId(it) }
            .distinct()
            .toList()
    }

    /** Parses the `Success: created user id N` line of `pm create-user`. */
    fun parseCreatedUserId(output: String): Int? =
        Regex("""Success: created user id (\d+)""").find(output)
            ?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { isValidCloneUserId(it) }

    /**
     * The same (package, user) pair can be reported by more than one engine
     * (e.g. an OEM profile list and the Shizuku clone profile). Keep the
     * first occurrence; callers order engines so the removable/manageable
     * engine wins. Duplicate rows also crash the Compose list, which keys
     * rows by package + user id.
     */
    fun dedupe(instances: List<CloneInstance>): List<CloneInstance> =
        instances.distinctBy { it.packageName to it.userId }
}
