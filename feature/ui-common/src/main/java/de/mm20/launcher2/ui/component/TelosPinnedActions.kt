package de.mm20.launcher2.ui.component

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

/** Optional shortcuts for screens whose existing actions live in an overflow menu. */
@Composable
fun TelosPinnedActions(
    key: String,
    actions: List<TelosHudAction>,
    editing: Boolean,
    onDismiss: () -> Unit,
) {
    val controller = rememberPinnedActionController(key)
    val ids = actions.map { it.id }
    val pins = controller.state.ids
    val pinned = controller.ordered(ids).mapNotNull { id -> actions.firstOrNull { it.id == id } }
    val orderedActions = pinned + actions.filter { it.id !in pins }
    if (pinned.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            pinned.forEach { action ->
                TelosHudIcon(action.selected, action.onClick, action.icon, action.label, action.accent)
            }
        }
    }
    if (editing) {
        TelosDialog(
            scrollableBody = false,
            onDismissRequest = onDismiss,
            containerColor = virtualAppPopup(),
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.action_more_actions)) } },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    orderedActions.forEach { action ->
                        val isPinned = action.id in pins
                        val pinLabel = stringResource(if (isPinned) I18nR.string.menu_favorites_unpin else I18nR.string.notes_pin)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(action.label, Modifier.weight(1f))
                            IconButton(onClick = {
                                controller.toggle(action.id, ids)
                            }) {
                                Icon(
                                    painterResource(if (isPinned) BaseR.drawable.star_24px_filled else BaseR.drawable.star_24px_outlined),
                                    contentDescription = "$pinLabel: ${action.label}",
                                )
                            }
                        }
                        if (isPinned) PinnedActionMoveButtons(controller, action, ids)
                    }
                }
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_close)) } },
            dismissButton = { TextButton(onClick = { controller.reset() }, enabled = pins.isNotEmpty()) { Text(stringResource(I18nR.string.pdft_reset)) } },
        )
    }
}
