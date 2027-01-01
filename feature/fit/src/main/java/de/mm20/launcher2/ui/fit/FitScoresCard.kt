package de.mm20.launcher2.ui.fit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.services.health.FitHealthState
import de.mm20.launcher2.ui.component.telosAccentFor
import java.text.NumberFormat
import java.time.LocalDate
import kotlin.math.roundToLong

/** History the scores card needs; assembled by the dashboard from existing stores. */
internal data class FitScoresHistory(
    val loggingDays: Set<LocalDate> = emptySet(),
    val exerciseDays: Set<LocalDate> = emptySet(),
    val stepsByDay: Map<LocalDate, Int> = emptyMap(),
    val weightByDay: Map<LocalDate, Double> = emptyMap(),
)

internal fun fitSleepScoreOf(health: FitHealthState): FitSleepScore {
    val minutes = health.day.sleepHours
        ?.takeIf { it.isFinite() && it > 0f }
        ?.let { (it * 60f).roundToLong() }
    return FitScores.sleep(minutes, health.day.sleepStages)
}

@Composable
internal fun FitScoreBreakdown(score: FitScore) {
    val labels = mapOf(
        "duration" to I18nR.string.fit_score_duration,
        "stages" to I18nR.string.fit_score_stages,
        "awake" to I18nR.string.fit_score_awake,
        "sleep" to I18nR.string.au_music_sleep,
        "activity" to I18nR.string.fit_score_activity,
        "hydration" to I18nR.string.fit_water,
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        score.components.forEach { component ->
            val label = stringResource(labels[component.id] ?: I18nR.string.fit_score_title)
            val points = component.points.roundToLong()
            val max = component.maxPoints.roundToLong()
            val description = stringResource(
                I18nR.string.fit_score_component_description, label, points, max,
            )
            Text(
                stringResource(I18nR.string.fit_score_component, label, points, max),
                style = MaterialTheme.typography.bodySmall,
            )
            LinearProgressIndicator(
                progress = {
                    if (component.maxPoints > 0) {
                        (component.points / component.maxPoints).toFloat().coerceIn(0f, 1f)
                    } else 0f
                },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
            )
        }
        if (score.partial) Text(
            stringResource(I18nR.string.fit_score_partial),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun FitScoresCard(
    day: LocalDate,
    health: FitHealthState,
    steps: Int?,
    goals: FitGoals,
    exercises: List<LoggedExercise>,
    water: Int,
    history: FitScoresHistory,
    numbers: NumberFormat,
    decimals: NumberFormat,
) {
    val sleep = fitSleepScoreOf(health)
    val exerciseMinutes = health.day.exerciseMinutes
        ?: exercises.takeIf { it.isNotEmpty() }?.sumOf { it.minutes.toLong() }
    val energy = FitScores.energy(
        sleepScore = sleep.score?.value,
        steps = steps,
        stepGoal = goals.stepGoal,
        exerciseMinutes = exerciseMinutes,
        waterMl = water,
        waterGoalMl = goals.waterMl,
    )
    val activityDays = FitScores.activityDays(history.exerciseDays, history.stepsByDay, goals.stepGoal)
    val loggingStreak = FitScores.currentStreak(history.loggingDays, day)
    val activityStreak = FitScores.currentStreak(activityDays, day)
    val challenges = FitScores.challenges(
        history.loggingDays, activityDays, history.stepsByDay, goals.stepGoal, day,
    )
    val trend = FitScores.weightTrend(
        history.weightByDay, day, goals.weightGoalKg.toDouble().takeIf { it > 0.0 },
    )

    FitSummaryCard(I18nR.string.fit_score_title, telosAccentFor(1)) {
        if (energy == null) {
            Text(
                stringResource(I18nR.string.fit_energy_score_no_data),
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            Text(
                stringResource(I18nR.string.fit_energy_score, energy.value),
                style = MaterialTheme.typography.titleLarge,
            )
            FitScoreBreakdown(energy)
        }
        Text(
            stringResource(I18nR.string.fit_energy_score_formula),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                stringResource(
                    I18nR.string.fit_streak_logging,
                    numbers.format(loggingStreak),
                    numbers.format(FitScores.bestStreak(history.loggingDays)),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(
                    I18nR.string.fit_streak_activity,
                    numbers.format(activityStreak),
                    numbers.format(FitScores.bestStreak(activityDays)),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (FitScores.streakAtRisk(history.loggingDays, day)) Text(
            stringResource(I18nR.string.fit_streak_at_risk),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text(
            stringResource(I18nR.string.fit_challenges_title),
            style = MaterialTheme.typography.titleSmall,
        )
        challenges.forEach { challenge ->
            val label = stringResource(
                when (challenge.id) {
                    "log_week" -> I18nR.string.fit_challenge_log_week
                    "active_week" -> I18nR.string.fit_challenge_active_week
                    else -> I18nR.string.fit_challenge_step_goal_week
                },
            )
            val description = stringResource(
                I18nR.string.fit_challenge_description,
                label, challenge.progress, challenge.target,
            )
            Text(
                stringResource(
                    if (challenge.complete) I18nR.string.fit_challenge_done
                    else I18nR.string.fit_challenge_progress,
                    label, challenge.progress, challenge.target,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            LinearProgressIndicator(
                progress = {
                    if (challenge.target > 0) {
                        (challenge.progress.toFloat() / challenge.target).coerceIn(0f, 1f)
                    } else 0f
                },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
            )
        }

        trend.average7Kg?.let { average ->
            Text(
                stringResource(
                    I18nR.string.fit_weight_average7,
                    decimals.format(average), trend.average7Count,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        trend.weeklyChangeKg?.let { change ->
            Text(
                stringResource(
                    I18nR.string.fit_weight_weekly_change,
                    (if (change > 0) "+" else "") + decimals.format(change),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (trend.goalKg != null && trend.remainingKg != null) {
            Text(
                stringResource(
                    I18nR.string.fit_weight_goal_remaining,
                    decimals.format(kotlin.math.abs(trend.remainingKg)),
                    decimals.format(trend.goalKg),
                ),
                style = MaterialTheme.typography.bodySmall,
            )
            trend.goalProgress?.let { progress ->
                val description = stringResource(
                    I18nR.string.fit_weight_goal_progress_description,
                    (progress * 100).roundToLong(),
                )
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
                )
            }
        }
        Text(
            stringResource(I18nR.string.fit_score_disclaimer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
