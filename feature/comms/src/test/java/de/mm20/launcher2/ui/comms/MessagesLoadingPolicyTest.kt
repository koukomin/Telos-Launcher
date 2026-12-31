package de.mm20.launcher2.ui.comms

import org.junit.Assert.*
import org.junit.Test

class MessagesLoadingPolicyTest {
    @Test fun replacedSearchStaysPendingWhenOldSearchCompletes() {
        val old = Any()
        val current = Any()
        assertTrue(messageSearchPending("hello", true, current, old))
        assertFalse(messageSearchResultsCurrent(current, old))
        assertTrue(messageSearchResultsCurrent(current, current))
        assertFalse(messageSearchPending("hello", true, current, current))
    }

    @Test fun noSearchProgressWithoutQueryOrInbox() {
        val token = Any()
        assertFalse(messageSearchPending("  ", true, token, null))
        assertFalse(messageSearchPending("hello", false, token, null))
    }
}
