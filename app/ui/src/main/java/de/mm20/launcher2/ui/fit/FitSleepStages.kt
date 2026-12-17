package de.mm20.launcher2.ui.fit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.records.SleepSessionRecord
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import java.time.Duration
import java.time.Instant

internal enum class FitSleepStage { Awake, Light, Deep, Rem }

internal object FitSleepStages {
    // Count only intervals inside Fit's overnight window. Duplicate stages are ignored;
    // conflicting intervals do not produce a breakdown. The Health Connect total is independent.
    fun summarize(stages: List<SleepSessionRecord.Stage>, start: Instant, end: Instant): Map<FitSleepStage, Duration>? {
        val clipped = stages.mapNotNull { stage ->
            val from = maxOf(start, stage.startTime)
            val until = minOf(end, stage.endTime)
            if (from < until) Triple(from, until, stage.stage) else null
        }.distinct().sortedBy { it.first }
        if (clipped.zipWithNext().any { (first, second) -> first.second > second.first }) return null
        val amounts = buildMap {
            for ((from, until, type) in clipped) {
                val key = when (type) {
                    SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED -> FitSleepStage.Awake
                    SleepSessionRecord.STAGE_TYPE_LIGHT -> FitSleepStage.Light
                    SleepSessionRecord.STAGE_TYPE_DEEP -> FitSleepStage.Deep
                    SleepSessionRecord.STAGE_TYPE_REM -> FitSleepStage.Rem
                    else -> continue
                }
                put(key, (get(key) ?: Duration.ZERO).plus(Duration.between(from, until)))
            }
        }
        return amounts.takeIf { it.isNotEmpty() }
    }
}

@Composable
internal fun FitSleepStageDialog(stages: Map<FitSleepStage, Duration>, onDismiss: () -> Unit) {
    // Progress compares the duration of the reported stages, never the full-night aggregate.
    val totalSeconds = stages.values.sumOf { it.seconds }.coerceAtLeast(1L)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.fit_sleep_stages)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text(stringResource(I18nR.string.fit_facts_known), style = MaterialTheme.typography.bodySmall) }
                FitSleepStage.entries.forEach { stage ->
                    val label = when (stage) {
                        FitSleepStage.Awake -> I18nR.string.fit_sleep_awake
                        FitSleepStage.Light -> I18nR.string.fit_sleep_light
                        FitSleepStage.Deep -> I18nR.string.fit_sleep_deep
                        FitSleepStage.Rem -> I18nR.string.fit_sleep_rem
                    }
                    item {
                        val duration = stages[stage]
                        FitSummaryValue(label, duration?.let { "${it.toMinutes()} min" })
                        if (duration != null) LinearProgressIndicator(
                            progress = { (duration.seconds.toDouble() / totalSeconds).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.close)) } },
    )
}
