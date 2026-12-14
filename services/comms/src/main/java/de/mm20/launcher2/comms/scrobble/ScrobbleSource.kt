package de.mm20.launcher2.comms.scrobble

internal enum class ScrobbleSource { Music, YouTube, Radio }

internal fun ScrobbleConfig.enabledFor(source: ScrobbleSource): Boolean = when (source) {
    ScrobbleSource.Music -> musicEnabled
    ScrobbleSource.YouTube -> youtubeEnabled
    ScrobbleSource.Radio -> radioEnabled
}

/** Queue changes do not invalidate decrypted service settings. */
internal fun scrobbleConfigChanged(key: String?): Boolean = key == null ||
    (key != "queue" && key != "queue_generation" && key != "queue_recovery_sequence" && !key.startsWith("queue_unreadable_"))
