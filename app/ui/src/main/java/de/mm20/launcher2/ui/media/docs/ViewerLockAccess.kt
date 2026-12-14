package de.mm20.launcher2.ui.media.docs

/** Authentication is scoped to the current composition and is never saved to disk. */
internal data class ViewerUnlocks(
    val app: Boolean = false,
    val tabs: Set<String> = emptySet(),
) {
    fun authorize(tabId: String) = copy(app = true, tabs = tabs + tabId)
}

internal fun viewerNeedsUnlock(
    lockedApps: Set<String>,
    lockedTabs: Set<String>,
    tabId: String,
    unlocks: ViewerUnlocks,
): Boolean = ("view" in lockedApps && !unlocks.app) ||
    (tabId in lockedTabs && tabId !in unlocks.tabs)
