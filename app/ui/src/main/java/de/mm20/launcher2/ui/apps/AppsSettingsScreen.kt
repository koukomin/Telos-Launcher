package de.mm20.launcher2.ui.apps

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.TelosTabLockSpec
import de.mm20.launcher2.ui.component.preferences.telosAppStandardSettingsItems
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.settings.freeze.FreezeSettingsRoute
import kotlinx.serialization.Serializable

@Serializable
data object AppsSettingsRoute : NavKey

@Composable
fun AppsSettingsScreen() {
    val backStack = LocalBackStack.current
    PreferenceScreen(
        title = stringResource(I18nR.string.hc_apps),
    ) {
        telosAppStandardSettingsItems(
            fontAppKey = "apps",
            lockAppId = "apps",
            tabLocks = {
                listOf(
                    TelosTabLockSpec(
                        tabId = "apps:work",
                        title = stringResource(I18nR.string.apps_profile_work),
                    ),
                    TelosTabLockSpec(
                        tabId = "apps:private",
                        title = stringResource(I18nR.string.apps_profile_private),
                    ),
                    TelosTabLockSpec(
                        tabId = "apps:clone",
                        title = stringResource(I18nR.string.apps_profile_clone),
                    ),
                )
            },
        )
        item(key = "apps_freeze_settings") {
            PreferenceCategory(
                title = stringResource(I18nR.string.preference_screen_freeze),
            ) {
                Preference(
                    title = stringResource(I18nR.string.preference_screen_freeze),
                    summary = stringResource(I18nR.string.preference_freeze_dashboard_summary),
                    icon = BaseR.drawable.ac_unit_24px,
                    onClick = { backStack.add(FreezeSettingsRoute) },
                )
            }
        }
    }
}
