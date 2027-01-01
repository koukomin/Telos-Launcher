package de.mm20.launcher2.services.health

import androidx.health.connect.client.records.SleepSessionRecord
import java.time.Duration
import java.time.Instant

enum class FitSleepStage { Awake, Light, Deep, Rem }

/** One sleep-stage interval, decoupled from the Health Connect record type. */
data class SleepStageInterval(val start: Instant, val end: Instant, val type: Int)

/**
 * Summarizes sleep stages behind domain types (stage 3 of
 * docs/dev-notes/app-ui-split-plan.md). Stage type constants mirror
 * [SleepSessionRecord] so callers and tests need no Health Connect import.
 */
object FitSleepStages {
    const val TYPE_UNKNOWN = SleepSessionRecord.STAGE_TYPE_UNKNOWN
    const val TYPE_AWAKE = SleepSessionRecord.STAGE_TYPE_AWAKE
    const val TYPE_AWAKE_IN_BED = SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED
    const val TYPE_LIGHT = SleepSessionRecord.STAGE_TYPE_LIGHT
    const val TYPE_DEEP = SleepSessionRecord.STAGE_TYPE_DEEP
    const val TYPE_REM = SleepSessionRecord.STAGE_TYPE_REM

    // Count only intervals inside Fit's overnight window. Duplicate stages are ignored;
    // conflicting detailed intervals do not produce a breakdown. Generic intervals
    // (unknown / sleeping / out-of-bed) carry no stage detail, so they are ignored
    // instead of discarding an otherwise usable breakdown from another source.
    // The Health Connect total is independent.
    fun summarize(stages: List<SleepStageInterval>, start: Instant, end: Instant): Map<FitSleepStage, Duration>? {
        val detailed = setOf(TYPE_AWAKE, TYPE_AWAKE_IN_BED, TYPE_LIGHT, TYPE_DEEP, TYPE_REM)
        val clipped = stages.filter { it.type in detailed }.mapNotNull { stage ->
            val from = maxOf(start, stage.start)
            val until = minOf(end, stage.end)
            if (from < until) Triple(from, until, stage.type) else null
        }.distinct().sortedBy { it.first }
        if (clipped.zipWithNext().any { (first, second) -> first.second > second.first }) return null
        val amounts = buildMap {
            for ((from, until, type) in clipped) {
                val key = when (type) {
                    TYPE_AWAKE, TYPE_AWAKE_IN_BED -> FitSleepStage.Awake
                    TYPE_LIGHT -> FitSleepStage.Light
                    TYPE_DEEP -> FitSleepStage.Deep
                    TYPE_REM -> FitSleepStage.Rem
                    else -> continue
                }
                put(key, (get(key) ?: Duration.ZERO).plus(Duration.between(from, until)))
            }
        }
        return amounts.takeIf { it.isNotEmpty() }
    }
}
