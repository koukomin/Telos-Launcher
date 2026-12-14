package de.mm20.launcher2.ui.settings.search
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.plugin.PluginType
import de.mm20.launcher2.preferences.SettingsLockMethod
import de.mm20.launcher2.preferences.protection.CustomPinChangeAuth
import de.mm20.launcher2.preferences.protection.AuthenticatedProtectionChange
import de.mm20.launcher2.preferences.protection.CustomPinState
import de.mm20.launcher2.preferences.protection.changeAuthentication
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.component.DismissableBottomSheet
import de.mm20.launcher2.ui.component.SmallMessage
import de.mm20.launcher2.ui.component.preferences.GuardedPreference
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.ListPreferenceItem
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.PreferenceWithSwitch
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.launcher.search.filters.SearchFilters
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.settings.apps.AppSearchSettingsRoute
import de.mm20.launcher2.ui.settings.calendarsearch.CalendarProviderSettingsRoute
import de.mm20.launcher2.ui.settings.calendarsearch.CalendarSearchSettingsRoute
import de.mm20.launcher2.ui.settings.contacts.ContactsSettingsRoute
import de.mm20.launcher2.ui.settings.favorites.FavoritesSettingsRoute
import de.mm20.launcher2.ui.settings.filesearch.FileSearchSettingsRoute
import de.mm20.launcher2.ui.settings.filterbar.FilterBarSettingsRoute
import de.mm20.launcher2.ui.settings.hiddenitems.HiddenItemsSettingsRoute
import de.mm20.launcher2.ui.settings.locations.LocationsSettingsRoute
import de.mm20.launcher2.ui.settings.protection.SettingsLockVM
import de.mm20.launcher2.ui.settings.protection.authenticateSettings
import de.mm20.launcher2.ui.settings.agents.AgentsSettingsRoute
import de.mm20.launcher2.ui.settings.searchactions.SearchActionsSettingsRoute
import de.mm20.launcher2.ui.settings.tags.TagsSettingsRoute
import de.mm20.launcher2.ui.settings.unitconverter.UnitConverterSettingsRoute
import de.mm20.launcher2.ui.settings.wikipedia.WikipediaSettingsRoute
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object SearchSettingsRoute : NavKey

