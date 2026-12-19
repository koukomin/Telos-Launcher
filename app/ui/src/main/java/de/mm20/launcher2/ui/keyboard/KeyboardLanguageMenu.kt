package de.mm20.launcher2.ui.keyboard

import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun KeyboardLanguageMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onSelect: (KeyboardLanguage) -> Unit,
    onPickSystemKeyboard: () -> Unit,
) {
    TelosDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.heightIn(max = 240.dp),
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(I18nR.string.keyboard_choose_action)) },
            onClick = { onDismiss(); onPickSystemKeyboard() },
        )
        KeyboardLanguage.entries.forEach { language ->
            DropdownMenuItem(
                text = {
                    if (language.hasDirectLayout) Text(language.label)
                    else Text("${language.label} · ${stringResource(I18nR.string.keyboard_choose_action)}")
                },
                onClick = {
                    onDismiss()
                    if (language.hasDirectLayout) onSelect(language) else onPickSystemKeyboard()
                },
            )
        }
    }
}
