package de.mm20.launcher2.ui.fit

import android.content.Context
import de.mm20.launcher2.services.health.FitSleepStage
import de.mm20.launcher2.services.health.FitSleepStages
import de.mm20.launcher2.services.health.SleepStageInterval
import java.time.Duration
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class FitOverviewTest {
    @Test fun progressCanRepresentMissingMeasurementAndCapsAtGoal() {
        assertEquals(0f, fitProgress(null, 10_000), 0f)
        assertEquals(0.5f, fitProgress(4_000, 8_000), 0f)
        assertEquals(1f, fitProgress(12_000, 8_000), 0f)
        assertEquals(0f, fitProgress(10, 0), 0f)
    }

    @Test fun stepGoalUsesExistingDefaultAndRoundTripsThroughBackupAndPreferences() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = FitDiary.prefs(context)
        try {
            assertEquals(10_000, FitDiary.loadGoals(context).stepGoal)
            val custom = FitGoals(stepGoal = 7400)
            FitDiary.saveGoals(context, custom)
            assertEquals(7400, FitDiary.loadGoals(context).stepGoal)
            val exported = FitBackupCodec.encode(FitBackup(goals = custom))
            assertEquals(custom, FitBackupCodec.decode(exported).goals)
            val legacy = """{"format":"telos-fit","version":1,"goals":{"calories":2100}}"""
            assertEquals(FitGoals(calories = 2100), FitBackupCodec.decode(legacy).goals)
        } finally {
            prefs.edit().clear().commit()
        }
    }

    @Test fun sleepStagesAreClippedDeduplicatedAndNeverEstimated() {
        val start = Instant.parse("2026-12-16T00:00:00Z")
        fun stage(from: Long, until: Long, type: Int) =
            SleepStageInterval(start.plusSeconds(from), start.plusSeconds(until), type)
        val first = stage(-60, 120, FitSleepStages.TYPE_LIGHT)
        val deep = stage(120, 600, FitSleepStages.TYPE_DEEP)
        val unknown = stage(600, 720, FitSleepStages.TYPE_UNKNOWN)
        val rem = stage(720, 900, FitSleepStages.TYPE_REM)
        val end = start.plusSeconds(840)
        assertEquals(
            mapOf(FitSleepStage.Light to Duration.ofMinutes(2), FitSleepStage.Deep to Duration.ofMinutes(8),
                FitSleepStage.Rem to Duration.ofMinutes(2)),
            FitSleepStages.summarize(listOf(deep, first, first, unknown, rem), start, end),
        )
        val overlapping = stage(90, 130, FitSleepStages.TYPE_AWAKE)
        assertNull(FitSleepStages.summarize(listOf(first, deep, overlapping), start, end))
        assertNull(FitSleepStages.summarize(listOf(unknown), start, end))
        // A generic interval overlapping detailed stages must not discard them.
        val generic = stage(0, 840, FitSleepStages.TYPE_UNKNOWN)
        assertEquals(
            mapOf(FitSleepStage.Light to Duration.ofMinutes(2), FitSleepStage.Deep to Duration.ofMinutes(8),
                FitSleepStage.Rem to Duration.ofMinutes(2)),
            FitSleepStages.summarize(listOf(generic, deep, first, rem), start, end),
        )
    }

    @Test fun cycleDayCountsNextStartFromTomorrowOnLastDay() {
        assertEquals(1 to 28, fitCycleDay(0, 28))
        assertEquals(28 to 1, fitCycleDay(27, 28))
        assertEquals(1 to 28, fitCycleDay(28, 28))
        assertEquals(1 to 1, fitCycleDay(0, 0))
        assertEquals(1 to 28, fitCycleDay(-5, 28))
    }

    @Test fun minutesTextUsesHoursAndMinutes() {
        assertEquals("0 min", fitMinutesText(0))
        assertEquals("45 min", fitMinutesText(45))
        assertEquals("1 h 30 min", fitMinutesText(90))
        assertEquals("0 min", fitMinutesText(-10))
    }
}
