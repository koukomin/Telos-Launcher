package de.mm20.launcher2.ui.launcher.search
import de.mm20.launcher2.i18n.R as I18nR

import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.FragmentActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.preferences.SettingsLockMethod
import de.mm20.launcher2.preferences.applock.AppLockSettings
import de.mm20.launcher2.profiles.Profile
import de.mm20.launcher2.search.AppShortcut
import de.mm20.launcher2.search.Application
import de.mm20.launcher2.search.Article
import de.mm20.launcher2.search.CalendarEvent
import de.mm20.launcher2.search.Contact
import de.mm20.launcher2.search.File
import de.mm20.launcher2.search.Location
import de.mm20.launcher2.search.WebAppShortcut
import de.mm20.launcher2.search.Website
import de.mm20.launcher2.ui.component.LauncherCard
import de.mm20.launcher2.ui.component.SearchEmptyState
import de.mm20.launcher2.ui.launcher.search.appmanagement.FossUpdateResults
import de.mm20.launcher2.ui.launcher.search.apps.AppResults
import de.mm20.launcher2.ui.launcher.search.calculator.CalculatorResults
import de.mm20.launcher2.ui.launcher.search.notes.NoteResults
import de.mm20.launcher2.ui.launcher.search.radio.RadioResults
import de.mm20.launcher2.ui.launcher.search.tv.TvResults
import de.mm20.launcher2.ui.launcher.search.calendar.CalendarResults
import de.mm20.launcher2.ui.launcher.search.contacts.ContactResults
import de.mm20.launcher2.ui.launcher.search.favorites.SearchFavorites
import de.mm20.launcher2.ui.launcher.search.favorites.SearchFavoritesVM
import de.mm20.launcher2.ui.launcher.search.files.FileResults
import de.mm20.launcher2.ui.launcher.search.filters.SearchFilters
import de.mm20.launcher2.ui.launcher.search.location.LocationResults

