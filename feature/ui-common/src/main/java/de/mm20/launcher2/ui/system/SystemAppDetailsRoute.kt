package de.mm20.launcher2.ui.system

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data class SystemAppDetailsRoute(val packageName: String) : NavKey
