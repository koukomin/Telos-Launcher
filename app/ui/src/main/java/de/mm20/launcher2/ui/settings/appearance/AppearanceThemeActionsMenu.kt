package de.mm20.launcher2.ui.settings.appearance

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun AppearanceThemeControls(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    preview: @Composable () -> Unit,
) {
    AppearanceControlsRow(onOpenMenu = { onExpandedChange(true) }, preview = preview) {
        AppearanceThemeActionsMenu(
            expanded = expanded,
            onDismiss = { onExpandedChange(false) },
            onEdit = onEdit,
            onDuplicate = onDuplicate,
            onDelete = onDelete,
        )
    }
}

@Composable
internal fun BuiltInAppearanceThemeControls(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onDuplicate: () -> Unit,
    preview: @Composable () -> Unit,
) {
    AppearanceControlsRow(onOpenMenu = { onExpandedChange(true) }, preview = preview) {
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) }
        ) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShapes(),
            ) {
                DropdownMenuItem(
                    shape = MenuDefaults.standaloneItemShape,
                    leadingIcon = {
                        Icon(
                            painterResource(BaseR.drawable.content_copy_24px),
                            null
                        )
                    },
                    text = { Text(stringResource(I18nR.string.duplicate)) },
                    onClick = {
                        onDuplicate()
                        onExpandedChange(false)
                    }
                )
            }
        }
    }
}

@Composable
private fun AppearanceControlsRow(
    onOpenMenu: () -> Unit,
    preview: @Composable () -> Unit,
    menu: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
    ) {
        preview()
        IconButton(
            modifier = Modifier.padding(start = 12.dp),
            onClick = onOpenMenu) {
            Icon(painterResource(BaseR.drawable.more_vert_24px), stringResource(I18nR.string.action_more_actions))
        }
        menu()
    }
}

@Composable
private fun AppearanceThemeActionsMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        DropdownMenuGroup(
            shapes = MenuDefaults.groupShapes(),
        ) {
            DropdownMenuItem(
                shape = MenuDefaults.leadingItemShape,
                leadingIcon = {
                    Icon(
                        painterResource(BaseR.drawable.edit_24px),
                        null
                    )
                },
                text = { Text(stringResource(I18nR.string.edit)) },
                onClick = {
                    onEdit()
                    onDismiss()
                }
            )
            DropdownMenuItem(
                shape = MenuDefaults.middleItemShape,
                leadingIcon = {
                    Icon(
                        painterResource(BaseR.drawable.content_copy_24px),
                        null
                    )
                },
                text = { Text(stringResource(I18nR.string.duplicate)) },
                onClick = {
                    onDuplicate()
                    onDismiss()
                }
            )
            DropdownMenuItem(
                shape = MenuDefaults.trailingItemShape,
                leadingIcon = {
                    Icon(
                        painterResource(BaseR.drawable.delete_24px),
                        null
                    )
                },
                text = { Text(stringResource(I18nR.string.menu_delete)) },
                onClick = {
                    onDelete()
                    onDismiss()
                }
            )
        }
    }
}
