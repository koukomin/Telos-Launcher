package de.mm20.launcher2.services.health


import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.feature.ExperimentalPersonalHealthRecordApi
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadMedicalResourcesInitialRequest
import androidx.health.connect.client.request.ReadMedicalResourcesPageRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import de.mm20.launcher2.permissions.HealthConnectAccess
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

enum class FitHealthSourceId { HealthConnect, GoogleFit, Garmin, Samsung, Huawei }

data class FitVendorApp(val id: FitHealthSourceId, val packageName: String)

enum class FitConnection { Checking, Unavailable, UpdateRequired, PermissionRequired, Connected, Slow, Error }
enum class FitMedicalAccess { Unavailable, PermissionRequired, Loading, Connected, Error }

data class FitDaySnapshot(
    val steps: Long? = null,
    val caloriesKcal: Long? = null,
    val distanceMeters: Double? = null,
    val heartRateBpm: Long? = null,
    val sleepHours: Float? = null,
    val weightKg: Double? = null,
    val heightCm: Float? = null,
    val hydrationMl: Int? = null,
    val exerciseMinutes: Long? = null,
    val sleepStages: Map<FitSleepStage, Duration>? = null,
    val bodyFatPercent: Double? = null,
    val bodyFatAt: Instant? = null,
    val weightAt: Instant? = null,
    val heightAt: Instant? = null,
)

enum class FitMetric(val type: kotlin.reflect.KClass<out Record>) {
    Steps(StepsRecord::class), Calories(TotalCaloriesBurnedRecord::class), Distance(DistanceRecord::class),
    HeartRate(HeartRateRecord::class), Sleep(SleepSessionRecord::class), Weight(WeightRecord::class),
    Height(HeightRecord::class), Hydration(HydrationRecord::class), Exercise(ExerciseSessionRecord::class),
    BodyFat(BodyFatRecord::class),
}

data class FitMetricSource(val packages: Set<String>, val readAt: Instant)

private data class FitHealthRead(
    val day: FitDaySnapshot,
    val sources: Map<FitMetric, FitMetricSource>,
    val granted: Set<FitMetric>,
    val failed: Boolean,
)

data class FitHealthState(
    val connection: FitConnection = FitConnection.Checking,
    val sdkAvailable: Boolean = false,
    val missingPermissions: Set<String> = emptySet(),
    val writePermissions: Set<String> = emptySet(),
    val historyAvailable: Boolean = false,
    val historyGranted: Boolean = false,
    val day: FitDaySnapshot = FitDaySnapshot(),
    val readFailed: Boolean = false,
    val metricSources: Map<FitMetric, FitMetricSource> = emptyMap(),
    val grantedMetrics: Set<FitMetric> = emptySet(),
    val medicalAccess: FitMedicalAccess = FitMedicalAccess.Unavailable,
    val medications: List<FitMedicalRecord> = emptyList(),
)

data class FitMedicalRecord(val name: String, val originalDose: String?)

@OptIn(ExperimentalPersonalHealthRecordApi::class)
object FitHealthHub {
    val vendors = listOf(
        FitVendorApp(FitHealthSourceId.HealthConnect, HealthConnectAccess.HEALTH_CONNECT_PACKAGE),
        FitVendorApp(FitHealthSourceId.GoogleFit, HealthConnectAccess.GOOGLE_FIT_PACKAGE),
        FitVendorApp(FitHealthSourceId.Garmin, HealthConnectAccess.GARMIN_PACKAGE),
        FitVendorApp(FitHealthSourceId.Samsung, HealthConnectAccess.SAMSUNG_HEALTH_PACKAGE),
        FitVendorApp(FitHealthSourceId.Huawei, HealthConnectAccess.HUAWEI_HEALTH_PACKAGE),
    )

    val readPermissions: Set<String> = HealthConnectAccess.readPermissions(*FitMetric.entries.map { it.type }.toTypedArray())
    val medicalPermission: String = HealthPermission.PERMISSION_READ_MEDICAL_DATA_MEDICATIONS