@Composable
fun SearchSettingsScreen() {

    val viewModel: SearchSettingsScreenVM = viewModel()
    val lockViewModel: SettingsLockVM = viewModel()
    val context = LocalContext.current
    val activity = LocalContext.current as? FragmentActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    val promptTitle = stringResource(I18nR.string.settings_lock_prompt_title)
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    val backStack = LocalBackStack.current

    var showFilterEditor by remember { mutableStateOf(false) }
    var onUnlockAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var filterPromptPending by remember { mutableStateOf(false) }
    var filterAuthorizedState by remember { mutableStateOf<CustomPinState?>(null) }
    val filterPinState by lockViewModel.customPinState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        showFilterEditor = false
        filterAuthorizedState = null
        onUnlockAction = null
    }
    LaunchedEffect(filterPinState) {
        if (showFilterEditor && filterAuthorizedState != filterPinState) {
            showFilterEditor = false
            filterAuthorizedState = null
        }
    }

    val plugins by viewModel.plugins.collectAsStateWithLifecycle(null)
    val hasCalendarPlugins by remember { derivedStateOf { plugins?.any { it.plugin.type == PluginType.Calendar } } }
    val hasLocationPlugins by remember { derivedStateOf { plugins?.any { it.plugin.type == PluginType.LocationSearch } } }
    val hasContactPlugins by remember { derivedStateOf { plugins?.any { it.plugin.type == PluginType.ContactSearch } } }
    val isTasksAppInstalled by viewModel.isTasksAppInstalled.collectAsStateWithLifecycle()

    val hasAppShortcutsPermission by viewModel.hasAppShortcutPermission.collectAsStateWithLifecycle(
        null
    )
    val hasContactsPermission by viewModel.hasContactsPermission.collectAsStateWithLifecycle(null)
    val hasCalendarPermission by viewModel.hasCalendarPermission.collectAsStateWithLifecycle(null)
    val hasLocationPermission by viewModel.hasLocationPermission.collectAsStateWithLifecycle(null)

    val favorites by viewModel.favorites.collectAsStateWithLifecycle(null)
    val allApps by viewModel.allApps.collectAsStateWithLifecycle(null)
    val appShortcuts by viewModel.appShortcuts.collectAsStateWithLifecycle(null)
    val calendar by viewModel.calendarSearch.collectAsStateWithLifecycle(null)
    val reminders by viewModel.remindersSearch.collectAsStateWithLifecycle(null)
    val places by viewModel.placesSearch.collectAsStateWithLifecycle(null)
    val contacts by viewModel.contacts.collectAsStateWithLifecycle(null)
    val calculator by viewModel.calculator.collectAsStateWithLifecycle(null)
    val unitConverter by viewModel.unitConverter.collectAsStateWithLifecycle(null)
    val wikipedia by viewModel.wikipedia.collectAsStateWithLifecycle(null)
    val websites by viewModel.websites.collectAsStateWithLifecycle(null)
    val radioStations by viewModel.radioStationsInSearch.collectAsStateWithLifecycle(null)
    val tvChannels by viewModel.tvChannelsInSearch.collectAsStateWithLifecycle(null)
    val androidSettings by viewModel.searchAndroidSettings.collectAsStateWithLifecycle(null)
    val telosSettings by viewModel.searchTelosSettings.collectAsStateWithLifecycle(null)
    val telosAppSettings by viewModel.searchTelosAppSettings.collectAsStateWithLifecycle(null)


    val autoFocus by viewModel.autoFocus.collectAsStateWithLifecycle(null)
    val launchOnEnter by viewModel.launchOnEnter.collectAsStateWithLifecycle(null)
    val privateKeyboard by viewModel.privateKeyboard.collectAsStateWithLifecycle(null)
    val reverseSearchResults by viewModel.reverseSearchResults.collectAsStateWithLifecycle(null)
    val filterBar by viewModel.filterBar.collectAsStateWithLifecycle(null)

    PreferenceScreen(title = stringResource(I18nR.string.preference_screen_search)) {
        item {
            PreferenceCategory {
                PreferenceWithSwitch(
                    title = stringResource(I18nR.string.preference_search_favorites),
                    summary = stringResource(I18nR.string.preference_search_favorites_summary),
                    icon = BaseR.drawable.star_24px,
                    switchValue = favorites == true,
                    onSwitchChanged = {
                        viewModel.setFavorites(it)
                    },
                    onClick = {
                        backStack.add(FavoritesSettingsRoute)
                    }
                )
                PreferenceWithSwitch(
                    title = stringResource(I18nR.string.preference_search_apps),
                    summary = stringResource(I18nR.string.preference_search_apps_summary),
                    icon = BaseR.drawable.apps_24px,
                    switchValue = allApps == true,
                    onSwitchChanged = {
                        viewModel.setAllApps(it)
                    },
                    onClick = {
                        backStack.add(AppSearchSettingsRoute)
                    }
                )
            }
        }
        item {
            PreferenceCategory {

                Preference(
                    title = stringResource(I18nR.string.preference_search_files),
                    summary = stringResource(I18nR.string.preference_search_files_summary),
                    icon = BaseR.drawable.description_24px,
                    onClick = {
                        backStack.add(FileSearchSettingsRoute)
                    }
                )

                if (hasContactPlugins != false) {
                    Preference(
                        title = stringResource(I18nR.string.preference_search_contacts),
                        summary = stringResource(I18nR.string.preference_search_contacts_summary),
                        icon = BaseR.drawable.person_24px,
                        onClick = {
                            backStack.add(ContactsSettingsRoute)
                        },
                    )
                } else {
                    GuardedPreference(
                        locked = hasContactsPermission == false,
                        onUnlock = {
                            viewModel.requestContactsPermission(context as AppCompatActivity)
                        },
                        description = stringResource(I18nR.string.missing_permission_contact_search_settings),
                    ) {
                        PreferenceWithSwitch(
                            title = stringResource(I18nR.string.preference_search_contacts),
                            summary = stringResource(I18nR.string.preference_search_contacts_summary),
                            icon = BaseR.drawable.person_24px,
                            switchValue = contacts == true && hasContactsPermission == true,
                            onSwitchChanged = {
                                viewModel.setContacts(it)
                            },
                            onClick = {
                                backStack.add(ContactsSettingsRoute)
                            },
                            enabled = hasContactsPermission == true
                        )
                    }
                }

                if (hasCalendarPlugins != false || isTasksAppInstalled != false) {
                    Preference(
                        title = stringResource(I18nR.string.preference_search_calendar),
                        summary = stringResource(I18nR.string.preference_search_calendar_summary),
                        icon = BaseR.drawable.today_24px,
                        onClick = {
                            backStack.add(CalendarSearchSettingsRoute)
                        },
                    )
                } else {

                    GuardedPreference(
                        locked = hasCalendarPermission == false,
                        onUnlock = {
                            viewModel.requestCalendarPermission(context as AppCompatActivity)
                        },
                        description = stringResource(I18nR.string.missing_permission_calendar_search_settings),
                    ) {
                        PreferenceWithSwitch(
                            title = stringResource(I18nR.string.preference_search_calendar),
                            summary = stringResource(I18nR.string.preference_search_calendar_summary),
                            switchValue = calendar == true && hasCalendarPermission == true,
                            onSwitchChanged = {
                                viewModel.setCalendarSearch(it)
                            },
                            icon = BaseR.drawable.today_24px,
                            enabled = hasCalendarPermission == true,
                            onClick = {
                                backStack.add(CalendarProviderSettingsRoute(providerId = "local"))
                            }
                        )
                    }
                }

                SwitchPreference(
                    title = stringResource(I18nR.string.preference_search_reminders),
                    summary = stringResource(I18nR.string.preference_search_reminders_summary),
                    icon = BaseR.drawable.task_alt_24px,
                    value = reminders == true,
                    onValueChanged = { viewModel.setRemindersSearch(it) }
                )

                GuardedPreference(
                    locked = hasAppShortcutsPermission == false,
                    onUnlock = {
                        viewModel.requestAppShortcutsPermission(context as AppCompatActivity)
                    },
                    description = stringResource(
                        I18nR.string.missing_permission_appshortcuts_search_settings,
                        stringResource(BaseR.string.app_name),
                    ),
                ) {
                    SwitchPreference(
                        title = stringResource(I18nR.string.preference_search_appshortcuts),
                        summary = stringResource(I18nR.string.preference_search_appshortcuts_summary),
                        icon = BaseR.drawable.mobile_arrow_up_right_24px,
                        value = appShortcuts == true && hasAppShortcutsPermission == true,
                        onValueChanged = {
                            viewModel.setAppShortcuts(it)
                        },
                        enabled = hasAppShortcutsPermission == true
                    )
                }

                SwitchPreference(
                    title = stringResource(I18nR.string.preference_search_calculator),
                    summary = stringResource(I18nR.string.preference_search_calculator_summary),
                    icon = BaseR.drawable.calculate_24px,
                    value = calculator == true,
                    onValueChanged = {
                        viewModel.setCalculator(it)
                    }
                )

                PreferenceWithSwitch(
                    title = stringResource(I18nR.string.preference_search_unitconverter),
                    summary = stringResource(I18nR.string.preference_search_unitconverter_summary),
                    icon = BaseR.drawable.autorenew_24px,
                    switchValue = unitConverter == true,
                    onSwitchChanged = {
                        viewModel.setUnitConverter(it)
                    },
                    onClick = {
                        backStack.add(UnitConverterSettingsRoute)
                    }
                )

                PreferenceWithSwitch(
                    title = stringResource(I18nR.string.preference_search_wikipedia),
                    summary = stringResource(I18nR.string.preference_search_wikipedia_summary),
                    icon = BaseR.drawable.wikipedia,
                    switchValue = wikipedia == true,
                    onSwitchChanged = {
                        viewModel.setWikipedia(it)
                    },
                    onClick = {
                        backStack.add(WikipediaSettingsRoute)
                    }
                )

                SwitchPreference(
                    title = stringResource(I18nR.string.preference_search_websites),
                    summary = stringResource(I18nR.string.preference_search_websites_summary),
                    icon = BaseR.drawable.public_24px,
                    value = websites == true,
                    onValueChanged = {
                        viewModel.setWebsites(it)
                    }
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_search_android_settings),
                    summary = stringResource(I18nR.string.preference_search_android_settings_summary),
                    icon = BaseR.drawable.settings_24px,
                    value = androidSettings == true,
                    onValueChanged = { viewModel.setSearchAndroidSettings(it) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_search_telos_settings),
                    summary = stringResource(I18nR.string.preference_search_telos_settings_summary),
                    icon = BaseR.drawable.tune_24px,
                    value = telosSettings == true,
                    onValueChanged = { viewModel.setSearchTelosSettings(it) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_search_telos_app_settings),
                    summary = stringResource(I18nR.string.preference_search_telos_app_settings_summary),
                    icon = BaseR.drawable.apps_24px,
                    value = telosAppSettings == true,
                    onValueChanged = { viewModel.setSearchTelosAppSettings(it) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.au5_radiosearch_pref_title),
                    summary = stringResource(I18nR.string.au5_radiosearch_pref_summary),
                    icon = BaseR.drawable.music_note_24px,
                    value = radioStations == true,
                    onValueChanged = {
                        viewModel.setRadioStationsInSearch(it)
                    }
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.au12_tvsearch_pref_title),
                    summary = stringResource(I18nR.string.au12_tvsearch_pref_summary),
                    icon = BaseR.drawable.tv_24px,
                    value = tvChannels == true,
                    onValueChanged = {
                        viewModel.setTvChannelsInSearch(it)
                    }
                )
                GuardedPreference(
                    locked = hasLocationPermission == false,
                    onUnlock = {
                        viewModel.requestLocationPermission(context as AppCompatActivity)
                    },
                    description = stringResource(I18nR.string.missing_permission_location_search),
                ) {
                    if (hasLocationPlugins != false) {
                        Preference(
                            title = stringResource(I18nR.string.preference_search_locations),
                            summary = stringResource(I18nR.string.preference_search_locations_summary),
                            icon = BaseR.drawable.location_on_24px,
                            enabled = hasLocationPermission == true,
                            onClick = {
                                backStack.add(LocationsSettingsRoute)
                            }
                        )
                    } else {
                        PreferenceWithSwitch(
                            title = stringResource(I18nR.string.preference_search_locations),
                            summary = stringResource(I18nR.string.preference_search_locations_summary),
                            icon = BaseR.drawable.location_on_24px,
                            onClick = {
                                backStack.add(LocationsSettingsRoute)
                            },
                            switchValue = places == true,
                            onSwitchChanged = {
                                viewModel.setPlacesSearch(it)
                            },
                            enabled = hasLocationPermission == true,
                        )
                    }
                }

                Preference(
                    title = stringResource(I18nR.string.preference_screen_search_actions),
                    summary = stringResource(I18nR.string.preference_search_search_actions_summary),
                    icon = BaseR.drawable.arrow_outward_24px,
                    onClick = {
                        backStack.add(SearchActionsSettingsRoute)
                    }
                )
                Preference(
                    title = stringResource(I18nR.string.preference_screen_agents),
                    summary = stringResource(I18nR.string.preference_screen_agents_summary),
                    icon = BaseR.drawable.search_24px,
                    onClick = {
                        backStack.add(AgentsSettingsRoute)
                    }
                )
            }
        }
        item {
            PreferenceCategory {
                Preference(
                    title = stringResource(I18nR.string.preference_hidden_items),
                    summary = stringResource(I18nR.string.preference_hidden_items_summary),
                    icon = BaseR.drawable.visibility_off_24px,
                    onClick = {
                        backStack.add(HiddenItemsSettingsRoute)
                    }
                )
                Preference(
                    title = stringResource(I18nR.string.preference_screen_tags),
                    summary = stringResource(I18nR.string.preference_screen_tags_summary),
                    icon = BaseR.drawable.tag_24px,
                    onClick = {
                        backStack.add(TagsSettingsRoute)
                    }
                )
            }
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.preference_category_protection)) {
                val lockViewModel: SettingsLockVM = viewModel()
                val lockSettings by lockViewModel.lockSensitiveSettings.collectAsStateWithLifecycle()
                val lockMethod by lockViewModel.lockMethod.collectAsStateWithLifecycle()
                val useCustomLock by lockViewModel.useCustomLock.collectAsStateWithLifecycle()
                val customLockHashed by lockViewModel.customLockHashed.collectAsStateWithLifecycle()
                val customPinState by lockViewModel.customPinState.collectAsStateWithLifecycle()
                val latestCustomPinState by rememberUpdatedState(customPinState)
                val activity = LocalContext.current as? FragmentActivity
                val promptTitle = stringResource(I18nR.string.settings_lock_prompt_title)
                val scope = androidx.compose.runtime.rememberCoroutineScope()

                var onUnlockAction by remember { mutableStateOf<(() -> Unit)?>(null) }
                var showSetPinDialog by remember { mutableStateOf(false) }
                var authorizedPinChange by remember { mutableStateOf<de.mm20.launcher2.preferences.protection.CustomPinState?>(null) }
                var pinBusy by remember { mutableStateOf(false) }
                var pinError by remember { mutableStateOf<Int?>(null) }
                var devicePromptPending by remember { mutableStateOf(false) }
                var launcherPromptPending by remember { mutableStateOf(false) }

                fun commitProtectionChange(
                    snapshot: de.mm20.launcher2.preferences.protection.CustomPinState,
                    change: AuthenticatedProtectionChange,
                ) {
                    if (pinBusy) return
                    pinBusy = true
                    scope.launch {
                        try {
                            if (!lockViewModel.changeProtectionIfUnchanged(snapshot, change) && activity != null) {
                                android.widget.Toast.makeText(activity, I18nR.string.hc_failed_try_again, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            if (activity != null) android.widget.Toast.makeText(activity, I18nR.string.hc_failed_try_again, android.widget.Toast.LENGTH_SHORT).show()
                        } finally {
                            pinBusy = false
                        }
                    }
                }

                fun beginPinChange(snapshot: de.mm20.launcher2.preferences.protection.CustomPinState) {
                    if (!snapshot.settingsLocked || pinBusy || devicePromptPending) return
                    val openEditor = {
                        if (latestCustomPinState == snapshot) {
                            authorizedPinChange = snapshot
                            pinError = null
                            showSetPinDialog = true
                        }
                    }
                    when (snapshot.changeAuthentication()) {
                        CustomPinChangeAuth.ExistingPin -> onUnlockAction = openEditor
                        CustomPinChangeAuth.System -> if (activity != null) {
                            devicePromptPending = true
                            try {
                                authenticateSettings(activity, snapshot.method, promptTitle) { ok ->
                                    devicePromptPending = false
                                    if (ok) openEditor()
                                }
                            } catch (_: Exception) {
                                devicePromptPending = false
                            }
                        }
                        CustomPinChangeAuth.Unavailable -> Unit
                    }
                }

                onUnlockAction?.let { action ->
                    CustomPinActionDialog(action, isCurrent = { onUnlockAction === action }) {
                        if (onUnlockAction === action) { onUnlockAction = null; pinError = null }
                    }
                }

                if (showSetPinDialog) {
                    de.mm20.launcher2.ui.settings.protection.CustomLockDialog(
                        title = stringResource(I18nR.string.custom_lock_dialog_title),
                        confirmTitle = stringResource(I18nR.string.custom_lock_dialog_confirm_title),
                        onConfirm = { pin ->
                            val expected = authorizedPinChange
                            if (expected != null && !pinBusy) {
                                pinBusy = true
                                scope.launch {
                                    try {
                                        if (lockViewModel.setCustomLockIfUnchanged(pin, expected)) {
                                            showSetPinDialog = false
                                            authorizedPinChange = null
                                            pinError = null
                                        } else {
                                            pinError = I18nR.string.hc_failed_try_again
                                        }
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        pinError = I18nR.string.hc_failed_try_again
                                    } finally {
                                        pinBusy = false
                                    }
                                }
                            }
                        },
                        onDismiss = { showSetPinDialog = false; authorizedPinChange = null; pinError = null },
                        errorMessage = pinError?.let { stringResource(it) },
                        onPinChanged = { pinError = null },
                        busy = pinBusy,
                    )
                }

                SwitchPreference(
                    title = stringResource(I18nR.string.preference_lock_sensitive_settings),
                    summary = stringResource(I18nR.string.preference_lock_sensitive_settings_summary),
                    icon = BaseR.drawable.lock_24px,
                    value = lockSettings == true,
                    enabled = customPinState != null && !pinBusy && !devicePromptPending,
                    onValueChanged = { newValue ->
                        if (newValue) {
                            lockViewModel.setLockSensitiveSettings(true)
                        } else if (activity != null) {
                            val snapshot = customPinState
                            if (snapshot?.settingsLocked == true) {
                                val change = AuthenticatedProtectionChange.DisableSettingsLock
                                if (snapshot.usesCustomPin) {
                                    onUnlockAction = { commitProtectionChange(snapshot, change) }
                                } else {
                                    devicePromptPending = true
                                    try {
                                        authenticateSettings(activity, snapshot.method, promptTitle) { ok ->
                                            devicePromptPending = false
                                            if (ok) commitProtectionChange(snapshot, change)
                                        }
                                    } catch (_: Exception) { devicePromptPending = false }
                                }
                            }
                        }
                    }
                )
                AnimatedVisibility(lockSettings == true) {
                    Column {
                        SwitchPreference(
                            title = stringResource(I18nR.string.preference_use_custom_lock),
                            summary = stringResource(I18nR.string.preference_use_custom_lock_summary),
                            iconPadding = true,
                            value = useCustomLock == true,
                            enabled = customPinState != null && !pinBusy && !devicePromptPending,
                            onValueChanged = { use ->
                                if (use) {
                                    customPinState?.takeIf { !it.usesCustomPin }?.let(::beginPinChange)
                                } else if (activity != null) {
                                    customPinState?.takeIf { it.usesCustomPin }?.let { snapshot ->
                                        onUnlockAction = { commitProtectionChange(snapshot, AuthenticatedProtectionChange.DisableCustomPin) }
                                    }
                                }
                            }
                        )
                        if (useCustomLock != true) {
                            ListPreference(
                                title = stringResource(I18nR.string.preference_settings_lock_method),
                                iconPadding = true,
                                items = listOf(
                                    ListPreferenceItem(
                                        stringResource(I18nR.string.settings_lock_method_device_credential),
                                        SettingsLockMethod.DeviceCredential,
                                    ),
                                    ListPreferenceItem(
                                        stringResource(I18nR.string.settings_lock_method_biometrics_only),
                                        SettingsLockMethod.BiometricsOnly,
                                    ),
                                ),
                                value = lockMethod ?: SettingsLockMethod.DeviceCredential,
                                enabled = customPinState != null && !pinBusy && !devicePromptPending,
                                onValueChanged = { newMethod ->
                                    val snapshot = customPinState ?: return@ListPreference
                                    if (newMethod == snapshot.method || snapshot.usesCustomPin) return@ListPreference
                                    if (activity != null && !devicePromptPending) {
                                        devicePromptPending = true
                                        try {
                                            authenticateSettings(activity, snapshot.method, promptTitle) { ok ->
                                                devicePromptPending = false
                                                if (ok) commitProtectionChange(snapshot, AuthenticatedProtectionChange.SetMethod(newMethod))
                                            }
                                        } catch (_: Exception) { devicePromptPending = false }
                                    }
                                }
                            )
                        } else {
                            Preference(
                                title = stringResource(I18nR.string.preference_set_custom_lock),
                                summary = stringResource(if (customLockHashed != null) I18nR.string.custom_lock_pin_set else I18nR.string.custom_lock_no_pin),
                                iconPadding = true,
                                enabled = customPinState != null && !pinBusy && !devicePromptPending,
                                onClick = { customPinState?.takeIf { it.usesCustomPin }?.let(::beginPinChange) }
                            )
                        }
                    }
                }

                val lockLauncher by lockViewModel.lockLauncher.collectAsStateWithLifecycle()
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_lock_launcher),
                    summary = stringResource(
                        I18nR.string.preference_lock_launcher_summary,
                        stringResource(BaseR.string.app_name),
                    ),
                    icon = BaseR.drawable.lock_24px,
                    value = lockLauncher == true,
                    enabled = lockLauncher != null && lockMethod != null && !launcherPromptPending && (lockLauncher != true || activity != null),
                    onValueChanged = { newValue ->
                        if (newValue) {
                            lockViewModel.setLockLauncher(true)
                        } else if (lockLauncher == true && activity != null && !launcherPromptPending) {
                            val method = lockMethod
                            if (method != null) {
                                launcherPromptPending = true
                                try {
                                    authenticateSettings(activity, method, promptTitle) { ok ->
                                        if (!ok) launcherPromptPending = false else scope.launch {
                                            try {
                                                if (!lockViewModel.disableLauncherLockIfUnchanged(method)) {
                                                    android.widget.Toast.makeText(activity, I18nR.string.hc_failed_try_again, android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                                throw cancelled
                                            } catch (_: Exception) {
                                                android.widget.Toast.makeText(activity, I18nR.string.hc_failed_try_again, android.widget.Toast.LENGTH_SHORT).show()
                                            } finally {
                                                launcherPromptPending = false
                                            }
                                        }
                                    }
                                } catch (_: Exception) { launcherPromptPending = false }
                            }
                        }
                    }
                )
            }
        }
        item {
            PreferenceCategory {
                Preference(
                    title = stringResource(I18nR.string.preference_default_filter),
                    summary = stringResource(I18nR.string.preference_default_filter_summary),
                    icon = BaseR.drawable.filter_alt_24px,
                    enabled = filterPinState != null && !filterPromptPending,
                    onClick = {
                        if (!filterPromptPending && onUnlockAction == null) {
                            filterPromptPending = true
                            scope.launch {
                                val snapshot = try {
                                    lockViewModel.readCustomPinState()
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    filterPromptPending = false
                                    return@launch
                                }
                                if (!lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || lockViewModel.customPinState.value != snapshot) {
                                    filterPromptPending = false
                                    return@launch
                                }
                                val openIfCurrent = {
                                    filterPromptPending = true
                                    scope.launch {
                                        try {
                                            if (lockViewModel.readCustomPinState() == snapshot &&
                                                lockViewModel.customPinState.value == snapshot &&
                                                lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                                            ) {
                                                filterAuthorizedState = snapshot
                                                showFilterEditor = true
                                            }
                                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                            throw cancelled
                                        } catch (_: Exception) {
                                            // Remain closed if lock settings cannot be read.
                                        } finally {
                                            filterPromptPending = false
                                        }
                                    }
                                    Unit
                                }
                                when (searchFilterAccess(snapshot, activity != null)) {
                                    SearchFilterAccess.Open -> openIfCurrent()
                                    SearchFilterAccess.Pin -> {
                                        onUnlockAction = openIfCurrent
                                        filterPromptPending = false
                                    }
                                    SearchFilterAccess.System -> if (activity != null) {
                                        try {
                                            authenticateSettings(activity, snapshot.method, promptTitle) { ok ->
                                                if (ok) openIfCurrent() else filterPromptPending = false
                                            }
                                        } catch (_: Exception) {
                                            filterPromptPending = false
                                        }
                                    } else filterPromptPending = false
                                    SearchFilterAccess.Pending, SearchFilterAccess.Unavailable -> filterPromptPending = false
                                }
                            }
                        }
                    },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_filter_bar),
                    iconPadding = true,
                    summary = stringResource(I18nR.string.preference_filter_bar_summary),
                    value = filterBar == true,
                    onValueChanged = {
                        viewModel.setFilterBar(it)
                    }
                )
                AnimatedVisibility(filterBar == true) {
                    Preference(
                        title = stringResource(I18nR.string.preference_customize_filter_bar),
                        iconPadding = true,
                        summary = stringResource(I18nR.string.preference_customize_filter_bar_summary),
                        onClick = {
                            backStack.add(FilterBarSettingsRoute)
                        }
                    )
                }
            }
        }
        item {
            PreferenceCategory {
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_search_bar_auto_focus),
                    summary = stringResource(I18nR.string.preference_search_bar_auto_focus_summary),
                    icon = BaseR.drawable.keyboard_24px,
                    value = autoFocus == true,
                    onValueChanged = {
                        viewModel.setAutoFocus(it)
                    }
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_search_bar_launch_on_enter),
                    iconPadding = true,
                    summary = stringResource(I18nR.string.preference_search_bar_launch_on_enter_summary),
                    value = launchOnEnter == true,
                    onValueChanged = {
                        viewModel.setLaunchOnEnter(it)
                    }
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.preference_private_keyboard),
                    iconPadding = true,
                    summary = stringResource(I18nR.string.preference_private_keyboard_summary),
                    value = privateKeyboard == true,
                    onValueChanged = {
                        viewModel.setPrivateKeyboard(it)
                    }
                )
            }
        }
        item {
            PreferenceCategory {
                ListPreference(
                    title = stringResource(I18nR.string.preference_layout_search_results),
                    items = listOf(
                        stringResource(I18nR.string.search_results_order_top_down) to false,
                        stringResource(I18nR.string.search_results_order_bottom_up) to true,
                    ),
                    value = reverseSearchResults,
                    onValueChanged = {
                        if (it != null) viewModel.setReverseSearchResults(it)
                    },
                    icon = BaseR.drawable.sort_24px
                )
            }
        }
    }

    onUnlockAction?.let { action ->
        CustomPinActionDialog(action, isCurrent = { onUnlockAction === action }) { if (onUnlockAction === action) onUnlockAction = null }
    }

    DismissableBottomSheet(
        expanded = showFilterEditor && filterAuthorizedState != null && filterAuthorizedState == filterPinState,
        onDismissRequest = { showFilterEditor = false; filterAuthorizedState = null }) {
        val filters by viewModel.searchFilters.collectAsStateWithLifecycle()
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .navigationBarsPadding()
        ) {
            AnimatedVisibility(filters.allowNetwork) {
                SmallMessage(
                    modifier = Modifier.padding(bottom = 16.dp),
                    icon = BaseR.drawable.warning_24px,
                    text = stringResource(I18nR.string.filter_settings_network_warning)
                )
            }
            SearchFilters(
                filters = filters,
                onFiltersChange = {
                    viewModel.setSearchFilters(it)
                },
                settings = true,
            )
        }
    }

}
