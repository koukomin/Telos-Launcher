package de.mm20.launcher2.ui.launcher.search.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.DefaultToolbarAction
import de.mm20.launcher2.ui.locals.LocalFavoritesEnabled

@Composable
internal fun favoriteToolbarAction(
    viewModel: SearchableItemVM,
    onAction: (() -> Unit)? = null,
): DefaultToolbarAction? {
    if (!LocalFavoritesEnabled.current) return null

    val isPinned by viewModel.isPinned.collectAsState(false)
    return DefaultToolbarAction(
        label = stringResource(
            if (isPinned) I18nR.string.menu_favorites_unpin else I18nR.string.menu_favorites_pin,
        ),
        icon = if (isPinned) BaseR.drawable.star_24px_filled else BaseR.drawable.star_24px,
        action = {
            if (isPinned) viewModel.unpin() else viewModel.pin()
            onAction?.invoke()
        },
    )
}
