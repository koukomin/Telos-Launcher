package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.services.health.FitSleepStage
import java.time.Duration
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Transparent, local-only scores (Batch B). These are arithmetic summaries of
 * the user's own recorded data — NOT medical measurements, diagnoses, or
 * equivalents of Samsung Health / any vendor score. Every component and its
 * weight is exposed so the UI can show exactly how a number was produced.
 * Missing inputs are never treated as zero: the score is rescaled over the
 * components that are present and flagged [FitScore.partial].
 */
internal data class FitScoreComponent(val id: String, val points: Double, val maxPoints: Double)

internal data class FitScore(
    val value: Int,
    val components: List<FitScoreComponent>,
    val partial: Boolean,
)

internal enum class FitSleepCoaching { NoData, ShortDuration, LongDuration, HighAwake, StageBalance, Balanced }

internal data class FitSleepScore(val score: FitScore?, val coaching: FitSleepCoaching)

internal object FitScores {

    private fun band(value: Double, low: Double, high: Double, falloff: Double): Double {
        val distance = when {
            value < low -> low - value
            value > high -> value - high
            else -> 0.0
        }
        return (1.0 - distance / falloff).coerceIn(0.0, 1.0)
    }

    private fun assemble(components: List<FitScoreComponent>, fullMax: Double): FitScore? {
        if (components.isEmpty()) return null
        val earned = components.sumOf { it.points }
        val available = components.sumOf { it.maxPoints }
        if (available <= 0.0) return null
        return FitScore(
            value = (earned / available * 100.0).roundToInt().coerceIn(0, 100),
            components = components,
            partial = available < fullMax - 0.001,
        )
    }

    /**
     * Sleep score, 0–100 when all inputs exist:
     *  - duration 60 pts: full inside 7–9 h, linear falloff over 4 h outside.
     *  - stage balance 25 pts (only with stages covering ≥50% of the night):
     *    deep share 13–23% and REM share 20–25% of reported stage time,
     *    12.5 pts each, linear falloff over 15 percentage points.
     *  - awake 15 pts (only with stages): full at ≤5% awake share of reported
     *    stage time, zero at ≥20%.
     * Without stages only duration counts and the result is partial.
     */
    fun sleep(totalMinutes: Long?, stages: Map<FitSleepStage, Duration>?): FitSleepScore {
        val minutes = totalMinutes?.takeIf { it in 1..(24 * 60) }
            ?: return FitSleepScore(null, FitSleepCoaching.NoData)
        val components = mutableListOf(
            FitScoreComponent("duration", 60.0 * band(minutes.toDouble(), 420.0, 540.0, 240.0), 60.0),
        )
        val stageSeconds = stages?.values?.sumOf { it.seconds }?.takeIf { it > 0 }
        val usableStages = stageSeconds != null && stageSeconds >= minutes * 60 / 2
        var awakeShare: Double? = null
        var stageRatio = 1.0
        if (usableStages && stages != null && stageSeconds != null) {
            fun share(stage: FitSleepStage) =
                (stages[stage]?.seconds ?: 0L).toDouble() / stageSeconds
            val deep = band(share(FitSleepStage.Deep), 0.13, 0.23, 0.15)
            val rem = band(share(FitSleepStage.Rem), 0.20, 0.25, 0.15)
            stageRatio = (deep + rem) / 2.0
            components += FitScoreComponent("stages", 25.0 * stageRatio, 25.0)
            awakeShare = share(FitSleepStage.Awake)
            val awakeRatio = (1.0 - (awakeShare - 0.05).coerceAtLeast(0.0) / 0.15).coerceIn(0.0, 1.0)
            components += FitScoreComponent("awake", 15.0 * awakeRatio, 15.0)
        }
        val coaching = when {
            minutes < 420 -> FitSleepCoaching.ShortDuration
            minutes > 540 -> FitSleepCoaching.LongDuration
            awakeShare != null && awakeShare > 0.10 -> FitSleepCoaching.HighAwake
            usableStages && stageRatio < 0.6 -> FitSleepCoaching.StageBalance
            else -> FitSleepCoaching.Balanced
        }
        return FitSleepScore(assemble(components, 100.0), coaching)
    }

    /**
     * Energy score, 0–100 when all inputs exist:
     *  - sleep 40 pts: the sleep score above, scaled.
     *  - activity 35 pts: best of steps/step-goal and exercise-minutes/30,
     *    each capped at 1 (sources are never added together).
     *  - hydration 25 pts: water/water-goal, capped at 1.
     * Needs at least two components; otherwise null (not enough data).
     */
    fun energy(
        sleepScore: Int?,
        steps: Int?,
        stepGoal: Int,
        exerciseMinutes: Long?,
        waterMl: Int?,
        waterGoalMl: Int,
    ): FitScore? {
        val components = mutableListOf<FitScoreComponent>()
        sleepScore?.takeIf { it in 0..100 }?.let {
            components += FitScoreComponent("sleep", 40.0 * it / 100.0, 40.0)
        }
        val stepRatio = steps?.takeIf { it >= 0 && stepGoal > 0 }
            ?.let { (it.toDouble() / stepGoal).coerceIn(0.0, 1.0) }
        val exerciseRatio = exerciseMinutes?.takeIf { it >= 0 }
            ?.let { (it.toDouble() / 30.0).coerceIn(0.0, 1.0) }
        listOfNotNull(stepRatio, exerciseRatio).maxOrNull()?.let {
            components += FitScoreComponent("activity", 35.0 * it, 35.0)
        }
        waterMl?.takeIf { it >= 0 && waterGoalMl > 0 }?.let {
            components += FitScoreComponent(
                "hydration", 25.0 * (it.toDouble() / waterGoalMl).coerceIn(0.0, 1.0), 25.0,
            )
        }
        if (components.size < 2) return null
        return assemble(components, 100.0)
    }

