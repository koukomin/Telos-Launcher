package de.mm20.launcher2.ui.settings.cloud

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.preferences.SwitchPreference

@Composable
internal fun CloudFileSearchPreference(
    userName: String,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
) {
    SwitchPreference(
        title = stringResource(I18nR.string.plugin_type_filesearch),
        summary = stringResource(
            I18nR.string.preference_search_cloud_summary,
            userName
        ),
        value = enabled,
        onValueChanged = onEnabledChange,
        iconPadding = false,
    )
}
