package de.mm20.launcher2.ui.settings.advanced

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Compatibility key for a previously saved Navigation3 settings back stack.
 * The old screen no longer exists; SettingsActivity resolves this key directly
 * to SystemDashboardScreen. Keep the serialized fully-qualified name stable.
 */
@Serializable
data object AdvancedSettingsRoute : NavKey
