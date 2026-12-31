package de.mm20.launcher2.ui.fit

import org.junit.Assert.*
import org.junit.Test

class FitTrainingRoadmapTest {
    @Test fun coachNeedsARealBaselineAndAdaptsToCompletedSets() {
        assertNull(FitStrength.plan(0))
        assertNull(FitStrength.plan(151))
        assertEquals(FitRepPlan(3, 1, 120), FitStrength.plan(1))
        assertEquals(FitRepPlan(4, 5, 120), FitStrength.plan(10))
        assertEquals(4, FitStrength.plan(10, listOf(listOf(5, 4, 4)))?.reps)
        val two = listOf(List(4) { 6 }, List(4) { 6 })
        assertEquals(7, FitStrength.plan(10, two)?.reps)
        assertEquals(100, FitStrength.plan(125, listOf(List(4) { 30 }, List(4) { 35 }))?.total)
    }

    @Test fun personalRecordsKeepVariantIdentityAndCountAddedWeightOnly() {
        val day = "2026-12-16"
        val workout = FitTraining("a", "Pull", day, listOf(
            FitTrainingSet("Pull-up", 5, 0.0, "Pull"),
            FitTrainingSet("Pull-up", 4, 5.0, "Pull"),
            FitTrainingSet("Pulled with assistance", 12, 0.0, "PullAssisted"),
        ), "routine")
        assertEquals(listOf(FitLiftPoint("a", day, 5, 9, 5.0, 20.0)),
            FitStrength.points(listOf(workout), "Pull"))
        assertEquals(12, FitStrength.points(listOf(workout), "PullAssisted").single().bestReps)
        assertEquals(workout, FitPlanningCodec.decodeTraining(FitPlanningCodec.encodeTraining(workout)))
        assertNull(FitPlanningCodec.decodeTraining("""{"id":"old","title":"A","day":"2026-12-16","sets":[{"name":"A","reps":5,"kg":0}]}""").routineId)
    }

    @Test fun gpsGapsAndPausedIntervalsNeverAddArtificialDistance() {
        val a = FitGpsPoint(37.98, 23.73, 5_000)
        val b = a.copy(latitude = 37.98015, timeMs = 15_000)
        val first = FitGpsMath.accept(null, a, 8f)!!
        assertTrue(first.first.beginsSegment)
        assertEquals(0.0, first.second, 0.0)
        assertEquals(16.7, FitGpsMath.accept(a, b, 8f)!!.second, 0.3)
        assertNull(FitGpsMath.accept(a, b, 45f))
        assertNull(FitGpsMath.accept(a, b.copy(timeMs = a.timeMs), 5f))
        assertNull(FitGpsMath.accept(a, b.copy(latitude = 39.0), 5f))
        val gap = FitGpsMath.accept(a, b.copy(timeMs = 95_000), 7f)!!
        assertTrue(gap.first.beginsSegment)
        assertEquals(0.0, gap.second, 0.0)
        assertNull(FitGpsMath.pace(120, 0.0))
        assertEquals(300L, FitGpsMath.pace(150, 500.0))
    }

    @Test fun weeklyAverageAndRemovableCardsPreserveUnknownValuesAndNewDefaults() {
        assertEquals(3000.0 to 2, FitWeek.average(listOf(0.0, null, 6000.0)))
        assertEquals(null to 0, FitWeek.average(listOf(null)))
        val layout = FitTodayLayout.decode("Sleep,unknown,Food,Sleep", "Water,nonexistent")
        assertEquals(FitTodayCard.entries.size, layout.order.size)
        assertEquals(listOf(FitTodayCard.Sleep, FitTodayCard.Food), layout.order.take(2))
        assertEquals(setOf(FitTodayCard.Water), layout.hidden)
        assertEquals(FitTodayCard.Food, layout.move(FitTodayCard.Food, 0).order.first())
    }
}
