package de.mm20.launcher2.ui.component.preferences

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.PerAppFontScaleSetting

@Immutable
data class TelosTabLockSpec(
    val tabId: String,
    val title: String,
)

/**
 * Standardized Appearance (Per-App Font Scale) and Security (App Lock & Per-Tab Lock)
 * preference items shared across all Virtual App settings screens.
 */
fun LazyListScope.telosAppStandardSettingsItems(
    fontAppKey: String? = null,
    lockAppId: String? = fontAppKey,
    tabLocks: @Composable () -> List<TelosTabLockSpec> = { emptyList() },
) {
    if (!fontAppKey.isNullOrBlank()) {
        item(key = "telos_std_appearance_$fontAppKey") {
            PreferenceCategory(
                title = stringResource(I18nR.string.telos_settings_appearance_category),
            ) {
                PerAppFontScaleSetting(appKey = fontAppKey)
            }
        }
    }
    if (!lockAppId.isNullOrBlank()) {
        item(key = "telos_std_security_$lockAppId") {
            val resolvedTabLocks = tabLocks()
            PreferenceCategory(
                title = stringResource(I18nR.string.telos_settings_security_category),
            ) {
                VirtualAppLockPreference(appId = lockAppId)
                resolvedTabLocks.forEach { spec ->
                    VirtualAppTabLockPreference(
                        tabId = spec.tabId,
                        title = spec.title,
                    )
                }
            }
        }
    }
}
