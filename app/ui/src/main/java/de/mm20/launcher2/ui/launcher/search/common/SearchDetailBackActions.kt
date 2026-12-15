package de.mm20.launcher2.ui.launcher.search.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.DefaultToolbarAction
import de.mm20.launcher2.ui.component.ToolbarAction

@Composable
internal fun searchDetailBackActions(onBack: (() -> Unit)?): List<ToolbarAction> {
    if (onBack == null) return emptyList()
    return listOf(
        DefaultToolbarAction(
            label = stringResource(id = I18nR.string.menu_back),
            icon = BaseR.drawable.arrow_back_24px,
            action = onBack,
        ),
    )
}
