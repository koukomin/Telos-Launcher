package de.mm20.launcher2.ui.settings.main

import de.mm20.launcher2.i18n.R as I18nR
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.ermis.PrivacyMailboxesRoute
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.settings.about.AboutSettingsRoute
import de.mm20.launcher2.ui.settings.appearance.AppearanceSettingsRoute
import de.mm20.launcher2.ui.settings.applock.AppLockSettingsRoute
import de.mm20.launcher2.ui.settings.backup.BackupSettingsRoute
import de.mm20.launcher2.ui.settings.contextprofiles.ContextProfilesSettingsRoute
import de.mm20.launcher2.ui.settings.debug.DebugSettingsRoute
import de.mm20.launcher2.ui.settings.dynamicisland.DynamicIslandSettingsRoute
import de.mm20.launcher2.ui.settings.floating.FloatingLauncherSettingsRoute
import de.mm20.launcher2.ui.settings.gestures.GesturesSettingsRoute
import de.mm20.launcher2.ui.settings.homescreen.HomescreenSettingsRoute
import de.mm20.launcher2.ui.settings.icons.IconsSettingsRoute
import de.mm20.launcher2.ui.settings.integrations.IntegrationsSettingsRoute
import de.mm20.launcher2.ui.settings.locale.LocaleSettingsRoute
import de.mm20.launcher2.ui.settings.performance.PerformanceSettingsRoute
import de.mm20.launcher2.ui.settings.plugins.PluginsSettingsRoute
import de.mm20.launcher2.ui.settings.search.SearchSettingsRoute
import de.mm20.launcher2.ui.settings.stealth.StealthCloakRoute
import de.mm20.launcher2.ui.settings.webapps.WebAppsSettingsRoute
import de.mm20.launcher2.ui.settings.workprofile.WorkProfileSettingsRoute
import de.mm20.launcher2.ui.system.SystemDashboardRoute
import kotlinx.serialization.Serializable

@Serializable
data object MainRoute: NavKey

private data class SettingItem(
    val icon: Int,
    val titleRes: Int,
    val summaryRes: Int,
    val route: NavKey
)

private data class SettingGroup(
    val titleRes: Int,
    val items: List<SettingItem>
)

/**
 * Search synonyms (EN/EL) for settings that live one level below the main
 * screen, so e.g. "font", "freeze" or "wallpaper" find the right category
 * even when the category title does not contain the word.
 */
private fun settingKeywords(titleRes: Int): String = when (titleRes) {
    I18nR.string.preference_screen_appearance ->
        "theme wallpaper font size scale color dark light θέμα ταπετσαρία γραμματοσειρά μέγεθος χρώμα σκούρο"
    I18nR.string.preference_screen_homescreen ->
        "dock grid columns rows widgets clock αρχική οθόνη πλέγμα στήλες γραμμές ρολόι"
    I18nR.string.preference_screen_icons ->
        "icon pack shape badge grid list drawer dock background εικονίδια πακέτο σχήμα πλέγμα λίστα συρτάρι φόντο"
    I18nR.string.preference_screen_search ->
        "search engine sources web contacts files wikipedia apps αναζήτηση πηγές επαφές αρχεία εφαρμογές"
    I18nR.string.preference_screen_gestures ->
        "swipe double tap pinch shutter χειρονομίες σάρωση"
    I18nR.string.preference_screen_app_lock ->
        "lock pin fingerprint biometric κλείδωμα δακτυλικό αποτύπωμα"
    I18nR.string.preference_screen_performance ->
        "animation battery freeze haptics vibration απόδοση μπαταρία πάγωμα δόνηση κίνηση"
    I18nR.string.preference_screen_backup ->
        "backup restore export import αντίγραφο επαναφορά εξαγωγή εισαγωγή"
    I18nR.string.preference_screen_locale ->
        "language locale γλώσσα"
    I18nR.string.preference_screen_work_profile ->
        "work profile private space επαγγελματικό προφίλ ιδιωτικός χώρος"
    I18nR.string.preference_screen_integrations ->
        "shizuku root accessibility ενσωματώσεις προσβασιμότητα"
    I18nR.string.preference_screen_dynamic_island ->
        "island notch notification δυναμικό νησί ειδοποιήσεις"
    I18nR.string.preference_screen_floating_launcher ->
        "floating bubble overlay πλωτό παράθυρο"
    I18nR.string.preference_screen_web_app_shortcuts ->
        "web app pwa browser ιστοσελίδες συντομεύσεις"
    I18nR.string.telos_system_label ->
        "system battery storage network σύστημα μπαταρία αποθήκευση δίκτυο"
    I18nR.string.stealth_cloak_title ->
        "stealth cloak hide disguise developer options adb shizuku απόκρυψη μεταμφίεση"
    I18nR.string.preference_screen_context_profiles ->
        "context profile location time wifi προφίλ τοποθεσία ώρα"
    I18nR.string.preference_screen_plugins ->
        "plugin extension πρόσθετα επεκτάσεις"
    I18nR.string.privacy_mailboxes_title ->
        "mail email inbox privacy αλληλογραφία εισερχόμενα ιδιωτικότητα"
    I18nR.string.preference_screen_debug ->
        "debug log crash report αποσφαλμάτωση καταγραφή"
    I18nR.string.preference_screen_about ->
        "about version license πληροφορίες έκδοση άδεια"
    else -> ""
}

