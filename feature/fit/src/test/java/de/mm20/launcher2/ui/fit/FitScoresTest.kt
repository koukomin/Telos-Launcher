package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.services.health.FitSleepStage
import java.time.Duration
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FitScoresTest {
    private val today = LocalDate.of(2027, 1, 1)

    @Test fun sleepScoreIsTransparentAndPartialWithoutStages() {
        val full = FitScores.sleep(480, null)
        assertEquals(100, full.score!!.value)
        assertTrue(full.score!!.partial)
        assertEquals(FitSleepCoaching.Balanced, full.coaching)
        // 6 h: 60 * (1 - 60/240) = 45 of 60, rescaled to 75.
        val short = FitScores.sleep(360, null)
        assertEquals(75, short.score!!.value)
        assertEquals(FitSleepCoaching.ShortDuration, short.coaching)
        assertNull(FitScores.sleep(null, null).score)
        assertNull(FitScores.sleep(0, null).score)
        assertEquals(FitSleepCoaching.NoData, FitScores.sleep(null, null).coaching)
    }

    @Test fun sleepScoreUsesStageBalanceAndAwakeShare() {
        // 8 h night, stages cover it fully: deep 18%, REM 22%, awake 4%.
        val stages = mapOf(
            FitSleepStage.Deep to Duration.ofMinutes(86),
            FitSleepStage.Rem to Duration.ofMinutes(106),
            FitSleepStage.Awake to Duration.ofMinutes(19),
            FitSleepStage.Light to Duration.ofMinutes(269),
        )
        val scored = FitScores.sleep(480, stages)
        assertFalse(scored.score!!.partial)
        assertEquals(100, scored.score!!.value)
        // Stages covering under half the night must not drive the score.
        val sparse = FitScores.sleep(480, mapOf(FitSleepStage.Deep to Duration.ofMinutes(30)))
        assertTrue(sparse.score!!.partial)
        assertEquals(listOf("duration"), sparse.score!!.components.map { it.id })
    }

    @Test fun energyScoreNeedsTwoComponentsAndNeverAddsSources() {
        assertNull(FitScores.energy(80, null, 10_000, null, null, 2500))
        val full = FitScores.energy(100, 10_000, 10_000, 0, 2500, 2500)!!
        assertEquals(100, full.value)
        assertFalse(full.partial)
        // Steps at half goal + 30 exercise minutes: activity uses the best (1.0),
        // not the sum; sleep missing -> partial, rescaled over 35 + 25.
        val partial = FitScores.energy(null, 5_000, 10_000, 30, 1250, 2500)!!
        assertTrue(partial.partial)
        assertEquals(79, partial.value) // (35 + 12.5) / 60
    }

    @Test fun streaksSurviveAnUnloggedMorningAndTrackBest() {
        val days = setOf(today.minusDays(3), today.minusDays(2), today.minusDays(1))
        assertEquals(3, FitScores.currentStreak(days, today))
        assertTrue(FitScores.streakAtRisk(days, today))
        assertEquals(4, FitScores.currentStreak(days + today, today))
        assertFalse(FitScores.streakAtRisk(days + today, today))
        assertEquals(0, FitScores.currentStreak(setOf(today.minusDays(2)), today))
        val older = (10L..14L).map { today.minusDays(it) }.toSet()
        assertEquals(5, FitScores.bestStreak(days + older))
        assertEquals(0, FitScores.bestStreak(emptySet()))
    }

    @Test fun activityDaysAndChallengesUseLastSevenDays() {
        val steps = mapOf(today to 10_000, today.minusDays(1) to 4_999, today.minusDays(8) to 20_000)
        val activity = FitScores.activityDays(setOf(today.minusDays(2)), steps, 10_000)
        // Activity dates feed streaks over the full history. Only the challenges
        // below are restricted to the rolling seven days.
        assertEquals(setOf(today, today.minusDays(2), today.minusDays(8)), activity)
        val consecutive = FitScores.activityDays(emptySet(), (0L..8L).associate { today.minusDays(it) to 5_000 }, 10_000)
        assertEquals(9, FitScores.currentStreak(consecutive, today))
        val logging = (0L..6L).map { today.minusDays(it) }.toSet()
        val challenges = FitScores.challenges(logging, activity, steps, 10_000, today)
        assertEquals(7, challenges[0].progress)
        assertTrue(challenges[0].complete)
        assertEquals(2, challenges[1].progress)
        assertEquals(1, challenges[2].progress) // day -8 is outside the week
    }

    @Test fun waterProgressCountsRemainingGlasses() {
        val progress = FitScores.water(1000, 2500)!!
        assertEquals(40, progress.percent)
        assertEquals(1500, progress.remainingMl)
        assertEquals(6, progress.glasses250Remaining)
        assertEquals(0, FitScores.water(3000, 2500)!!.remainingMl)
        assertNull(FitScores.water(100, 0))
    }

    @Test fun weightTrendAveragesSevenDaysAndGoalProgress() {
        val entries = buildMap {
            for (offset in 0L..6L) put(today.minusDays(offset), 80.0 - offset * 0.1)
            for (offset in 7L..13L) put(today.minusDays(offset), 81.0)
            put(today.minusDays(30), 84.0)
            put(today.plusDays(1), 70.0) // future entries are ignored
        }
        val trend = FitScores.weightTrend(entries, today, 75.0)
        assertEquals(80.0, trend.latestKg!!, 0.001)
        assertEquals(79.7, trend.average7Kg!!, 0.001)
        assertEquals(7, trend.average7Count)
        assertEquals(-1.3, trend.weeklyChangeKg!!, 0.001)
        assertEquals(5.0, trend.remainingKg!!, 0.001)
        // Start of the 90-day window is 84 kg: (84-80)/(84-75).
        assertEquals(4f / 9f, trend.goalProgress!!, 0.001f)
        val noGoal = FitScores.weightTrend(entries, today, 0.0)
        assertNull(noGoal.goalProgress)
        assertNull(noGoal.remainingKg)
    }

    @Test fun checkInReminderOnlyWhenEnabledDueAndUnlogged() {
        assertTrue(FitScores.shouldRemindCheckIn(true, 20 * 60, 20 * 60, loggedToday = false))
        assertFalse(FitScores.shouldRemindCheckIn(true, 20 * 60, 20 * 60, loggedToday = true))
        assertFalse(FitScores.shouldRemindCheckIn(false, 21 * 60, 20 * 60, loggedToday = false))
        assertFalse(FitScores.shouldRemindCheckIn(true, 19 * 60, 20 * 60, loggedToday = false))
        assertFalse(FitScores.shouldRemindCheckIn(true, 2000, 20 * 60, loggedToday = false))
    }
}
