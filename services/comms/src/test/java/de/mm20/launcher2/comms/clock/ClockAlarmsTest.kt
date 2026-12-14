package de.mm20.launcher2.comms.clock

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ClockAlarmsTest {
    @Test fun editingMetadataOrDisablingOneAlarmDoesNotRescheduleAnother() {
        val ringing = ClockAlarm(id = 1, hour = 7)
        val pending = ClockAlarm(id = 2, hour = 7)
        val saved = clockScheduleChanges(
            listOf(ringing, pending),
            listOf(ringing.copy(enabled = false), pending.copy(label = "Morning")),
        )
        assertEquals(listOf(1), saved.cancelIds)
        assertEquals(emptyList<ClockAlarm>(), saved.schedule)
    }

    @Test fun enablingOrMovingAnAlarmSchedulesOnlyThatAlarm() {
        val disabled = ClockAlarm(id = 1, enabled = false)
        val active = ClockAlarm(id = 2, hour = 8)
        val moved = active.copy(minute = 5)
        val enabled = disabled.copy(enabled = true)
        assertEquals(
            ClockScheduleChanges(emptyList(), listOf(enabled, moved)),
            clockScheduleChanges(listOf(disabled, active), listOf(enabled, moved)),
        )
    }

    @Test fun elapsedTimeSchedulesTomorrow() {
        val now = ZonedDateTime.of(2026, 10, 19, 9, 30, 0, 0, ZoneId.of("Europe/Athens"))
        val expected = now.plusDays(1).withHour(7).withMinute(0)
        assertEquals(expected.toInstant().toEpochMilli(), ClockAlarms.nextOccurrence(now, 7, 0))
    }

    @Test fun tomorrowUsesLocalTimeAcrossDaylightSavingBoundary() {
        val now = ZonedDateTime.of(2026, 10, 24, 12, 0, 0, 0, ZoneId.of("Europe/Athens"))
        val expected = ZonedDateTime.of(2026, 10, 25, 7, 0, 0, 0, now.zone)
        assertEquals(expected.toInstant().toEpochMilli(), ClockAlarms.nextOccurrence(now, 7, 0))
    }

    @Test fun tomorrowDoesNotInheritTodaysSpringForwardAdjustment() {
        val now = ZonedDateTime.of(2026, 3, 8, 12, 0, 0, 0, ZoneId.of("America/New_York"))
        val expected = now.plusDays(1).withHour(2).withMinute(30)
        assertEquals(expected.toInstant().toEpochMilli(), ClockAlarms.nextOccurrence(now, 2, 30))
    }

    @Test fun repeatedHourStillOffersTheSecondOccurrenceToday() {
        val now = ZonedDateTime.of(2026, 11, 1, 1, 45, 0, 0, ZoneId.of("America/New_York"))
            .withEarlierOffsetAtOverlap()
        val expected = now.withMinute(30).withLaterOffsetAtOverlap()
        assertEquals(expected.toInstant().toEpochMilli(), ClockAlarms.nextOccurrence(now, 1, 30))
    }

    @Test fun sameMinuteWithElapsedSecondsSchedulesTomorrow() {
        val now = ZonedDateTime.of(2026, 10, 19, 7, 0, 1, 0, ZoneId.of("UTC"))
        val expected = now.plusDays(1).withSecond(0)
        assertEquals(expected.toInstant().toEpochMilli(), ClockAlarms.nextOccurrence(now, 7, 0))
    }
}