@Composable
fun MainSettingsScreen() {
    val backStack = LocalBackStack.current
    val queryState = androidx.compose.foundation.text.input.rememberTextFieldState()
    val query = queryState.text.toString()

    val groups = remember { listOf(
        SettingGroup(
            titleRes = I18nR.string.preference_screen_appearance,
            items = listOf(
                SettingItem(BaseR.drawable.palette_24px, I18nR.string.preference_screen_appearance, I18nR.string.preference_screen_appearance_summary, AppearanceSettingsRoute),
                SettingItem(BaseR.drawable.home_24px, I18nR.string.preference_screen_homescreen, I18nR.string.preference_screen_homescreen_summary, HomescreenSettingsRoute),
                SettingItem(BaseR.drawable.apps_24px, I18nR.string.preference_screen_icons, I18nR.string.preference_screen_icons_summary, IconsSettingsRoute),
                SettingItem(BaseR.drawable.timer_24px, I18nR.string.preference_screen_dynamic_island, I18nR.string.preference_screen_dynamic_island_summary, DynamicIslandSettingsRoute),
            )
        ),
        SettingGroup(
            titleRes = I18nR.string.preference_screen_search,
            items = listOf(
                SettingItem(BaseR.drawable.search_24px, I18nR.string.preference_screen_search, I18nR.string.preference_screen_search_summary, SearchSettingsRoute),
            )
        ),
        SettingGroup(
            titleRes = I18nR.string.preference_screen_gestures,
            items = listOf(
                SettingItem(BaseR.drawable.gesture_24px, I18nR.string.preference_screen_gestures, I18nR.string.preference_screen_gestures_summary, GesturesSettingsRoute),
                SettingItem(BaseR.drawable.widgets_24px, I18nR.string.preference_screen_floating_launcher, I18nR.string.preference_screen_floating_launcher_summary, FloatingLauncherSettingsRoute),
                SettingItem(BaseR.drawable.language_24px, I18nR.string.preference_screen_web_app_shortcuts, I18nR.string.preference_screen_web_app_shortcuts_summary, WebAppsSettingsRoute),
            )
        ),
        SettingGroup(
            titleRes = I18nR.string.telos_system_label,
            items = listOf(
                SettingItem(BaseR.drawable.settings_24px, I18nR.string.telos_system_label, I18nR.string.telos_system_help_desc, SystemDashboardRoute()),
                SettingItem(BaseR.drawable.lock_24px, I18nR.string.preference_screen_app_lock, I18nR.string.preference_screen_app_lock_summary, AppLockSettingsRoute),
                SettingItem(BaseR.drawable.encrypted_24px, I18nR.string.stealth_cloak_title, I18nR.string.stealth_cloak_summary, StealthCloakRoute),
                SettingItem(BaseR.drawable.speed_24px, I18nR.string.preference_screen_performance, I18nR.string.preference_screen_performance_summary, PerformanceSettingsRoute),
                SettingItem(BaseR.drawable.dashboard_2_24px, I18nR.string.preference_screen_context_profiles, I18nR.string.preference_screen_context_profiles_summary, ContextProfilesSettingsRoute),
                SettingItem(BaseR.drawable.enterprise_24px, I18nR.string.preference_screen_work_profile, I18nR.string.preference_screen_work_profile_summary, WorkProfileSettingsRoute),
                SettingItem(BaseR.drawable.settings_backup_restore_24px, I18nR.string.preference_screen_backup, I18nR.string.preference_screen_backup_summary, BackupSettingsRoute),
                SettingItem(BaseR.drawable.extension_24px, I18nR.string.preference_screen_plugins, I18nR.string.preference_screen_plugins_summary, PluginsSettingsRoute),
                SettingItem(BaseR.drawable.power_24px, I18nR.string.preference_screen_integrations, I18nR.string.preference_screen_integrations_summary, IntegrationsSettingsRoute),
                SettingItem(BaseR.drawable.mail_24px, I18nR.string.privacy_mailboxes_title, I18nR.string.privacy_mailboxes_summary, PrivacyMailboxesRoute),
                SettingItem(BaseR.drawable.translate_24px, I18nR.string.preference_screen_locale, I18nR.string.preference_screen_locale_summary, LocaleSettingsRoute),
                SettingItem(BaseR.drawable.bug_report_24px, I18nR.string.preference_screen_debug, I18nR.string.preference_screen_debug_summary, DebugSettingsRoute),
            )
        ),
        SettingGroup(
            titleRes = I18nR.string.preference_screen_about,
            items = listOf(
                SettingItem(BaseR.drawable.info_24px, I18nR.string.preference_screen_about, I18nR.string.preference_screen_about_summary, AboutSettingsRoute)
            )
        )
    ) }

    val normalizedQuery = query.trim()
    val matchingGroups = groups.map { group ->
        group to group.items.filter { item ->
            settingsSearchMatches(
                normalizedQuery,
                listOf(
                    stringResource(item.titleRes),
                    stringResource(item.summaryRes),
                    stringResource(group.titleRes),
                    settingKeywords(item.titleRes),
                ),
            )
        }
    }
    val hasAnyMatches = matchingGroups.any { it.second.isNotEmpty() }

    PreferenceScreen(
        title = stringResource(I18nR.string.settings),
    ) {
        item {
            OutlinedTextField(
                state = queryState,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                placeholder = { Text(stringResource(I18nR.string.search_bar_placeholder)) },
                label = { Text(stringResource(I18nR.string.bnext_settings_search_label)) },
                leadingIcon = { Icon(painterResource(BaseR.drawable.search_24px), contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        TextButton(onClick = { queryState.edit { replace(0, length, "") } }) {
                            Text(stringResource(I18nR.string.ts_clear))
                        }
                    }
                } else null,
                lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
            )
        }
        if (!hasAnyMatches && query.isNotBlank()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(BaseR.drawable.search_24px),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(I18nR.string.bnext_settings_no_results, normalizedQuery),
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        for ((group, matchingItems) in matchingGroups) {
            if (matchingItems.isNotEmpty()) {
                item {
                    PreferenceCategory(
                        title = stringResource(group.titleRes)
                    ) {
                        for (item in matchingItems) {
                            Preference(
                                icon = item.icon,
                                title = stringResource(id = item.titleRes),
                                summary = stringResource(id = item.summaryRes),
                                onClick = {
                                    // Guard against double taps pushing the same screen twice.
                                    if (backStack.lastOrNull() != item.route) backStack.add(item.route)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
