package de.mm20.launcher2.ui.aether

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

// INVARIANT: saved navigation from older versions must remain deserializable after removal.
@Serializable
data class AetherDashboardRoute(
    val sharedText: String? = null,
    val sharedMediaUri: String? = null,
) : NavKey
