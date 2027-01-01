package de.mm20.launcher2.ui.settings.calendarsearch

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarProviderAccessTest {
    @Test
    fun localPermissionMustBeGranted() {
        assertFalse(canEditCalendarProvider("local", null, true, true, true))
        assertFalse(canEditCalendarProvider("local", false, true, true, true))
        assertTrue(canEditCalendarProvider("local", true, false, false, false))
    }

    @Test
    fun tasksRequiresInstalledProviderAndPermission() {
        assertFalse(canEditCalendarProvider("tasks.org", true, true, null, true))
        assertFalse(canEditCalendarProvider("tasks.org", true, true, false, true))
        assertFalse(canEditCalendarProvider("tasks.org", true, null, true, true))
        assertFalse(canEditCalendarProvider("tasks.org", true, false, true, true))
        assertTrue(canEditCalendarProvider("tasks.org", false, true, true, false))
    }

    @Test
    fun pluginUsesOwnReadyStateNotNativePermissions() {
        assertFalse(canEditCalendarProvider("calendar.plugin", true, true, true, false))
        assertTrue(canEditCalendarProvider("calendar.plugin", false, false, false, true))
        assertFalse(canEditCalendarProvider("", true, true, true, true))
    }
}
