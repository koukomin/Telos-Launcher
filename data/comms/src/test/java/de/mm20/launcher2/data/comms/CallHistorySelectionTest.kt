package de.mm20.launcher2.data.comms

import de.mm20.launcher2.comms.repository.CallHistoryWindow
import java.time.Instant
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class CallHistorySelectionTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val now = Instant.parse("2025-03-31T12:00:00Z").toEpochMilli()

    @Test
    fun `rolling windows use a bounded range ending at confirmation`() {
        val expected = mapOf(
            CallHistoryWindow.Hour to "2025-03-31T11:00:00Z",
            CallHistoryWindow.Day to "2025-03-30T12:00:00Z",
            CallHistoryWindow.Week to "2025-03-24T12:00:00Z",
            CallHistoryWindow.Month to "2025-02-28T12:00:00Z",
        )
        for ((window, start) in expected) {
            val selection = callHistorySelection(window, now, utc)
            assertEquals("date >= ? AND date <= ?", selection.where)
            assertEquals(listOf(Instant.parse(start).toEpochMilli().toString(), now.toString()), selection.arguments)
        }
    }

    @Test
    fun `all time cannot delete calls added after confirmation`() {
        val selection = callHistorySelection(CallHistoryWindow.All, now, utc)
        assertEquals("date <= ?", selection.where)
        assertEquals(listOf(now.toString()), selection.arguments)
    }

    @Test
    fun `a day follows local time across daylight saving`() {
        val end = Instant.parse("2025-03-30T10:00:00Z").toEpochMilli()
        val selection = callHistorySelection(CallHistoryWindow.Day, end, TimeZone.getTimeZone("Europe/Athens"))
        assertEquals(Instant.parse("2025-03-29T11:00:00Z").toEpochMilli().toString(), selection.arguments.first())
    }

    @Test
    fun `negative provider result is not treated as a completed deletion`() {
        assertEquals(0, checkedCallLogDeleteCount(0))
        assertEquals(3, checkedCallLogDeleteCount(3))
        try {
            checkedCallLogDeleteCount(-1)
            fail("A negative provider result must fail")
        } catch (_: IllegalStateException) {
            // Expected.
        }
    }
}
