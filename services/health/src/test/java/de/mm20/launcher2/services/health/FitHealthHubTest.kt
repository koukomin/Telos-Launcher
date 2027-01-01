package de.mm20.launcher2.services.health

import de.mm20.launcher2.permissions.HealthConnectAccess
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import org.json.JSONObject

class FitHealthHubTest {
    @Test
    fun vendorPackagesCoverRequestedHealthApps() {
        val ids = FitHealthHub.vendors.map { it.id }.toSet()
        assertTrue(ids.containsAll(FitHealthSourceId.entries.toSet()))
        assertEquals(HealthConnectAccess.HEALTH_CONNECT_PACKAGE, FitHealthHub.vendors.first { it.id == FitHealthSourceId.HealthConnect }.packageName)
        assertEquals(HealthConnectAccess.GARMIN_PACKAGE, FitHealthHub.vendors.first { it.id == FitHealthSourceId.Garmin }.packageName)
        assertEquals(HealthConnectAccess.SAMSUNG_HEALTH_PACKAGE, FitHealthHub.vendors.first { it.id == FitHealthSourceId.Samsung }.packageName)
        assertEquals(HealthConnectAccess.HUAWEI_HEALTH_PACKAGE, FitHealthHub.vendors.first { it.id == FitHealthSourceId.Huawei }.packageName)
        assertEquals("com.google.android.apps.healthdata", HealthConnectAccess.HEALTH_CONNECT_PACKAGE)
    }

    @Test
    fun todayUsesLocalMidnightAcrossTheDstTransition() {
        assertEquals(
            Instant.parse("2026-03-28T22:00:00Z"),
            FitHealthHub.dayStart(Instant.parse("2026-03-29T12:45:00Z"), ZoneId.of("Europe/Athens")),
        )
    }

    @Test
    fun resolvesMedicationReferencesOnlyWithinTheirOwnSource() {
        val otherMedication = JSONObject("""{"resourceType":"Medication","id":"one","code":{"text":"Other name"}}""")
        val medication = JSONObject("""{"resourceType":"Medication","id":"one","code":{"text":"Expected name"}}""")
        val request = JSONObject("""{"resourceType":"MedicationRequest","medicationReference":{"reference":"Medication/one"},
            "dosageInstruction":[{"text":"Original record text"}]}""")
        val unknown = JSONObject("""{"resourceType":"MedicationStatement","medicationReference":{"reference":"Medication/one"}}""")
        assertEquals(
            listOf(FitMedicalRecord("Expected name", "Original record text")),
            FitHealthHub.medicationSummaries(listOf("a" to otherMedication, "b" to medication, "b" to request, "c" to unknown)),
        )
    }

    @Test
    fun stoppedMedicationRecordsAreNotCurrent() {
        val active = JSONObject("""{"resourceType":"MedicationRequest","status":"active",
            "medicationCodeableConcept":{"text":"Current"}}""")
        val stopped = JSONObject("""{"resourceType":"MedicationRequest","status":"stopped",
            "medicationCodeableConcept":{"text":"Old"}}""")
        val completed = JSONObject("""{"resourceType":"MedicationStatement","status":"completed",
            "medicationCodeableConcept":{"text":"Done"}}""")
        assertEquals(
            listOf(FitMedicalRecord("Current", null)),
            FitHealthHub.medicationSummaries(listOf("a" to active, "a" to stopped, "a" to completed)),
        )
    }

    @Test
    fun sleepWindowIncludesThePreviousNightAndDoesNotCountAnUnfinishedAfternoon() {
        val zone = ZoneId.of("Europe/Athens")
        val morning = Instant.parse("2026-03-29T05:00:00Z")
        val previousNoon = Instant.parse("2026-03-28T10:00:00Z")
        assertEquals(previousNoon to morning, FitHealthHub.lastNight(morning, zone))
        val afternoon = Instant.parse("2026-03-29T16:00:00Z")
        val currentNoon = Instant.parse("2026-03-29T09:00:00Z")
        assertEquals(previousNoon to currentNoon, FitHealthHub.lastNight(afternoon, zone))
    }
}
