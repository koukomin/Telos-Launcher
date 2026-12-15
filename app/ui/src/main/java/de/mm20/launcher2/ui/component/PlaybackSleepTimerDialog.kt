package de.mm20.launcher2.ui.component

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun PlaybackSleepTimerDialog(
    sleepEndsAt: Long,
    @StringRes durationLabel: Int,
    onSetTimer: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit,
) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { TelosCyberHeading {  Text(stringResource(I18nR.string.hc_sleep_timer))  } },
            text = {
                Column {
                    listOf(15, 30, 45, 60, 90).forEach { minutes ->
                        TextButton(onClick = {
                            onSetTimer(minutes)
                            onDismiss()
                        }) { Text(stringResource(durationLabel, minutes)) }
                    }
                    if (sleepEndsAt > 0) {
                        TextButton(onClick = {
                            onCancelTimer()
                            onDismiss()
                        }) { Text(stringResource(I18nR.string.hc_turn_timer_off)) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_close)) } },
        )
    }
}
