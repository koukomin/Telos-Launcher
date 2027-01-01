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
     * AOSP `cmd user list -v` provides type and parent, unlike `pm list users`.
     * Null means unsupported or malformed output, not "no profiles". Require an
     * exact name and type for the app-owned profile; never reuse an old managed
     * profile created by older versions of Telos.
     */
    fun ownedCloneIds(output: String, currentUserId: Int): List<Int>? {
        val lines = output.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        val count = Regex("""(\d+) users:""").matchEntire(lines.firstOrNull() ?: return null)
            ?.groupValues?.get(1)?.toIntOrNull() ?: return null
        if (count != lines.size - 1) return null
        val row = Regex("""\d+: id=(\d+), name=(.*), type=([\w.]+), flags=([\w|]+)((?: \([^\r\n()]*\))*)""")
        val ids = mutableSetOf<Int>()
        val clones = mutableListOf<Int>()
        for (line in lines.drop(1)) {
            val match = row.matchEntire(line) ?: return null
            val id = match.groupValues[1].toIntOrNull() ?: return null
            if (!ids.add(id)) return null
            val name = match.groupValues[2]
            val type = match.groupValues[3]
            val flags = match.groupValues[4].split('|')
            val status = match.groupValues[5]
            if (name != CLONE_PROFILE_NAME || !status.contains(" (parentId=$currentUserId)")) continue
            // Do not create a replacement if a same-named profile for this
            // parent is managed, quiet, disabled, or otherwise unavailable.
            if (!isValidCloneUserId(id) || id == currentUserId || !isCloneType(type) ||
                "PROFILE" !in flags || "DISABLED" in flags || "QUIET_MODE" in flags ||
                listOf(" (partial)", " (pre-created)", " (profile-owner)", " (device-owner)").any(status::contains)
            ) return null
            clones.add(id)
        }
        return clones.takeIf { currentUserId in ids }
    }

    fun isCloneType(type: String?): Boolean =
        type == "android.os.usertype.profile.CLONE" || type == "profile.CLONE"

    fun sameProfileSerial(expected: Long?, actual: Long): Boolean =
        expected != null && expected >= 0 && expected == actual

    fun installSucceeded(stdout: String, packageName: String, userId: Int): Boolean =
        stdout.trim() == "Package $packageName installed for user: $userId"

    fun uninstallSucceeded(stdout: String): Boolean = stdout.trim() == "Success"

    /** Parses the `Success: created user id N` line of `pm create-user`. */
    fun parseCreatedUserId(output: String): Int? =
        Regex("""Success: created user id (\d+)""").matchEntire(output.trim())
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
