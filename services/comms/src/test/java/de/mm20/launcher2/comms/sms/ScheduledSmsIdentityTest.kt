package de.mm20.launcher2.comms.sms

import org.junit.Assert.*
import org.junit.Test

class ScheduledSmsIdentityTest {
    @Test fun idsStayUniqueWhenMessagesAreAddedAtTheSameTimeOrTheClockMovesBack() {
        val first = nextScheduledSmsId(1000, 0, emptySet())
        val second = nextScheduledSmsId(1000, first, setOf(first))
        val third = nextScheduledSmsId(500, second, emptySet())
        assertEquals(1000L, first)
        assertEquals(1001L, second)
        assertEquals(1002L, third)
    }

    @Test fun idsAvoidExistingLegacyEntriesAndHandleOverflow() {
        assertEquals(1002L, nextScheduledSmsId(1000, 0, setOf(1000, 1001)))
        assertEquals(2L, nextScheduledSmsId(1000, Long.MAX_VALUE, setOf(1)))
    }

    @Test fun staleOrMismatchedAlarmsNeverMatchTheSavedMessage() {
        val item = ScheduledSms(42, "123", "hello", 5000, 7)
        assertTrue(scheduledSmsMatchesAlarm(item, item.copy(atEpochMs = 0)))
        assertFalse(scheduledSmsMatchesAlarm(item, item.copy(id = 43)))
        assertFalse(scheduledSmsMatchesAlarm(item, item.copy(number = "124")))
        assertFalse(scheduledSmsMatchesAlarm(item, item.copy(body = "other")))
        assertFalse(scheduledSmsMatchesAlarm(item, item.copy(subId = 8)))
    }

    @Test fun canceledAndDuplicateAlarmsCannotSendAndFailedRequestsRemainScheduled() {
        val item = ScheduledSms(42, "123", "hello", 5000, 7)
        val scheduled = mutableListOf(item)
        val sent = mutableListOf<ScheduledSms>()
        fun dispatch(alarm: ScheduledSms, accepted: Boolean) = dispatchScheduledSms(
            alarm, scheduled, { sent += it; accepted }, { id -> scheduled.removeAll { it.id == id } },
        )
        dispatch(item, accepted = false)
        assertEquals(listOf(item), scheduled)
        dispatch(item, accepted = true)
        assertTrue(scheduled.isEmpty())
        dispatch(item, accepted = true)
        assertEquals(2, sent.size)
        scheduled.add(item)
        scheduled.clear()
        dispatch(item, accepted = true)
        assertEquals(2, sent.size)
    }

    @Test fun anOverwrittenLegacyAlarmCannotSendAnotherScheduledMessage() {
        val wanted = ScheduledSms(7, "first", "message A", 4000)
        val stale = wanted.copy(number = "second", body = "message B")
        var sent = false
        dispatchScheduledSms(stale, listOf(wanted), { sent = true; true }, {})
        assertFalse(sent)
    }

    @Test fun olderScheduledMessagesRemainReadable() {
        val json = org.json.JSONObject("""{"id":5,"number":"123","body":"old","at":9000}""")
        val old = scheduledSmsFromJson(json)
        assertEquals(ScheduledSms(5, "123", "old", 9000), old)
        assertEquals(old, scheduledSmsFromJson(scheduledSmsToJson(old)))
    }

    @Test fun protectedSchedulesStayProtectedWhenSettingsChange() {
        val protected = ScheduledSms(5, "123", "text", 9000, requireEncryption = true)
        assertEquals(protected, scheduledSmsFromJson(scheduledSmsToJson(protected)))
        assertTrue(mustEncryptScheduledSms(protected, enabled = false, hasPeer = false))
        assertTrue(mustEncryptScheduledSms(protected.copy(requireEncryption = false), enabled = true, hasPeer = true))
        assertFalse(mustEncryptScheduledSms(protected.copy(requireEncryption = false), enabled = false, hasPeer = true))
    }

    @Test fun missingEncryptionKeyDoesNotCallTheScheduledSmsSender() {
        var called = false
        val item = ScheduledSms(5, "123", "private", 9000, requireEncryption = true)
        val pending = mutableListOf(item)
        dispatchScheduledSms(item, pending, {
            sendWithRequiredEncryption(mustEncryptScheduledSms(it, false, false), { null }) {
                called = true
                true
            }
        }, { pending.clear() })
        assertFalse(called)
        assertEquals(listOf(item), pending)
    }
}
