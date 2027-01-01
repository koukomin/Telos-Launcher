package de.mm20.launcher2.data.store.installer

/** Which explicitly selected privileged backend is available; never falls back to native sessions. */
object StoreInstallPolicy {
    fun backends(selected: String, shizukuReady: Boolean, rootReady: Boolean): List<String> {
        return when (selected) {
            "shizuku" -> listOfNotNull("shizuku".takeIf { shizukuReady })
            "root" -> listOfNotNull("root".takeIf { rootReady })
            // Only an explicit "auto" choice may silently use privilege. "session" means the
            // system confirmation UI and "external:<pkg>" means that installer; neither may be
            // bypassed just because Shizuku/root happens to be available.
            "auto" -> buildList {
                if (shizukuReady) add("shizuku")
                if (rootReady) add("root")
            }
            else -> emptyList()
        }
    }

    fun isPrivilegedSelection(selected: String): Boolean = selected in setOf("shizuku", "root", "auto")

    /** Root can show a superuser prompt; the session backend always requires user action. */
    @Suppress("UNUSED_PARAMETER")
    fun canInstallSilentlyInBackground(selected: String, shizukuReady: Boolean, deviceOwner: Boolean): Boolean =
        (selected == "shizuku" || selected == "auto") && shizukuReady

    @Suppress("UNUSED_PARAMETER")
    fun canInstallSilently(
        selected: String,
        shizukuReady: Boolean,
        rootReady: Boolean,
        deviceOwner: Boolean,
    ): Boolean = backends(selected, shizukuReady, rootReady).isNotEmpty()
}
