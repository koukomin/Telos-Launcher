package de.mm20.launcher2.ui.comms

import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
fun CallConfirmationDialog(
    number: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    containerColor: Color = AlertDialogDefaults.containerColor,
) {
    TelosDialog(
        onDismissRequest = onDismiss,
        containerColor = containerColor,
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.hc_place_call)) } },
        text = { Text(number) },
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismiss()
            }) { Text(stringResource(I18nR.string.search_action_call)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
