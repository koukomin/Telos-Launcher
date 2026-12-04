package de.mm20.launcher2.ui.media.hub

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.comms.media.MediaSleepTimerManager
import de.mm20.launcher2.comms.media.formatSleepTimer
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosRadialGauge
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.virtualAppPopup
import org.koin.compose.koinInject

@Composable
internal fun MediaSleepTimerDialog(onDismiss: () -> Unit) {
    val timer: MediaSleepTimerManager = koinInject()
    val state by timer.state.collectAsStateWithLifecycle()
    val canEndTrack by timer.canEndTrack.collectAsStateWithLifecycle()
    var cleanup by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.hc_sleep_timer)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state?.let {
                    TelosRadialGauge(
                        progress = it.remainingMs.toFloat() / it.durationMs.coerceAtLeast(1),
                        valueText = formatSleepTimer(it.remainingMs),
                        labelText = "",
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (minutes in listOf(15, 30, 45, 60)) {
                        TelosTechPill(
                            text = stringResource(I18nR.string.au_video_minutes, minutes),
                            isSelected = state?.presetMinutes == minutes,
                            onClick = { timer.start(minutes, cleanup) },
                        )
                    }
                }
                TextButton(enabled = canEndTrack, onClick = { timer.startAtEnd(cleanup) }) {
                    Text(stringResource(I18nR.string.media_sleep_end_item))
                }
                Row(
                    Modifier.toggleable(cleanup, role = Role.Checkbox, onValueChange = { cleanup = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = cleanup, onCheckedChange = null)
                    Text(stringResource(I18nR.string.media_sleep_release))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_close)) } },
        dismissButton = {
            if (state != null) {
                TextButton(onClick = timer::cancel) { Text(stringResource(I18nR.string.hc_cancel)) }
                TextButton(onClick = timer::extend) { Text("+" + stringResource(I18nR.string.au_video_minutes, 10)) }
            }
        },
    )
}
