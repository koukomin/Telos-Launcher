package de.mm20.launcher2.ui.launcher.search.shortcut
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.search.AppShortcut
import de.mm20.launcher2.ui.component.MissingPermissionBanner
import de.mm20.launcher2.ui.launcher.search.common.ShowAllButton
import de.mm20.launcher2.ui.launcher.search.common.list.ListItem
import de.mm20.launcher2.ui.launcher.search.common.list.ListResults
import kotlin.math.min
import kotlinx.collections.immutable.ImmutableList

fun LazyListScope.ShortcutResults(
    shortcuts: ImmutableList<AppShortcut>,
    missingPermission: Boolean,
    onPermissionRequest: () -> Unit,
    onPermissionRequestRejected: () -> Unit,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    highlightedItem: AppShortcut?,
    reverse: Boolean,
    truncate: Boolean,
    onShowAll: () -> Unit,
) {
    ListResults(
        items = shortcuts.subList(0, if (truncate) min(5, shortcuts.size) else shortcuts.size),
        key = "shortcut",
        reverse = reverse,
        selectedIndex = selectedIndex,
        itemContent = { shortcut, showDetails, index ->
            ListItem(
                modifier = Modifier
                    .fillMaxWidth(),
                item = shortcut,
                showDetails = showDetails,
                onShowDetails = { onSelect(if (it) index else -1) },
                highlight = highlightedItem?.key == shortcut.key
            )
        },
        before = if (missingPermission) {
            {
                MissingPermissionBanner(
                    modifier = Modifier.padding(8.dp),
                    text = stringResource(
                        I18nR.string.missing_permission_appshortcuts_search,
                        stringResource(BaseR.string.app_name)
                    ),
                    onClick = onPermissionRequest,
                    secondaryAction = {
                        OutlinedButton(onClick = onPermissionRequestRejected) {
                            Text(
                                stringResource(I18nR.string.turn_off),
                            )
                        }
                    }
                )
            }
        } else null,
        after = if (truncate && shortcuts.size > 5) {
            {
                ShowAllButton(onShowAll = onShowAll)
            }
        } else null
    )
}