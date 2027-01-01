package de.mm20.launcher2.ui.fit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class FitFastingTest {
    private val zone: ZoneId = ZoneId.of("Europe/Athens")
    private val hour = 3_600_000L
    private val start = LocalDate.of(2027, 1, 4) // Monday
        .atTime(20, 0).atZone(zone).toInstant().toEpochMilli()

    private fun session(plan: FitFastingPlan = FitFastingPlan.SixteenEight) =
        FitFastingSession(start, plan, plan.fastingMinutes, plan.eatingMinutes)

    @Test fun presetPlansHaveExpectedWindows() {
        assertEquals(14 * 60, FitFastingPlan.FourteenTen.fastingMinutes)
        assertEquals(10 * 60, FitFastingPlan.FourteenTen.eatingMinutes)
        assertEquals(16 * 60, FitFastingPlan.SixteenEight.fastingMinutes)
        assertEquals(8 * 60, FitFastingPlan.SixteenEight.eatingMinutes)
        assertEquals(18 * 60, FitFastingPlan.EighteenSix.fastingMinutes)
        assertEquals(6 * 60, FitFastingPlan.EighteenSix.eatingMinutes)
        assertEquals(2, FitFastingPlan.FiveTwo.weeklyFastDays)
        assertEquals(0, FitFastingPlan.FiveTwo.eatingMinutes)
    }

    @Test fun phaseMovesFastingEatingComplete() {
        val s = session()
        assertEquals(FitFastingPhase.Idle, FitFastingMath.phase(null, start))
        assertEquals(FitFastingPhase.Fasting, FitFastingMath.phase(s, start + 15 * hour))
        assertEquals(FitFastingPhase.EatingWindow, FitFastingMath.phase(s, start + 16 * hour))
        assertEquals(FitFastingPhase.EatingWindow, FitFastingMath.phase(s, start + 23 * hour))
        assertEquals(FitFastingPhase.Complete, FitFastingMath.phase(s, start + 24 * hour))
        // 5:2 has no eating-window phase.
        val fiveTwo = session(FitFastingPlan.FiveTwo)
        assertEquals(FitFastingPhase.Fasting, FitFastingMath.phase(fiveTwo, start + 23 * hour))
        assertEquals(FitFastingPhase.Complete, FitFastingMath.phase(fiveTwo, start + 24 * hour))
    }

    @Test fun elapsedRemainingAndProgressClamp() {
        val s = session()
        assertEquals(0L, FitFastingMath.elapsedMillis(s, start - hour)) // clock moved back
        assertEquals(4 * hour, FitFastingMath.remainingMillis(s, start + 12 * hour))
        assertEquals(0L, FitFastingMath.remainingMillis(s, start + 20 * hour))
        assertEquals(0.5f, FitFastingMath.progress(s, start + 8 * hour), 0.001f)
        assertEquals(1f, FitFastingMath.progress(s, start + 40 * hour), 0.001f)
        assertEquals(0f, FitFastingMath.progress(s, start - hour), 0.001f)
    }

    @Test fun nextTransitionIsFastEndThenEatingEndThenNull() {
        val s = session()
        assertEquals(start + 16 * hour, FitFastingMath.nextTransitionMillis(s, start))
        assertEquals(start + 24 * hour, FitFastingMath.nextTransitionMillis(s, start + 17 * hour))
        assertNull(FitFastingMath.nextTransitionMillis(s, start + 24 * hour))
        assertNull(FitFastingMath.nextTransitionMillis(null, start))
    }

    @Test fun formatDuration() {
        assertEquals("0:00", FitFastingMath.formatDuration(-5))
        assertEquals("0:05", FitFastingMath.formatDuration(5 * 60_000L))
        assertEquals("16:05", FitFastingMath.formatDuration(16 * hour + 5 * 60_000L))
        assertEquals("24:00", FitFastingMath.formatDuration(24 * hour))
    }

    @Test fun customConfigIsSanitized() {
        val wild = FitFastingConfig(
            plan = FitFastingPlan.Custom,
            customFastingMinutes = 10_000,
            customEatingMinutes = -30,
            fiveTwoDays = setOf(0, 9),
        ).sanitized()
        assertEquals(FitFastingConfig.MAX_FAST_MINUTES, wild.fastingMinutes)
        assertEquals(0, wild.eatingMinutes)
        assertEquals(setOf(1, 4), wild.fiveTwoDays)
    }

    @Test fun configAndSessionRoundTripAndLegacyFallback() {
        val config = FitFastingConfig(
            plan = FitFastingPlan.Custom, customFastingMinutes = 20 * 60,
            customEatingMinutes = 4 * 60, fiveTwoDays = setOf(2, 5), reminderEnabled = true,
        )
        assertEquals(config, FitFastingMath.decodeConfig(FitFastingMath.encodeConfig(config)))
        assertEquals(FitFastingConfig(), FitFastingMath.decodeConfig("garbage"))
        assertEquals(FitFastingConfig(), FitFastingMath.decodeConfig(null))

        val s = session(FitFastingPlan.EighteenSix)
        assertEquals(s, FitFastingMath.decodeSession(start, FitFastingMath.encodeSession(s)))
        // Pre-Batch-D fasts have no snapshot and default to 16:8.
        val legacy = FitFastingMath.decodeSession(start, null)
        assertEquals(FitFastingPlan.SixteenEight, legacy?.plan)
        assertNull(FitFastingMath.decodeSession(0L, FitFastingMath.encodeSession(s)))
    }

    @Test fun historyRoundTripDropsCorruptEntries() {
        val records = listOf(
            FitFastingRecord(start, start + 16 * hour, FitFastingPlan.SixteenEight, 16 * 60),
            FitFastingRecord(start - 48 * hour, start - 40 * hour, FitFastingPlan.Custom, 16 * 60),
        )
        val decoded = FitFastingMath.decodeHistory(
            FitFastingMath.encodeHistory(records) + ";junk;1,0,Nope,5",
        )
        assertEquals(records, decoded)
        assertTrue(decoded[0].completed)
        assertFalse(decoded[1].completed)
        assertEquals(emptyList<FitFastingRecord>(), FitFastingMath.decodeHistory(null))
    }

    @Test fun streakCountsConsecutiveCompletedDaysEndingTodayOrYesterday() {
        fun recordEnding(day: LocalDate, completed: Boolean = true): FitFastingRecord {
            val end = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            val length = if (completed) 16 * hour else 4 * hour
            return FitFastingRecord(end - length, end, FitFastingPlan.SixteenEight, 16 * 60)
        }
        val today = LocalDate.of(2027, 1, 7)
        val records = listOf(
            recordEnding(today), recordEnding(today.minusDays(1)),
            recordEnding(today.minusDays(2), completed = false),
            recordEnding(today.minusDays(3)),
        )
        assertEquals(2, FitFastingMath.streak(records, today, zone))
        // The incomplete day is a break: removing today leaves only yesterday.
        assertEquals(1, FitFastingMath.streak(records.drop(1), today, zone))
        val endingYesterday = listOf(
            recordEnding(today.minusDays(1)), recordEnding(today.minusDays(2)),
            recordEnding(today.minusDays(2)), // multiple completed fasts on one day count once
            recordEnding(today.minusDays(3), completed = false),
        )
        assertEquals(2, FitFastingMath.streak(endingYesterday, today, zone))
        assertEquals(0, FitFastingMath.streak(records, today.plusDays(2), zone))
        assertEquals(0, FitFastingMath.streak(emptyList(), today, zone))
    }

    @Test fun fiveTwoWeekCountAndNextDay() {
        val monday = LocalDate.of(2027, 1, 4)
        fun fiveTwoEnding(day: LocalDate): FitFastingRecord {
            val end = day.atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
            return FitFastingRecord(end - 24 * hour, end, FitFastingPlan.FiveTwo, 24 * 60)
        }
        val records = listOf(
            fiveTwoEnding(monday.plusDays(1)),
            fiveTwoEnding(monday.plusDays(4)),
            fiveTwoEnding(monday.minusDays(3)), // previous ISO week
            FitFastingRecord(start, start + 16 * hour, FitFastingPlan.SixteenEight, 16 * 60),
        )
        assertEquals(2, FitFastingMath.fiveTwoCompletedThisWeek(records, monday.plusDays(6), zone))
        assertEquals(0, FitFastingMath.fiveTwoCompletedThisWeek(records, monday.plusDays(7), zone))

        val config = FitFastingConfig(plan = FitFastingPlan.FiveTwo, fiveTwoDays = setOf(1, 4))
        assertTrue(FitFastingMath.isFiveTwoDay(config, monday))
        assertFalse(FitFastingMath.isFiveTwoDay(config, monday.plusDays(1)))
        assertEquals(monday.plusDays(3), FitFastingMath.nextFiveTwoDay(config, monday))
        assertEquals(monday.plusDays(7), FitFastingMath.nextFiveTwoDay(config, monday.plusDays(3)))
        assertNull(FitFastingMath.nextFiveTwoDay(FitFastingConfig(), monday))
    }
}
