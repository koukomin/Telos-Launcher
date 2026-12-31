package de.mm20.launcher2.ui.fit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.services.health.FitSleepStage
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import java.time.Duration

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
