package de.mm20.launcher2.data.store.installer

/** Which privileged backends to try before the unprivileged session installer. */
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

    fun canInstallSilently(
        selected: String,
        shizukuReady: Boolean,
        rootReady: Boolean,
        deviceOwner: Boolean,
    ): Boolean = backends(selected, shizukuReady, rootReady).isNotEmpty() ||
        (selected == "session" && deviceOwner)
}
