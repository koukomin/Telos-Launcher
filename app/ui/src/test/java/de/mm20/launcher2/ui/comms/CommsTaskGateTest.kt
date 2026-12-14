package de.mm20.launcher2.ui.comms

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CommsTaskGateTest {
    @Test
    fun `phone and messages share the task lock`() {
        assertTrue(isCommsTaskRoot(CommsDashboardRoute(initialTab = "recents")))
        assertTrue(isCommsTaskRoot(CommsDashboardRoute(initialTab = "messages")))
    }

    @Test
    fun `other roots do not inherit the phone task lock`() {
        assertFalse(isCommsTaskRoot(null))
        assertFalse(isCommsTaskRoot(ContactDetailsRoute(contactId = 1L)))
    }
}
