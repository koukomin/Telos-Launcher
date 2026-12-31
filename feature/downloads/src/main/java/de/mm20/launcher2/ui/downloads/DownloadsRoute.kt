package de.mm20.launcher2.ui.downloads

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** A handoff's [requestId] distinguishes successive requests containing the same [initialUrls]. */
@Serializable
data class DownloadsRoute(
    val initialUrls: List<String> = emptyList(),
    val requestId: Long = 0L,
) : NavKey

@Serializable
data object DownloadsSettingsRoute : NavKey
