package de.mm20.launcher2.ui.settings.template

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.component.preferences.telosAppStandardSettingsItems
import de.mm20.launcher2.ui.component.scaffold.TelosAppScaffold

/**
 * Standard Cyber-Tech Virtual App Root Screen Template for AI Agents.
 *
 * - Automatically wraps in [de.mm20.launcher2.ui.component.VirtualAppWindow] once.
 * - Automatically adapts top bar height for short landscape (`< 480dp`) and `2.0x` font scales.
 * - Automatically hides root Back arrow when embedded on a horizontal Launcher page.
 * - Sets `LocalTelosChromeOwner provides true` so embedded child tabs never draw duplicate headers.
 */
@Composable
fun TemplateVirtualAppScreen(
    onOpenSettings: () -> Unit,
) {
    TelosAppScaffold(
        title = stringResource(I18nR.string.preference_search_apps),
        appKey = "template",
        onOpenSettings = onOpenSettings,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
        ) {
            Text(stringResource(I18nR.string.preference_search_apps))
        }
    }
}

/**
 * Standard Cyber-Tech Virtual App Settings Screen Template for AI Agents.
 *
 * Always use [PreferenceScreen] + [telosAppStandardSettingsItems] (never custom Scaffolds or
 * dialogs for Virtual App settings).
 */
@Composable
fun TemplateSettingsScreen(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
) {
    PreferenceScreen(
        title = stringResource(I18nR.string.settings),
    ) {
        telosAppStandardSettingsItems(fontAppKey = "template")
        item {
            PreferenceCategory(
                title = stringResource(I18nR.string.preference_search_apps),
            ) {
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_search_apps),
                    summary = stringResource(I18nR.string.preference_search_apps_summary),
                    value = enabled,
                    onValueChanged = onEnabledChange,
                )
            }
        }
    }
}
