package de.mm20.launcher2.ui.fit

import android.content.Context
import androidx.health.connect.client.records.SleepSessionRecord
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
            SleepSessionRecord.Stage(start.plusSeconds(from), start.plusSeconds(until), type)
        val first = stage(-60, 120, SleepSessionRecord.STAGE_TYPE_LIGHT)
        val deep = stage(120, 600, SleepSessionRecord.STAGE_TYPE_DEEP)
        val unknown = stage(600, 720, SleepSessionRecord.STAGE_TYPE_UNKNOWN)
        val rem = stage(720, 900, SleepSessionRecord.STAGE_TYPE_REM)
        val end = start.plusSeconds(840)
        assertEquals(
            mapOf(FitSleepStage.Light to Duration.ofMinutes(2), FitSleepStage.Deep to Duration.ofMinutes(8),
                FitSleepStage.Rem to Duration.ofMinutes(2)),
            FitSleepStages.summarize(listOf(deep, first, first, unknown, rem), start, end),
        )
        val overlapping = stage(90, 130, SleepSessionRecord.STAGE_TYPE_AWAKE)
        assertNull(FitSleepStages.summarize(listOf(first, deep, overlapping), start, end))
        assertNull(FitSleepStages.summarize(listOf(unknown), start, end))
    }
}