    /** Current streak ending today, or yesterday (today may not be logged yet). */
    fun currentStreak(days: Set<LocalDate>, today: LocalDate): Int {
        var day = when {
            today in days -> today
            today.minusDays(1) in days -> today.minusDays(1)
            else -> return 0
        }
        var count = 0
        while (day in days) {
            count++
            day = day.minusDays(1)
        }
        return count
    }

    fun bestStreak(days: Set<LocalDate>): Int {
        var best = 0
        for (day in days) {
            if (day.minusDays(1) in days) continue
            var count = 0
            var cursor = day
            while (cursor in days) {
                count++
                cursor = cursor.plusDays(1)
            }
            if (count > best) best = count
        }
        return best
    }

    /** True when the streak survives only if today gets logged. */
    fun streakAtRisk(days: Set<LocalDate>, today: LocalDate): Boolean =
        today !in days && today.minusDays(1) in days

    /** An activity day: a logged exercise, or at least half the step goal. */
    fun activityDays(
        exerciseDays: Set<LocalDate>,
        stepsByDay: Map<LocalDate, Int>,
        stepGoal: Int,
    ): Set<LocalDate> {
        val threshold = if (stepGoal > 0) ceil(stepGoal / 2.0).toInt() else Int.MAX_VALUE
        return exerciseDays + stepsByDay.filterValues { it >= threshold }.keys
    }

    internal data class FitChallenge(val id: String, val progress: Int, val target: Int) {
        val complete: Boolean get() = progress >= target
    }

    /** Local weekly challenges over the last 7 days including today. */
    fun challenges(
        loggingDays: Set<LocalDate>,
        activityDays: Set<LocalDate>,
        stepsByDay: Map<LocalDate, Int>,
        stepGoal: Int,
        today: LocalDate,
    ): List<FitChallenge> {
        val week = (0L..6L).map { today.minusDays(it) }.toSet()
        return listOf(
            FitChallenge("log_week", loggingDays.count { it in week }, 7),
            FitChallenge("active_week", activityDays.count { it in week }, 5),
            FitChallenge(
                "step_goal_week",
                if (stepGoal > 0) week.count { (stepsByDay[it] ?: 0) >= stepGoal } else 0,
                3,
            ),
        )
    }

    internal data class FitWaterProgress(
        val percent: Int,
        val remainingMl: Int,
        val glasses250Remaining: Int,
    )

    fun water(waterMl: Int, goalMl: Int): FitWaterProgress? {
        if (goalMl <= 0 || waterMl < 0) return null
        val remaining = (goalMl - waterMl).coerceAtLeast(0)
        return FitWaterProgress(
            percent = (waterMl.toDouble() / goalMl * 100.0).roundToInt().coerceAtLeast(0),
            remainingMl = remaining,
            glasses250Remaining = ceil(remaining / 250.0).toInt(),
        )
    }

    internal data class FitWeightTrend(
        val latestKg: Double?,
        val average7Kg: Double?,
        val average7Count: Int,
        val previousAverage7Kg: Double?,
        /** average7 − previousAverage7, i.e. change per week between the two windows. */
        val weeklyChangeKg: Double?,
        val goalKg: Double?,
        /** Signed kg still to go toward the goal (latest − goal). */
        val remainingKg: Double?,
        /** 0–1 from the earliest entry in the last 90 days toward the goal. */
        val goalProgress: Float?,
    )

    fun weightTrend(
        entries: Map<LocalDate, Double>,
        today: LocalDate,
        goalKg: Double?,
    ): FitWeightTrend {
        val clean = entries.filter { (day, kg) ->
            !day.isAfter(today) && kg.isFinite() && kg in 20.0..500.0
        }
        fun average(from: LocalDate, to: LocalDate): Pair<Double?, Int> {
            val values = clean.filterKeys { it in from..to }.values
            return (values.takeIf { it.isNotEmpty() }?.average()) to values.size
        }
        val (avg7, count7) = average(today.minusDays(6), today)
        val (prevAvg7, _) = average(today.minusDays(13), today.minusDays(7))
        val latest = clean.maxByOrNull { it.key }?.value
        val goal = goalKg?.takeIf { it.isFinite() && it in 20.0..500.0 }
        val start = clean.filterKeys { !it.isBefore(today.minusDays(89)) }
            .minByOrNull { it.key }?.value
        val progress = if (goal != null && latest != null && start != null && start != goal) {
            ((start - latest) / (start - goal)).toFloat().coerceIn(0f, 1f)
        } else null
        return FitWeightTrend(
            latestKg = latest,
            average7Kg = avg7,
            average7Count = count7,
            previousAverage7Kg = prevAvg7,
            weeklyChangeKg = if (avg7 != null && prevAvg7 != null) avg7 - prevAvg7 else null,
            goalKg = goal,
            remainingKg = if (goal != null && latest != null) latest - goal else null,
            goalProgress = progress,
        )
    }

    /**
     * Daily check-in reminder decision (pure): remind only when enabled, the
     * target minute has been reached, and nothing was logged today yet.
     * Scheduling itself reuses the existing bedtime alarm/receiver infra.
     */
    fun shouldRemindCheckIn(
        enabled: Boolean,
        nowMinuteOfDay: Int,
        targetMinuteOfDay: Int,
        loggedToday: Boolean,
    ): Boolean = enabled && !loggedToday &&
        nowMinuteOfDay in 0..1439 && targetMinuteOfDay in 0..1439 &&
        nowMinuteOfDay >= targetMinuteOfDay
}
