package de.mm20.launcher2.ui.contacts

import org.junit.Assert.*
import org.junit.Test

class ContactLabelMembershipTest {
    @Test fun removalRequiresEveryMembershipToBeWritableInTheSelectedAccount() {
        val rows = listOf(LabelMembership(1, 10, false), LabelMembership(2, 11, false))
        assertTrue(canRemoveMemberships(rows, setOf(10, 11)))
        assertFalse(canRemoveMemberships(rows, setOf(10)))
        assertFalse(canRemoveMemberships(rows + LabelMembership(3, 10, true), setOf(10, 11)))
    }

    @Test fun removalRejectsAnOversizedBatch() {
        val rows = (1L..51L).map { LabelMembership(it, 10, false) }
        assertFalse(canRemoveMemberships(rows, setOf(10)))
    }
}
