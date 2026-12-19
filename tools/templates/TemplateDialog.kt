package de.mm20.launcher2.ui.template

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

/**
 * Standard Cyber-Tech Dialog Template for AI Agents.
 *
 * Always use [TelosDialog] (never raw `AlertDialog` without `containerColor = virtualAppPopup()`),
 * [de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet] (never raw `ModalBottomSheet`), and
 * [de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu] (never raw `DropdownMenu`).
 *
 * Pass `scrollableBody = false` whenever the body contains a `LazyColumn` / `LazyVerticalGrid`.
 */
@Composable
fun TemplateCyberDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    TelosDialog(
        title = title,
        onDismissRequest = onDismiss,
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(message)
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(I18nR.string.hc_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
