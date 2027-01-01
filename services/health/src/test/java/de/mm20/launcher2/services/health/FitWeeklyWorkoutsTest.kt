package de.mm20.launcher2.services.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlinx.coroutines.runBlocking

class FitWeeklyWorkoutsTest {
    private val day = "2026-12-16"
    private val ownPackage = "fixture.telos"
    private val connected = FitHealthState(
        connection = FitConnection.Connected, sdkAvailable = true, grantedMetrics = setOf(FitMetric.Exercise),
    )
    private val provider = FitImportedWorkout("provider-id", "fixture.watch", null, day, "Watch workout", 30.0)
    private val manual = FitSharedExercise("local-1", "Manual workout", 30, day, endedAt = 12345)

    @Test
    fun overlappingProvidersUseTheirAggregatedTotalSeparatelyFromManualEntries() {
        val local = mapOf(day to listOf(manual, manual.copy(id = "local-2")))
        val health = FitWeekHealth(records = listOf(provider, provider.copy(recordId = "second")),
            minutes = mapOf(day to 30.0))
        assertEquals(60.0, FitWeeklyWorkouts.dailyMinutes(day, local, health, true, 0))
        assertEquals(30.0, FitWeeklyWorkouts.dailyMinutes(day, local, health, true, 1))
        assertNull(FitWeeklyWorkouts.dailyMinutes(day, local, health, false, 1))
    }

    @Test
    fun providerFailuresAndRetriesDoNotChangeLocalEntries() = runBlocking {
        val local = mapOf(day to listOf(manual))
        val denied = FitWeeklyWorkouts.attempt { throw SecurityException() }
        val failed = FitWeeklyWorkouts.attempt { throw IllegalStateException() }
        assertEquals(FitWeekReadIssue.Permission, denied.issue)
        assertEquals(FitWeekReadIssue.Failed, failed.issue)
        assertEquals(30.0, FitWeeklyWorkouts.dailyMinutes(day, local, denied, true, 0))
        assertNull(FitWeeklyWorkouts.dailyMinutes(day, local, failed, true, 1))
        val retried = FitWeeklyWorkouts.attempt { FitWeekHealth(listOf(provider), mapOf(day to 30.0)) }
        assertEquals(30.0, FitWeeklyWorkouts.dailyMinutes(day, local, retried, true, 1))
        assertEquals(30.0, FitWeeklyWorkouts.dailyMinutes(day, local, retried, true, 0))
    }

    @Test
    fun repeatedProviderReadsCountOneRecordButDifferentProviderIdsCountSeparately() {
        val first = FitWeeklyWorkouts.byDay(emptyList(), listOf(provider), ownPackage, connected)
        val again = FitWeeklyWorkouts.byDay(emptyList(), listOf(provider, provider.copy()), ownPackage, connected)
        assertEquals(first, again)
        assertEquals(30.0, FitWeeklyWorkouts.minutes(again[day]))
        val different = FitWeeklyWorkouts.byDay(
            emptyList(), listOf(provider, provider.copy(recordId = "other-record")), ownPackage, connected,
        )
        assertEquals(60.0, FitWeeklyWorkouts.minutes(different[day]))
        assertNull(FitWeeklyWorkouts.minutes(different["2026-12-15"]))
    }

    @Test
    fun deniedDisconnectedAndReconnectedKeepManualEntries() {
        val local = listOf(manual)
        val snapshot = listOf(provider)
        val expected = listOf(FitWeekWorkout(day, manual.name, 30.0, imported = false))
        val denied = connected.copy(grantedMetrics = emptySet())
        val disconnected = FitHealthState(connection = FitConnection.Unavailable)
        val refreshing = connected.copy(connection = FitConnection.Checking)
        for (state in listOf(denied, disconnected, refreshing)) {
            // Even if an old provider result is still in memory, it is hidden.
            assertEquals(expected, FitWeeklyWorkouts.byDay(local, snapshot, ownPackage, state)[day])
        }
        val reconnected = FitWeeklyWorkouts.byDay(local, snapshot + snapshot, ownPackage, connected)
        assertEquals(expected + FitWeekWorkout(day, provider.title, 30.0, imported = true), reconnected[day])
        assertEquals(60.0, FitWeeklyWorkouts.minutes(reconnected[day]))
    }

    @Test
    fun manualWorkoutsWithIdenticalValuesCoexistAndOnlyTheirExactOwnMirrorIsIgnored() {
        val sameTimeAndCalories = manual.copy(id = "local-2")
        // This is the client ID previously written by Fit for local-1.
        val mirror = provider.copy(origin = ownPackage, clientId = "telos-fit:hc_exercise:local-1")
        val externalWithSameClientId = mirror.copy(recordId = "external-id", origin = "fixture.watch")
        val rows = FitWeeklyWorkouts.byDay(
            listOf(manual, sameTimeAndCalories), listOf(mirror, externalWithSameClientId), ownPackage, connected,
        )[day].orEmpty()
        assertEquals(2, rows.count { !it.imported })
        assertEquals(1, rows.count { it.imported })
        assertEquals(90.0, FitWeeklyWorkouts.minutes(rows))
    }

    @Test
    fun blankProviderIdsAreNotAnIdentity() {
        val blank = provider.copy(recordId = "")
        val rows = FitWeeklyWorkouts.byDay(emptyList(), listOf(blank, blank.copy(title = "Other")), ownPackage, connected)
        assertEquals(2, rows[day]?.size)
        assertEquals(60.0, FitWeeklyWorkouts.minutes(rows[day]))
    }
}
