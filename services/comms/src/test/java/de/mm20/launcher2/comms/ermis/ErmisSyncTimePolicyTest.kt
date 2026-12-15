package de.mm20.launcher2.comms.ermis

import org.junit.Assert.*
import org.junit.Test

class ErmisSyncTimePolicyTest {
    @Test fun accountAndFolderTimesAreIsolatedAndInboxIsCanonical() {
        val times = ErmisSyncTimePolicy.record(emptyMap(), "a", "Inbox", 10L)
        assertEquals(10L, ErmisSyncTimePolicy.lastForAccounts(times, listOf("a"), "INBOX"))
        assertNull(ErmisSyncTimePolicy.lastForAccounts(times, listOf("b"), "INBOX"))
        assertNull(ErmisSyncTimePolicy.lastForAccounts(times, listOf("a"), "Archive"))
        assertFalse(ErmisSyncTimePolicy.key("a", "Private folder").contains("Private folder"))
    }

    @Test fun allAccountsNeedsEveryTimestampAndShowsOldest() {
        val one = ErmisSyncTimePolicy.record(emptyMap(), "a", "INBOX", 20L)
        assertNull(ErmisSyncTimePolicy.lastForAccounts(one, listOf("a", "b"), "INBOX"))
        val both = ErmisSyncTimePolicy.record(one, "b", "INBOX", 10L)
        assertEquals(10L, ErmisSyncTimePolicy.lastForAccounts(both, listOf("a", "b"), "INBOX"))
        assertNull(ErmisSyncTimePolicy.lastForAccounts(both, emptyList(), "INBOX"))
    }

    @Test fun removalAndBoundedHistoryDoNotAffectOtherAccounts() {
        var times = ErmisSyncTimePolicy.record(emptyMap(), "a", "INBOX", 1L)
        times = ErmisSyncTimePolicy.record(times, "ab", "INBOX", 2L)
        times = ErmisSyncTimePolicy.removeAccount(times, "a")
        assertEquals(2L, ErmisSyncTimePolicy.lastForAccounts(times, listOf("ab"), "INBOX"))
        repeat(300) { times = ErmisSyncTimePolicy.record(times, "ab", "folder$it", it.toLong() + 3) }
        assertEquals(ErmisSyncTimePolicy.MAX_SYNC_TIMES, times.size)
        assertNull(ErmisSyncTimePolicy.lastForAccounts(times, listOf("ab"), "INBOX"))
        assertEquals(302L, ErmisSyncTimePolicy.lastForAccounts(times, listOf("ab"), "folder299"))
    }
}
