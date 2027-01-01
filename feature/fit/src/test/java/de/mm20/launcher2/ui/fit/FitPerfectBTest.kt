package de.mm20.launcher2.ui.fit

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class FitPerfectBTest {
    @Test fun gpsTimeAndSpeedNeverShowNegativeOrFakeValues() {
        assertEquals("0:00", FitGpsMath.displayTime(-65))
        assertEquals("1:01:01", FitGpsMath.displayTime(3661))
        assertNull(FitGpsMath.pace(60, Double.NaN))
        assertNull(FitGpsMath.speedKmh(0, 1000.0))
        assertEquals(36.0, FitGpsMath.speedKmh(100, 1000.0)!!, 0.001)
    }

    @Test fun distanceUsesMetresBelowOneKilometre() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("0 m", fitDistanceLabel(-5.0))
            assertEquals("123 m", fitDistanceLabel(123.4))
            assertEquals("1.23 km", fitDistanceLabel(1234.0))
            assertEquals("0 m", fitDistanceLabel(Double.NaN))
        } finally { Locale.setDefault(previous) }
    }

    @Test fun energyRejectsNonFiniteAndRoundsKilojoules() {
        assertEquals(800, FitEnergy.bmrKcal(Float.NaN, Float.NaN, 30, female = false))
        assertEquals(4, FitEnergy.toDisplay(1, useKj = true))
        assertEquals(-4, FitEnergy.toDisplay(-1, useKj = true))
        assertNull(FitEnergy.weeksToWeight(Float.NaN, 70f, 500))
        // 1 kg at 500 kcal/day is 2.2 weeks, not 2.
        assertEquals(3, FitEnergy.weeksToWeight(71f, 70f, 500))
    }

    @Test fun streakUsesStrictCalendarDays() {
        val days = setOf("2026-12-14", "2026-12-15", "2026-12-16")
        assertEquals(3, FitEnergy.streak(days, "2026-12-16"))
        assertEquals(0, FitEnergy.streak(days, "2026-12-17"))
        assertEquals(0, FitEnergy.streak(setOf("2026-02-30"), "2026-02-30"))
    }

    @Test fun dozenBumpCannotOverflowPastTarget() {
        assertEquals(3, FitDozen.bump(mapOf("beans" to 2), "beans", Int.MAX_VALUE)["beans"])
        assertEquals(0, FitDozen.bump(mapOf("beans" to 2), "beans", Int.MIN_VALUE)["beans"])
    }

    @Test fun planningValidatesMoveKeysAndPreviousSetsUseNewestDay() {
        val routine = FitRoutine("r", "A", listOf(FitRoutineMove("Squat", 3, 8, 40.0, "x".repeat(65))))
        assertFalse(FitPlanningCodec.validRoutine(routine))
        val older = FitTraining("1", "A", "2026-12-10", listOf(FitTrainingSet("Squat", 5, 40.0)))
        val newer = FitTraining("2", "A", "2026-12-16", listOf(FitTrainingSet("Squat", 8, 50.0)))
        assertEquals(8, FitPlanningCodec.previousSets(listOf(older, newer), "squat").single().reps)
    }

    @Test fun draftRejectsImplausibleRestDeadlineAndBlankMoveKey() {
        val routine = FitRoutine("r", "A", listOf(FitRoutineMove("Squat", 3, 8, 40.0)))
        val draft = FitWorkoutDraft("d", routine, 1_000L,
            listOf(FitDraftSet("Squat", "8", "40")), restUntil = Long.MAX_VALUE)
        assertNull(FitWorkoutDraftStore.decode(FitWorkoutDraftStore.encode(draft)))
        val blankKey = draft.copy(restUntil = 0,
            sets = listOf(FitDraftSet("Squat", "8", "40", moveKey = " ")))
        assertNull(FitWorkoutDraftStore.decode(FitWorkoutDraftStore.encode(blankKey)))
        assertNotNull(FitWorkoutDraftStore.decode(FitWorkoutDraftStore.encode(draft.copy(restUntil = 61_000L))))
    }

    @Test fun blankMoveKeyFallsBackToExerciseName() {
        assertEquals("name:squat", FitStrength.key(FitTrainingSet(" Squat ", 8, 40.0, " ")))
    }
}