    fun isInstalled(context: Context, packageName: String): Boolean = HealthConnectAccess.isInstalled(context, packageName)
    fun openApp(context: Context, packageName: String): Boolean = HealthConnectAccess.openApp(context, packageName)
    fun openHealthConnectSettings(context: Context): Boolean = HealthConnectAccess.openHealthConnectSettings(context)

    fun openProviderListing(context: Context): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(
            "https://play.google.com/store/apps/details?id=${HealthConnectAccess.HEALTH_CONNECT_PACKAGE}",
        )).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Exception) {
        false
    }

    suspend fun refresh(
        context: Context,
        onActivity: suspend (FitHealthState) -> Unit,
    ): FitHealthState {
        var sdkAvailable = false
        return try {
            when (HealthConnectClient.getSdkStatus(context)) {
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED ->
                    return FitHealthState(connection = FitConnection.UpdateRequired)
                HealthConnectClient.SDK_AVAILABLE -> sdkAvailable = true
                else -> return FitHealthState(connection = FitConnection.Unavailable)
            }
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            val missing = readPermissions - granted
            val readings = readToday(client, granted)
            val medicalSupported = runCatching {
                client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_PERSONAL_HEALTH_RECORD) ==
                    HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
            }.getOrDefault(false)
            val state = FitHealthState(
                connection = if (missing.size == readPermissions.size) FitConnection.PermissionRequired else FitConnection.Connected,
                sdkAvailable = true,
                missingPermissions = missing,
                writePermissions = FitHealthSharing.permissions.intersect(granted),
                historyAvailable = client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) ==
                    HealthConnectFeatures.FEATURE_STATUS_AVAILABLE,
                historyGranted = HealthTrendRepository.historyPermission in granted,
                day = readings.day,
                readFailed = readings.failed,
                metricSources = readings.sources,
                grantedMetrics = readings.granted,
                medicalAccess = when {
                    !medicalSupported -> FitMedicalAccess.Unavailable
                    medicalPermission !in granted -> FitMedicalAccess.PermissionRequired
                    else -> FitMedicalAccess.Connected
                },
            )
            val loading = if (state.medicalAccess == FitMedicalAccess.Connected)
                state.copy(medicalAccess = FitMedicalAccess.Loading) else state
            val hasDetails = FitMetric.BodyFat in state.grantedMetrics ||
                state.metricSources[FitMetric.Sleep]?.packages?.size == 1
            if (hasDetails || loading !== state) onActivity(loading)
            val withDetails = if (hasDetails) readDetails(client, loading) else loading
            if (state.medicalAccess != FitMedicalAccess.Connected) return withDetails
            if (withDetails !== loading) onActivity(withDetails)
            try {
                withDetails.copy(medicalAccess = FitMedicalAccess.Connected, medications = readMedicationRecords(client))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                withDetails.copy(medicalAccess = FitMedicalAccess.Error)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            FitHealthState(connection = FitConnection.Error, sdkAvailable = sdkAvailable)
        }
    }

    internal fun dayStart(now: Instant, zone: ZoneId): Instant =
        now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant()

    internal fun lastNight(now: Instant, zone: ZoneId): Pair<Instant, Instant> {
        val date = now.atZone(zone).toLocalDate()
        val noon = date.atTime(12, 0).atZone(zone).toInstant()
        return date.minusDays(1).atTime(12, 0).atZone(zone).toInstant() to minOf(now, noon)
    }

    private suspend fun readToday(client: HealthConnectClient, granted: Set<String>): FitHealthRead {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val start = dayStart(now, zone)
        val range = TimeRangeFilter.between(start, if (now == start) now.plusMillis(1) else now)
        val history = TimeRangeFilter.between(now.minus(30, ChronoUnit.DAYS), now)
        val (sleepStart, sleepEnd) = lastNight(now, zone)
        val sleepRange = TimeRangeFilter.between(sleepStart, sleepEnd)
        var readFailed = false
        val sources = mutableMapOf<FitMetric, FitMetricSource>()
        val allowed = FitMetric.entries.filterTo(mutableSetOf()) { HealthPermission.getReadPermission(it.type) in granted }
        fun source(metric: FitMetric, packages: Set<String>) {
            sources[metric] = FitMetricSource(packages, Instant.now())
        }
        suspend fun <T> read(block: suspend () -> T): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            readFailed = true
            null
        }
        suspend fun <T : Any> aggregate(metric: FitMetric, counter: AggregateMetric<T>, time: TimeRangeFilter = range): T? {
            if (metric !in allowed) return null
            // Query one metric at a time so its origins are accurate and its failure cannot hide others.
            val result = read { client.aggregate(AggregateRequest(setOf(counter), time)) } ?: return null
            return result[counter]?.also { source(metric, result.dataOrigins.mapTo(mutableSetOf()) { it.packageName }) }
        }
        // INVARIANT: Sleep uses the Android priority-aware aggregate instead of summing raw overlapping sessions.
        val sleep = aggregate(FitMetric.Sleep, SleepSessionRecord.SLEEP_DURATION_TOTAL, sleepRange)
        // Latest reading within 30 days, with its measurement time kept so the
        // UI never presents an old weight/height as today's.
        val weightRecord = if (FitMetric.Weight !in allowed) null else read {
            client.readRecords(ReadRecordsRequest(WeightRecord::class, timeRangeFilter = history, ascendingOrder = false, pageSize = 1))
                .records.firstOrNull()?.also { source(FitMetric.Weight, setOf(it.metadata.dataOrigin.packageName)) }
        }
        val heightRecord = if (FitMetric.Height !in allowed) null else read {
            client.readRecords(ReadRecordsRequest(HeightRecord::class, timeRangeFilter = history, ascendingOrder = false, pageSize = 1))
                .records.firstOrNull()?.also { source(FitMetric.Height, setOf(it.metadata.dataOrigin.packageName)) }
        }
        val snapshot = FitDaySnapshot(
            steps = aggregate(FitMetric.Steps, StepsRecord.COUNT_TOTAL),
            caloriesKcal = aggregate(FitMetric.Calories, TotalCaloriesBurnedRecord.ENERGY_TOTAL)?.inKilocalories?.toLong(),
            distanceMeters = aggregate(FitMetric.Distance, DistanceRecord.DISTANCE_TOTAL)?.inMeters,
            heartRateBpm = aggregate(FitMetric.HeartRate, HeartRateRecord.BPM_AVG),
            sleepHours = sleep?.toMinutes()?.div(60f),
            weightKg = weightRecord?.weight?.inKilograms,
            heightCm = heightRecord?.height?.inMeters?.times(100)?.toFloat(),
            weightAt = weightRecord?.time,
            heightAt = heightRecord?.time,
            hydrationMl = aggregate(FitMetric.Hydration, HydrationRecord.VOLUME_TOTAL)?.inLiters?.times(1000)?.roundToInt(),
            exerciseMinutes = aggregate(FitMetric.Exercise, ExerciseSessionRecord.EXERCISE_DURATION_TOTAL)?.toMinutes(),
        )
        return FitHealthRead(snapshot, sources, allowed, readFailed)
    }

    private suspend fun readDetails(client: HealthConnectClient, state: FitHealthState): FitHealthState {
        // No optional reading can delay the previously delivered core dashboard.
        val now = Instant.now()
        val (start, end) = lastNight(now, ZoneId.systemDefault())
        var next = state
        if (FitMetric.BodyFat in state.grantedMetrics) {
            try {
                val latest = client.readRecords(ReadRecordsRequest(
                    BodyFatRecord::class, timeRangeFilter = TimeRangeFilter.between(now.minus(30, ChronoUnit.DAYS), now),
                    ascendingOrder = false, pageSize = 1,
                )).records.firstOrNull()
                if (latest != null) next = next.copy(
                    day = next.day.copy(bodyFatPercent = latest.percentage.value, bodyFatAt = latest.time),
                    metricSources = next.metricSources + (FitMetric.BodyFat to FitMetricSource(
                        setOf(latest.metadata.dataOrigin.packageName), Instant.now(),
                    )),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                next = next.copy(readFailed = true)
            }
        }
        // Preserve the priority-aware total. A multi-source aggregate cannot identify winner stages.
        val provider = state.metricSources[FitMetric.Sleep]?.packages?.singleOrNull() ?: return next
        try {
            val page = client.readRecords(ReadRecordsRequest(
                SleepSessionRecord::class, timeRangeFilter = TimeRangeFilter.between(start, end),
                dataOriginFilter = setOf(DataOrigin(provider)), pageSize = 32,
            ))
            if (page.pageToken == null) next = next.copy(day = next.day.copy(
                sleepStages = FitSleepStages.summarize(
                        page.records.flatMap { record ->
                            record.stages.map { SleepStageInterval(it.startTime, it.endTime, it.stage) }
                        }, start, end,
                    ),
            ))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            next = next.copy(readFailed = true)
        }
        return next
    }

    private suspend fun readMedicationRecords(client: HealthConnectClient): List<FitMedicalRecord> {
        var page = client.readMedicalResources(
            ReadMedicalResourcesInitialRequest(MedicalResource.MEDICAL_RESOURCE_TYPE_MEDICATIONS, emptySet()),
        )
        val documents = mutableListOf<Pair<String, JSONObject>>()
        var pages = 0
        while (pages < 20 && documents.size < 1000) {
            pages++
            page.medicalResources.mapNotNullTo(documents) {
                runCatching { it.dataSourceId to JSONObject(it.fhirResource.data) }.getOrNull()
            }
            val next = page.nextPageToken ?: break
            page = client.readMedicalResources(ReadMedicalResourcesPageRequest(next))
        }
        return medicationSummaries(documents)
    }

    internal fun medicationSummaries(documents: List<Pair<String, JSONObject>>): List<FitMedicalRecord> {
        fun JSONObject.text(key: String): String? = optString(key).trim().takeIf { it.isNotEmpty() && it != "null" }
        fun concept(value: JSONObject?): String? = value?.text("text")
            ?: value?.optJSONArray("coding")?.let { codes ->
                (0 until codes.length()).firstNotNullOfOrNull { codes.optJSONObject(it)?.text("display") }
            }
        val medications = documents.mapNotNull { (source, record) ->
            if (record.text("resourceType") != "Medication") return@mapNotNull null
            val id = record.text("id") ?: return@mapNotNull null
            val name = concept(record.optJSONObject("code")) ?: return@mapNotNull null
            (source to "Medication/$id") to name
        }.toMap()
        return documents.mapNotNull { (source, record) ->
            if (record.text("resourceType") !in setOf("MedicationRequest", "MedicationStatement")) return@mapNotNull null
            // Historical/stopped records are not current medication.
            val status = record.text("status")?.lowercase()
            if (status in setOf("cancelled", "completed", "entered-in-error", "stopped", "draft", "not-taken")) {
                return@mapNotNull null
            }
            if (record.optBoolean("doNotPerform", false)) return@mapNotNull null
            val reference = record.optJSONObject("medicationReference")
            val name = concept(record.optJSONObject("medicationCodeableConcept"))
                ?: reference?.text("display")
                ?: reference?.text("reference")?.let { medications[source to it] }
                ?: return@mapNotNull null
            val doses = record.optJSONArray("dosageInstruction") ?: record.optJSONArray("dosage")
            val dose = doses?.let { rows ->
                (0 until rows.length()).mapNotNull { rows.optJSONObject(it)?.text("text") }.joinToString("\n")
                    .takeIf(String::isNotBlank)
            }
            FitMedicalRecord(name.take(200), dose?.take(500))
        }.distinct().take(100)
    }
}
