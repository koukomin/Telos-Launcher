package de.mm20.launcher2.ui.component

import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun DiscardUnsavedChangesDialog(
    onCancel: () -> Unit,
    onDiscard: () -> Unit,
) {
    TelosDialog(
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
