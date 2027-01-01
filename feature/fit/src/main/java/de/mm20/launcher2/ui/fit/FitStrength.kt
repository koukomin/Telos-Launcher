package de.mm20.launcher2.ui.fit

import de.mm20.launcher2.i18n.R as I18nR
import java.util.Locale

internal enum class FitMove(val pulling: Boolean, val label: Int, val muscles: Int, val easier: Boolean = false) {
    Push(false, I18nR.string.fit_push, I18nR.string.fit_press_muscles),
    PushClose(false, I18nR.string.fit_close_grip, I18nR.string.fit_close_muscles),
    PushWide(false, I18nR.string.fit_wide_grip, I18nR.string.fit_press_muscles),
    PushIncline(false, I18nR.string.fit_incline, I18nR.string.fit_press_muscles, easier = true),
    PushDecline(false, I18nR.string.fit_decline, I18nR.string.fit_press_muscles),
    Pull(true, I18nR.string.fit_pull, I18nR.string.fit_pull_muscles),
    Chin(true, I18nR.string.fit_chin, I18nR.string.fit_chin_muscles),
    PullNeutral(true, I18nR.string.fit_neutral_grip, I18nR.string.fit_pull_muscles),
    PullWide(true, I18nR.string.fit_wide_grip, I18nR.string.fit_pull_muscles),
    PullAssisted(true, I18nR.string.fit_assisted, I18nR.string.fit_pull_muscles, easier = true),
}

internal data class FitRepPlan(val sets: Int, val reps: Int, val restSeconds: Int) {
    val total get() = sets * reps
}

internal data class FitLiftPoint(val id: String, val day: String, val bestReps: Int, val totalReps: Int,
    val topKg: Double, val volumeKg: Double)

internal object FitStrength {
    fun key(set: FitTrainingSet): String = set.moveKey?.takeIf { it.isNotBlank() } ?: "name:" + set.name.trim().lowercase(Locale.ROOT)

    /** A conservative session prescription. It is never an estimate of an unobserved max set. */
    fun plan(bestCleanSet: Int, lastTwoSessions: List<List<Int>> = emptyList()): FitRepPlan? {
        if (bestCleanSet !in 1..150) return null
        val sets = if (bestCleanSet < 5) 3 else 4
        val base = (bestCleanSet * 55 / 100).coerceAtLeast(1).coerceAtMost(100 / sets)
        val recent = lastTwoSessions.take(2)
        val cap = (bestCleanSet * 75 / 100).coerceAtLeast(1).coerceAtMost(100 / sets)
        val adjusted = when {
            recent.size == 2 && recent.all { it.size >= sets && it.take(sets).all { reps -> reps >= base } } ->
                (recent.minOf { session -> session.take(sets).min() } + 1).coerceAtMost(cap)
            recent.firstOrNull()?.let { it.size < sets || it.take(sets).any { reps -> reps < base } } == true ->
                (base - 1).coerceAtLeast(1)
            else -> base
        }
        return FitRepPlan(sets, adjusted, 120)
    }

    fun points(history: List<FitTraining>, movement: String): List<FitLiftPoint> =
        history.mapNotNull { workout ->
            val sets = workout.sets.filter { key(it) == movement }
            if (sets.isEmpty()) null else FitLiftPoint(workout.id, workout.day, sets.maxOf { it.reps },
                sets.sumOf { it.reps }, sets.maxOf { it.kg }, sets.sumOf { it.kg * it.reps })
        }
}
