package de.mm20.launcher2.ui.component

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun DiscardUnsavedChangesDialog(
    onCancel: () -> Unit,
    onDiscard: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancel,
        dismissButton = {
            OutlinedButton(onClick = onCancel) {
                Text(stringResource(android.R.string.cancel))
            }
        },
        confirmButton = {
            Button(onClick = {
                onCancel()
                onDiscard()
            }) {
                Text(stringResource(I18nR.string.action_quit))
            }
        },
        text = {
            Text(stringResource(I18nR.string.dialog_discard_unsaved))
        }
    )
}
