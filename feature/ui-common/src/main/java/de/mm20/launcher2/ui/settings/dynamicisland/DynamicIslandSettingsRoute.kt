package de.mm20.launcher2.ui.settings.dynamicisland

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Route contract in :feature:ui-common so feature modules can navigate here without depending on :app:ui; the screen stays in the shell. */
@Serializable
data object DynamicIslandSettingsRoute : NavKey
