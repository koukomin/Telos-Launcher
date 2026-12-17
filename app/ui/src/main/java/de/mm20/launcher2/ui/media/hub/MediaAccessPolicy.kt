package de.mm20.launcher2.ui.media.hub

/** INVARIANT: Shared surfaces must not reveal a protected source while lock settings are loading. */
internal fun canUseMediaSource(
    enabled: Boolean?,
    lockedTabs: Set<String>?,
    lockedApps: Set<String>?,
    tabId: String,
    appId: String,
): Boolean {
    if (enabled == null || lockedTabs == null || lockedApps == null) return false
    return !enabled || (tabId !in lockedTabs &&
        lockedApps.none { it == appId || it.startsWith("$appId://") })
}