import de.mm20.launcher2.ui.launcher.search.shortcut.ShortcutResults
import de.mm20.launcher2.ui.launcher.search.unitconverter.UnitConverterResults
import de.mm20.launcher2.ui.launcher.search.webappshortcut.WebAppShortcutResults
import de.mm20.launcher2.ui.launcher.search.website.WebsiteResults
import de.mm20.launcher2.ui.launcher.search.wikipedia.ArticleResults
import de.mm20.launcher2.ui.launcher.search.settings.SettingsSearchResults
import kotlinx.collections.immutable.toImmutableList
import de.mm20.launcher2.ui.launcher.sheets.HiddenItemsSheet
import de.mm20.launcher2.ui.launcher.sheets.LocalBottomSheetManager
import de.mm20.launcher2.ui.locals.LocalGridSettings
import de.mm20.launcher2.ui.settings.protection.authenticateSettings
import de.mm20.launcher2.ui.settings.protection.canAuthenticateSettings
import de.mm20.launcher2.ui.theme.transparency.transparency
import org.koin.compose.koinInject
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchColumn(
    modifier: Modifier = Modifier,
    paddingValues: PaddingValues = PaddingValues(0.dp),
    state: LazyListState = rememberLazyListState(),
    reverse: Boolean = false,
    userScrollEnabled: Boolean = true,
    onHideKeyboard: () -> Unit = {},
) {

    val columns = LocalGridSettings.current.columnCount
    val showList = LocalGridSettings.current.showList
    val context = LocalContext.current

    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    var indexHasFocus by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(state.isScrollInProgress) {
        if (state.isScrollInProgress) {
            if (!indexHasFocus) focusManager.clearFocus()
            keyboardController?.hide()
            onHideKeyboard()
        }
    }

    val viewModel: SearchVM = viewModel()

    val favoritesVM: SearchFavoritesVM = viewModel()
    val favoritesFlow by favoritesVM.favorites.collectAsStateWithLifecycle(emptyList())
    val favorites = remember(favoritesFlow) { favoritesFlow.toImmutableList() }

    val hideFavs by viewModel.hideFavorites
    val favoritesEnabled by viewModel.favoritesEnabled.collectAsStateWithLifecycle(false)
    val allAppsEnabled by viewModel.allAppsEnabled.collectAsStateWithLifecycle(false)

    // Immutable snapshots at the UI boundary: the ViewModel mutates
    // SnapshotStateLists in place, but downstream sections receive a stable
    // ImmutableList that only changes identity when the contents change.
    val apps = remember(viewModel.appResults.toList()) { viewModel.appResults.toImmutableList() }
    val workApps = remember(viewModel.workAppResults.toList()) { viewModel.workAppResults.toImmutableList() }
    val privateApps = remember(viewModel.privateSpaceAppResults.toList()) {
        viewModel.privateSpaceAppResults.toImmutableList()
    }
    val profiles by viewModel.visibleProfiles.collectAsStateWithLifecycle(emptyList())
    val profileStates by viewModel.profileStates.collectAsStateWithLifecycle(emptyList())

    // Same immutable-snapshot boundary for every other search source.
    val appShortcuts = remember(viewModel.appShortcutResults.toList()) { viewModel.appShortcutResults.toImmutableList() }
    val contacts = remember(viewModel.contactResults.toList()) { viewModel.contactResults.toImmutableList() }
    val files = remember(viewModel.fileResults.toList()) { viewModel.fileResults.toImmutableList() }
    val documents = remember(viewModel.documentResults.toList()) { viewModel.documentResults.toImmutableList() }
    val images = remember(viewModel.imageResults.toList()) { viewModel.imageResults.toImmutableList() }
    val video = remember(viewModel.videoResults.toList()) { viewModel.videoResults.toImmutableList() }
    val music = remember(viewModel.musicResults.toList()) { viewModel.musicResults.toImmutableList() }
    val events = remember(viewModel.calendarResults.toList()) { viewModel.calendarResults.toImmutableList() }
    val reminders = remember(viewModel.reminderResults.toList()) { viewModel.reminderResults.toImmutableList() }
    val unitConverter = remember(viewModel.unitConverterResults.toList()) { viewModel.unitConverterResults.toImmutableList() }
    val calculator = remember(viewModel.calculatorResults.toList()) { viewModel.calculatorResults.toImmutableList() }
    val wikipedia = remember(viewModel.articleResults.toList()) { viewModel.articleResults.toImmutableList() }
    val locations = remember(viewModel.locationResults.toList()) { viewModel.locationResults.toImmutableList() }
    val website = remember(viewModel.websiteResults.toList()) { viewModel.websiteResults.toImmutableList() }
    val settingsSearch = remember(viewModel.settingsResults.toList()) { viewModel.settingsResults.toImmutableList() }
    val webAppShortcuts = remember(viewModel.webAppShortcutResults.toList()) { viewModel.webAppShortcutResults.toImmutableList() }
    val hiddenResults = remember(viewModel.hiddenResults.toList()) { viewModel.hiddenResults.toImmutableList() }
    val updateResults = remember(viewModel.updateResults.toList()) { viewModel.updateResults.toImmutableList() }
    val notes = remember(viewModel.noteResults.toList()) { viewModel.noteResults.toImmutableList() }
    val radio = remember(viewModel.radioResults.toList()) { viewModel.radioResults.toImmutableList() }
    val tv = remember(viewModel.tvResults.toList()) { viewModel.tvResults.toImmutableList() }

    val bestMatch by viewModel.bestMatch

    val query by viewModel.searchQuery
    val isSearchEmpty by viewModel.isSearchEmpty
    // A query is "settled" once it stops changing; until then an empty result
    // list means "still searching", not "no results".
    var settledQuery by remember { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (query.isEmpty()) {
            settledQuery = query
        } else {
            delay(400)
            settledQuery = query
        }
    }
    val missingCalendarPermission by viewModel.missingCalendarPermission.collectAsStateWithLifecycle(false)
    val missingShortcutsPermission by viewModel.missingAppShortcutPermission.collectAsStateWithLifecycle(false)
    val missingContactsPermission by viewModel.missingContactsPermission.collectAsStateWithLifecycle(false)
    val missingLocationPermission by viewModel.missingLocationPermission.collectAsStateWithLifecycle(false)
    val missingFilesPermission by viewModel.missingFilesPermission.collectAsStateWithLifecycle(false)
    val hasProfilesPermission by viewModel.hasProfilesPermission.collectAsStateWithLifecycle(false)

    val appLockSettings: AppLockSettings = koinInject()
    val lockWorkProfileToggle by appLockSettings.lockWorkProfileToggle.collectAsStateWithLifecycle(false)
    val appLockMethod by appLockSettings.lockMethod.collectAsStateWithLifecycle(SettingsLockMethod.DeviceCredential)
    val workProfilePromptTitle = stringResource(I18nR.string.app_lock_work_profile_prompt_title)
    fun changeProfileLock(profile: Profile?, locked: Boolean) {
        val activity = context as? FragmentActivity
        if (lockWorkProfileToggle && activity != null && canAuthenticateSettings(activity, appLockMethod)) {
            authenticateSettings(activity, appLockMethod, workProfilePromptTitle) { success ->
                if (success) viewModel.setProfileLock(profile, locked)
            }
        } else if (!lockWorkProfileToggle) {
            viewModel.setProfileLock(profile, locked)
        }
        // else: locking is on but there's no usable authenticator - fail closed, do nothing.
    }

    val pinnedTagsFlow by favoritesVM.pinnedTags.collectAsStateWithLifecycle(emptyList())
    val pinnedTags = remember(pinnedTagsFlow) { pinnedTagsFlow.toImmutableList() }
    val selectedTag by favoritesVM.selectedTag.collectAsStateWithLifecycle(null)
    val compactTags by favoritesVM.compactTags.collectAsStateWithLifecycle(false)
    val favoritesEditButton by favoritesVM.showEditButton.collectAsStateWithLifecycle(false)
    val favoritesTagsExpanded by favoritesVM.tagsExpanded.collectAsStateWithLifecycle(false)

    val expandedCategory: SearchCategory? by viewModel.expandedCategory

    var selectedAppProfileIndex by viewModel.selectedAppProfileIndex
    var alphabetExpanded by rememberSaveable { mutableStateOf(false) }
    val alphabetScope = rememberCoroutineScope()
    val alphabetLocale = LocalConfiguration.current.locales[0] ?: java.util.Locale.getDefault()
    val drawerProfiles = remember(profiles) { profiles.filter { it.type != Profile.Type.Clone } }
    val multiProfileDrawer = isSearchEmpty && drawerProfiles.size > 1 && allAppsEnabled
    val selectedProfile = drawerProfiles.getOrNull(selectedAppProfileIndex)
    val profileLocked = multiProfileDrawer && profileStates.getOrNull(
        profiles.indexOfFirst { it.userHandle == selectedProfile?.userHandle }
    )?.locked == true
    var selectedAppIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedContactIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedFileIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedDocumentIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedImageIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedVideoIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedMusicIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedCalendarIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedReminderIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedLocationIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedShortcutIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedArticleIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedWebsiteIndex: Int by remember(query) { mutableIntStateOf(-1) }
    var selectedSettingsIndex: Int by remember(query) { mutableIntStateOf(-1) }

    val showFilters by viewModel.showFilters

    BackHandler(enabled = showFilters) { viewModel.showFilters.value = false }
    DrawerAdaptiveContent(
        showFilters = showFilters,
        reverse = reverse,
        paddingValues = paddingValues,
        modifier = modifier,
        filters = { filterModifier ->
            SearchFilters(modifier = filterModifier, filters = viewModel.filters.value,
                onFiltersChange = { viewModel.setFilters(it) })
        },
        results = { childPadding, wide ->
            val appInitials = if (wide && isSearchEmpty && allAppsEnabled && !profileLocked) {
                val visibleApps = when {
                    multiProfileDrawer && selectedProfile?.type == Profile.Type.Private -> privateApps.toList()
                    multiProfileDrawer && selectedProfile?.type == Profile.Type.Work -> workApps.toList()
                    else -> apps.toList()
                }
                val indexedApps = remember(visibleApps, showList) { if (showList) visibleApps.distinctBy { it.key } else visibleApps }
                remember(indexedApps, alphabetLocale) {
                    indexedApps.map { drawerInitial(it.labelOverride ?: it.label, alphabetLocale) }
                }
            } else emptyList()
            val alphabetLetters = remember(appInitials, alphabetLocale) {
                indexDrawerInitials(appInitials, alphabetLocale)
            }
            LazyColumn(
                state = state,
                userScrollEnabled = userScrollEnabled,
                contentPadding = childPadding,
                reverseLayout = reverse,
            ) {
                if (!hideFavs && favoritesEnabled) {
                    SearchFavorites(
                        favorites = favorites,
                        selectedTag = selectedTag,
                        pinnedTags = pinnedTags,
                        tagsExpanded = favoritesTagsExpanded,
                        onSelectTag = { favoritesVM.selectTag(it) },
                        reverse = reverse,
                        onExpandTags = {
                            favoritesVM.setTagsExpanded(it)
                        },
                        compactTags = compactTags,
                        editButton = favoritesEditButton,
                    )
                } else {
                    // Empty item to maintain scroll position
                    item(key = "favorites") {
                    }
                }

                if (isSearchEmpty && updateResults.isNotEmpty()) {
                    FossUpdateResults(
                        updates = updateResults,
                        onDismiss = { viewModel.dismissUpdate(it.componentName.packageName) },
                        reverse = reverse,
                    )
                }

                if (wide && isSearchEmpty && allAppsEnabled && alphabetLetters.size > 1) {
                    stickyHeader(key = "drawer-app-index") {
                        val currentInitial by remember(state, appInitials, columns, showList, multiProfileDrawer) {
                            derivedStateOf {
                                val layout = state.layoutInfo
                                val header = layout.visibleItemsInfo.firstOrNull { it.key == "drawer-app-index" }
                                    ?: return@derivedStateOf null
                                val coveredUntil = maxOf(layout.viewportStartOffset, header.offset + header.size)
                                val firstVisibleApp = layout.visibleItemsInfo.firstOrNull {
                                    it.contentType == "apps" && it.offset + it.size > coveredUntil &&
                                        it.offset < layout.viewportEndOffset
                                } ?: return@derivedStateOf null
                                val firstAppRow = drawerLetterRow(header.index, 0, columns, showList, multiProfileDrawer)
                                currentDrawerInitial(appInitials, firstAppRow, firstVisibleApp.index, columns, showList)
                            }
                        }
                        DisposableEffect(Unit) { onDispose { indexHasFocus = false } }
                        DrawerAlphabetBar(
                            alphabetLetters, alphabetExpanded, { alphabetExpanded = it },
                            currentInitial = currentInitial,
                            modifier = Modifier.onFocusChanged { indexHasFocus = it.hasFocus },
                        ) { letter ->
                            val header = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "drawer-app-index" }
                            if (header != null) alphabetScope.launch {
                                state.scrollToItem(
                                    drawerLetterRow(header.index, letter.appIndex, columns, showList, multiProfileDrawer),
                                    scrollOffset = -header.size,
                                )
                            }
                        }
                    }
                }
                if (isSearchEmpty && drawerProfiles.size > 1 && allAppsEnabled) {
                    AppResults(
                        apps = when (drawerProfiles.getOrNull(selectedAppProfileIndex)?.type) {
                            Profile.Type.Private -> privateApps
                            Profile.Type.Work -> workApps
                            else -> apps
                        },
                        highlightedItem = bestMatch as? Application,
                        profiles = drawerProfiles,
                        selectedProfileIndex = selectedAppProfileIndex,
                        onProfileSelected = {
                            selectedAppProfileIndex = it
                            onHideKeyboard()
                        },
                        isProfileLocked = profileStates.getOrNull(
                            profiles.indexOfFirst { it.userHandle == drawerProfiles.getOrNull(selectedAppProfileIndex)?.userHandle }
                        )?.locked == true,
                        onProfileLockChange = { p, l ->
                            changeProfileLock(p, l)
                        },
                        columns = columns,
                        reverse = reverse,
                        showProfileLockControls = hasProfilesPermission,
                        showList = showList,
                        selectedIndex = selectedAppIndex,
                        onSelect = { selectedAppIndex = it },
                    )
                } else if (!isSearchEmpty || allAppsEnabled) {
                    AppResults(
                        apps = apps,
                        highlightedItem = bestMatch as? Application,
                        onProfileSelected = {
                            selectedAppProfileIndex = it
                        },
                        columns = columns,
                        reverse = reverse,
                        showList = showList,
                        selectedIndex = selectedAppIndex,
                        onSelect = { selectedAppIndex = it },
                    )
                }

                WebAppShortcutResults(
                    shortcuts = webAppShortcuts,
                    highlightedItem = bestMatch as? WebAppShortcut,
                    columns = columns,
                    reverse = reverse,
                )

                if (!isSearchEmpty) {

                    ShortcutResults(
                        shortcuts = appShortcuts,
                        missingPermission = missingShortcutsPermission,
                        onPermissionRequest = {
                            viewModel.requestAppShortcutPermission(context as AppCompatActivity)
                        },
                        onPermissionRequestRejected = {
                            viewModel.disableAppShortcutSearch()
                        },
                        reverse = reverse,
                        selectedIndex = selectedShortcutIndex,
                        onSelect = { selectedShortcutIndex = it },
                        highlightedItem = bestMatch as? AppShortcut,
                        truncate = expandedCategory != SearchCategory.Shortcuts,
                        onShowAll = {
                            viewModel.expandCategory(SearchCategory.Shortcuts)
                        },
                    )

                    SettingsSearchResults(
                        items = settingsSearch,
                        selectedIndex = selectedSettingsIndex,
                        onSelect = { selectedSettingsIndex = it },
                        reverse = reverse,
                        truncate = expandedCategory != SearchCategory.Settings,
                        onShowAll = { viewModel.expandCategory(SearchCategory.Settings) },
                    )

                    UnitConverterResults(
                        converters = unitConverter,
                        reverse = reverse,
                        truncate = expandedCategory != SearchCategory.UnitConverter,
                        onShowAll = {
                            viewModel.expandCategory(SearchCategory.UnitConverter)
                        }
                    )

                    CalculatorResults(
                        calculator,
                        reverse = reverse
                    )

                    NoteResults(notes, reverse = reverse)

                    RadioResults(radio, reverse = reverse)

                    TvResults(tv, reverse = reverse, onPlay = viewModel::playTvChannel)

                    CalendarResults(
                        events = events,
                        missingPermission = missingCalendarPermission,
                        onPermissionRequest = {
                            viewModel.requestCalendarPermission(context as AppCompatActivity)
                        },
                        onPermissionRequestRejected = {
                            viewModel.disableCalendarSearch()
                        },
                        reverse = reverse,
                        selectedIndex = selectedCalendarIndex,
                        onSelect = { selectedCalendarIndex = it },
                        highlightedItem = bestMatch as? CalendarEvent,
                        truncate = expandedCategory != SearchCategory.Calendar,
                        onShowAll = {
                            viewModel.expandCategory(SearchCategory.Calendar)
                        }
                    )

                    CalendarResults(
                        events = reminders,
                        missingPermission = false,
                        onPermissionRequest = {},
                        onPermissionRequestRejected = {},
                        reverse = reverse,
                        selectedIndex = selectedReminderIndex,
                        onSelect = { selectedReminderIndex = it },
                        highlightedItem = bestMatch as? CalendarEvent,
                        truncate = expandedCategory != SearchCategory.Reminders,
                        onShowAll = {
                            viewModel.expandCategory(SearchCategory.Reminders)
                        },
                        key = "reminders"
                    )

                    ContactResults(
                        contacts = contacts,
                        missingPermission = missingContactsPermission,
                        onPermissionRequest = {
                            viewModel.requestContactsPermission(context as AppCompatActivity)
                        },
                        onPermissionRequestRejected = {
                            viewModel.disableContactsSearch()
                        },
                        reverse = reverse,
                        selectedIndex = selectedContactIndex,
                        onSelect = { selectedContactIndex = it },
                        highlightedItem = bestMatch as? Contact,
                        truncate = expandedCategory != SearchCategory.Contacts,
                        onShowAll = {
                            viewModel.expandCategory(SearchCategory.Contacts)
                        },
                    )

                    LocationResults(
                        locations = locations,
                        missingPermission = missingLocationPermission,
                        onPermissionRequest = {
                            viewModel.requestLocationPermission(context as AppCompatActivity)
                        },
                        onPermissionRequestRejected = {
                            viewModel.disableLocationSearch()
                        },
                        reverse = reverse,
                        selectedIndex = selectedLocationIndex,
                        onSelect = { selectedLocationIndex = it },
                        highlightedItem = bestMatch as? Location,
                        truncate = expandedCategory != SearchCategory.Location,
                        onShowAll = {
                            viewModel.expandCategory(SearchCategory.Location)
                        }
                    )
                    ArticleResults(
                        articles = wikipedia,
                        selectedIndex = selectedArticleIndex,
                        onSelect = { selectedArticleIndex = it },
                        highlightedItem = bestMatch as? Article,
                        reverse = reverse,
                    )
                    WebsiteResults(
                        websites = website,
                        selectedIndex = selectedWebsiteIndex,
                        onSelect = { selectedWebsiteIndex = it },
                        highlightedItem = bestMatch as? Website,
                        reverse = reverse,
                    )
                    FileResults(
                        files = files,
                        onPermissionRequest = {
                            viewModel.requestFilesPermission(context as AppCompatActivity)
                        },
                        onPermissionRequestRejected = {
                            viewModel.disableFilesSearch()
                        },
                        reverse = reverse,
                        highlightedItem = bestMatch as? File,
                        missingPermission = missingFilesPermission,
                        selectedIndex = selectedFileIndex,
                        onSelect = {
                            selectedFileIndex = it
                        },
                        truncate = expandedCategory != SearchCategory.Files,
                        onShowAll = {
                            viewModel.expandCategory(SearchCategory.Files)
                        }
                    )
                    FileResults(
                        files = documents,
                        onPermissionRequest = {},
                        onPermissionRequestRejected = {},
                        reverse = reverse,
                        highlightedItem = bestMatch as? File,
                        missingPermission = false,
                        selectedIndex = selectedDocumentIndex,
                        onSelect = {
                            selectedDocumentIndex = it
                        },
                        truncate = expandedCategory != SearchCategory.Documents,
                        onShowAll = {
                            viewModel.expandCategory(SearchCategory.Documents)
                        },
                        key = "documents"
                    )
                    FileResults(
                        files = images,
                        onPermissionRequest = {},
                        onPermissionRequestRejected = {},
                        reverse = reverse,
                        highlightedItem = bestMatch as? File,
                        missingPermission = false,
                        selectedIndex = selectedImageIndex,
                        onSelect = {
                            selectedImageIndex = it
                        },
                        truncate = expandedCategory != SearchCategory.Images,
                        onShowAll = {
                            viewModel.expandCategory(SearchCategory.Images)
                        },
                        key = "images"
                    )
                    FileResults(
                        files = video,
                        onPermissionRequest = {},
                        onPermissionRequestRejected = {},
                        reverse = reverse,
                        highlightedItem = bestMatch as? File,
                        missingPermission = false,
                        selectedIndex = selectedVideoIndex,
                        onSelect = {
                            selectedVideoIndex = it
                        },
                        truncate = expandedCategory != SearchCategory.Video,
                        onShowAll = {
                            viewModel.expandCategory(SearchCategory.Video)
                        },
                        key = "video"
                    )
                    FileResults(
                        files = music,
                        onPermissionRequest = {},
                        onPermissionRequestRejected = {},
                        reverse = reverse,
                        highlightedItem = bestMatch as? File,
                        missingPermission = false,
                        selectedIndex = selectedMusicIndex,
                        onSelect = {
                            selectedMusicIndex = it
                        },
                        truncate = expandedCategory != SearchCategory.Music,
                        onShowAll = {
                            viewModel.expandCategory(SearchCategory.Music)
                        },
                        key = "music"
                    )

                    val hasAnyResults = listOf(
                        apps, workApps, privateApps, webAppShortcuts, appShortcuts,
                        settingsSearch, unitConverter, calculator, notes, radio, tv, events, reminders,
                        contacts, locations, wikipedia, website, files, documents,
                        images, video, music, viewModel.searchActionResults,
                    ).any { it.isNotEmpty() }
                    val permissionPromptVisible = missingCalendarPermission ||
                        missingShortcutsPermission || missingContactsPermission ||
                        missingLocationPermission || missingFilesPermission
                    if (!hasAnyResults && !permissionPromptVisible) {
                        // Distinct keys/content types for loading vs empty so the
                        // LazyColumn never slot-reuses one composition for the other
                        // while the query is settling.
                        val searchStateKey = if (settledQuery != query) "search-loading" else "search-empty"
                        item(key = searchStateKey, contentType = { searchStateKey }) {
                            if (settledQuery != query) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator()
                                }
                            } else {
                                SearchEmptyState(
                                    query = query,
                                    modifier = Modifier.semantics {
                                        liveRegion = LiveRegionMode.Polite
                                    },
                                    onClear = { viewModel.search("") },
                                )
                            }
                        }
                    }
                }

            }
        },
    )


    val sheetManager = LocalBottomSheetManager.current
    HiddenItemsSheet(
        expanded = sheetManager.hiddenItemsSheetShown.value,
        items = hiddenResults,
        onDismiss = { sheetManager.dismissHiddenItemsSheet() })
}


fun LazyListScope.SingleResult(
    highlight: Boolean = false,
    content: @Composable (() -> Unit)?
) {
    if (content == null) return
    item {
        LauncherCard(
            modifier = Modifier
                .padding(
                    horizontal = 8.dp,
                    vertical = 4.dp,
                ),
            color = if (highlight) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surface.copy(MaterialTheme.transparency.surface)
        ) {
            content()
        }
    }
}

