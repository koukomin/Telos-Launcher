package de.mm20.launcher2.ui.system

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data class SystemDashboardRoute(val tab: String = "", val requestId: Long = 0L) : NavKey
