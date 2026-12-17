package de.mm20.launcher2.ui.launcher.sheets

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

@Composable
internal fun <T> TagPickerMenu(
    expanded: Boolean,
    availableTags: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    onCreate: () -> Unit,
    onDismiss: () -> Unit,
    spaceBeforeCreateWhenEmpty: Boolean = false,
) {
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        if (availableTags.isNotEmpty()) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(0, 2),
            ) {
                for ((i, tag) in availableTags.withIndex()) {
                    DropdownMenuItem(
                        shape = if (availableTags.size == 1) MenuDefaults.standaloneItemShape
                        else when (i) {
                            0 -> MenuDefaults.leadingItemShape
                            availableTags.lastIndex -> MenuDefaults.trailingItemShape
                            else -> MenuDefaults.middleItemShape
                        },
                        leadingIcon = {
                            Icon(
                                painterResource(BaseR.drawable.tag_24px),
                                null
                            )
                        },
                        text = { Text(label(tag)) },
                        onClick = {
                            onSelect(tag)
                            onDismiss()
                        })
                }
            }
        }
        if (availableTags.isNotEmpty() || spaceBeforeCreateWhenEmpty) {
            Spacer(modifier = Modifier.height(MenuDefaults.GroupSpacing))
        }
        DropdownMenuGroup(
            shapes = MenuDefaults.groupShape(
                if (availableTags.isEmpty()) 0 else 1,
                if (availableTags.isEmpty()) 1 else 2,
            )
        ) {
            DropdownMenuItem(
                shape = MenuDefaults.standaloneItemShape,
                leadingIcon = {
                    Icon(painterResource(BaseR.drawable.add_24px), null)
                },
                text = {
                    Text(
                        stringResource(I18nR.string.edit_favorites_dialog_new_tag),
                    )
                },
                onClick = {
                    onCreate()
                    onDismiss()
                }
            )
        }
    }
}
