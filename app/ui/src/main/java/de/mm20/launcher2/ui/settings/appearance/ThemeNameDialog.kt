package de.mm20.launcher2.ui.settings.appearance

import de.mm20.launcher2.ui.component.virtualAppPopup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun ThemeNameDialog(
    themeKey: Any?,
    initialName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var name by remember(themeKey) { mutableStateOf(initialName) }
    AlertDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = onDismiss,
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(name)
                    onDismiss()
                },
            ) {
                Text(stringResource(I18nR.string.save))
            }
        },
    )
}
