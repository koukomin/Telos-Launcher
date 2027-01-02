package de.mm20.launcher2.ui.fit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.services.health.FitSleepStage
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import java.time.Duration
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun FitSleepStageDialog(
    stages: Map<FitSleepStage, Duration>,
    totalMinutes: Long? = null,
    onDismiss: () -> Unit,
) {
    // Progress compares the duration of the reported stages, never the full-night aggregate.
    val totalSeconds = stages.values.sumOf { it.seconds }.coerceAtLeast(1L)
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_sleep_stages)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    // Score uses the full-night total, never the stage sum alone.
                    val sleepScore = FitScores.sleep(totalMinutes, stages)
                    sleepScore.score?.let { score ->
                        Text(
                            stringResource(I18nR.string.fit_sleep_score, score.value),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        FitScoreBreakdown(score)
                    }
                    if (sleepScore.coaching != FitSleepCoaching.NoData) Text(
                        stringResource(
                            when (sleepScore.coaching) {
                                FitSleepCoaching.ShortDuration -> I18nR.string.fit_sleep_coach_short
                                FitSleepCoaching.LongDuration -> I18nR.string.fit_sleep_coach_long
                                FitSleepCoaching.HighAwake -> I18nR.string.fit_sleep_coach_awake
                                FitSleepCoaching.StageBalance -> I18nR.string.fit_sleep_coach_stages
                                else -> I18nR.string.fit_sleep_coach_balanced
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        stringResource(I18nR.string.fit_sleep_score_formula),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        stringResource(I18nR.string.fit_score_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                item {
                    Text(
                        stringResource(
                            if (stages.isEmpty()) I18nR.string.fit_no_sleep_data
                            else I18nR.string.fit_sleep_stage_note
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                FitSleepStage.entries.forEach { stage ->
                    val label = when (stage) {
                        FitSleepStage.Awake -> I18nR.string.fit_sleep_awake
                        FitSleepStage.Light -> I18nR.string.fit_sleep_light
                        FitSleepStage.Deep -> I18nR.string.fit_sleep_deep
                        FitSleepStage.Rem -> I18nR.string.fit_sleep_rem
                    }
                    item {
                        val duration = stages[stage]
                        val share = duration?.let {
                            kotlin.math.round(it.seconds.toDouble() / totalSeconds * 100).toInt()
                        }
                        // h/min + share of reported stage time; raw "90 min" and
                        // truncated sub-minute stages were hard to read.
                        FitSummaryValue(label, duration?.let { fitMinutesText(it.toMinutes()) + " · $share%" })
                        if (duration != null) {
                            val description = stringResource(
                                I18nR.string.fit_progress_description,
                                stringResource(label),
                                fitMinutesText(duration.toMinutes()), "$share%",
                            )
                            LinearProgressIndicator(
                                progress = { (duration.seconds.toDouble() / totalSeconds).toFloat().coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth().semantics {
                                    contentDescription = description
                                },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}
