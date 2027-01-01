package de.mm20.launcher2.ui.settings.calendarsearch

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data class CalendarProviderSettingsRoute(val providerId: String) : NavKey
