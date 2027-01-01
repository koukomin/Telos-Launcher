package de.mm20.launcher2.ui.settings.calendarsearch

/** The saved provider choice is independent of permission/setup availability. */
internal fun canEditCalendarProvider(
    providerId: String,
    calendarPermission: Boolean?,
    tasksPermission: Boolean?,
    tasksInstalled: Boolean?,
    pluginReady: Boolean,
): Boolean = when (providerId) {
    "local" -> calendarPermission == true
    "tasks.org" -> tasksInstalled == true && tasksPermission == true
    else -> providerId.isNotBlank() && pluginReady
}
