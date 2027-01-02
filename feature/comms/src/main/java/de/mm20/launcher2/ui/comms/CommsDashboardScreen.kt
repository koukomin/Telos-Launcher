package de.mm20.launcher2.ui.comms

import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.annotation.StringRes
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import de.mm20.launcher2.ui.component.AdaptiveNavigationBar
import de.mm20.launcher2.ui.component.AdaptiveNavigationItem
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import de.mm20.launcher2.applications.AppRepository
import de.mm20.launcher2.icons.IconService
import de.mm20.launcher2.ui.component.ShapedLauncherIcon
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.preferences.comms.CommsSettings
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberIcon
import de.mm20.launcher2.ui.component.TelosSearchBar
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.theme.transparency.transparency
import de.mm20.launcher2.ui.settings.comms.CommsSettingsRoute
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Serializable
data class CommsDashboardRoute(
    val initialTab: String = "recents",
    val initialNumber: String = "",
    val initialBody: String = "",
    val initialAttachments: List<String> = emptyList(),
) : NavKey

private enum class CommsTab(@StringRes val label: Int) {
    Recents(I18nR.string.au_phonea_recents),
    Contacts(I18nR.string.preference_search_contacts),
    Recordings(I18nR.string.hc_recordings_tab),
    Keypad(I18nR.string.comms_keypad),
    Messages(I18nR.string.hc_messages),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommsDashboardScreen(
    initialTab: String = "recents",
    initialNumber: String = "",
    initialBody: String = "",
    initialAttachments: List<String> = emptyList(),
) {
    val defaultTab = when (initialTab.lowercase()) {
        "messages" -> CommsTab.Messages
        "contacts" -> CommsTab.Contacts
        "recordings", "recording" -> CommsTab.Recordings
        "keypad", "dialpad", "dial" -> CommsTab.Keypad
        else -> CommsTab.Recents
    }
    val messagesEntry = initialTab.equals("messages", ignoreCase = true)
    var selectedTab by if (messagesEntry) {
        rememberSaveable(initialTab) { mutableStateOf(CommsTab.Messages) }
    } else {
        de.mm20.launcher2.ui.component.rememberPersistentUiState(
            "phone.tab.$initialTab", defaultTab, { it.name },
            { name -> CommsTab.entries.firstOrNull { it.name == name } },
        )
    }
    val tabHistory = rememberVirtualTabHistory(selectedTab) { selectedTab = it }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var messageQuery by rememberSaveable { mutableStateOf("") }
    var messageShareConsumed by rememberSaveable(initialNumber, initialBody, initialAttachments) { mutableStateOf(false) }
    var initialMessageHandled by rememberSaveable(initialNumber) { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()

    val commsSettings: CommsSettings = koinInject()
    val context = LocalContext.current
    val disabledVirtualApps by commsSettings.disabledVirtualApps.collectAsStateWithLifecycle(emptySet())
    val messagesEnabled = remember(disabledVirtualApps) {
        disabledVirtualApps.none {
            it == "telos_messages_app://messages" ||
                it == "telos_messages_app" ||
                it.startsWith("telos_messages_app")
        }
    }
    val phoneShowSmsTab by commsSettings.phoneShowSmsTab.collectAsStateWithLifecycle(true)
    val phoneShowSmsTabUserSet by commsSettings.phoneShowSmsTabUserSet.collectAsStateWithLifecycle(false)
    var defaultSmsPackage by remember { mutableStateOf(android.provider.Telephony.Sms.getDefaultSmsPackage(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        defaultSmsPackage = android.provider.Telephony.Sms.getDefaultSmsPackage(context)
    }
    val telosIsDefaultSms = defaultSmsPackage == context.packageName
    val showSmsTab = isMessagesTabAvailable(messagesEntry, messagesEnabled, phoneShowSmsTabUserSet, phoneShowSmsTab, telosIsDefaultSms)
    val phoneAppLock by commsSettings.phoneAppLock.collectAsStateWithLifecycle(false)
    val phoneUnlocked by de.mm20.launcher2.comms.privacy.PrivacySession.phoneUnlocked.collectAsStateWithLifecycle()
    val lockCallRecordings by commsSettings.lockCallRecordings.collectAsStateWithLifecycle(true)
    val recordingsUnlocked by de.mm20.launcher2.comms.privacy.PrivacySession.recordingsUnlocked.collectAsStateWithLifecycle()
    val simNames by commsSettings.simNames.collectAsStateWithLifecycle(emptyMap())
    val backStack = LocalBackStack.current

    LaunchedEffect(simNames) {
        simNames.forEach { (id, name) ->
            id.toIntOrNull()?.let { de.mm20.launcher2.comms.sms.SmsSims.setCustomName(context, it, name) }
        }
    }

    LaunchedEffect(initialNumber) {
        if (initialNumber.isNotEmpty() && initialTab.lowercase() != "messages") selectedTab = CommsTab.Keypad
    }
    LaunchedEffect(showSmsTab) {
        if (!showSmsTab && selectedTab == CommsTab.Messages) selectedTab = CommsTab.Recents
    }



    val messengers = remember {
        de.mm20.launcher2.comms.intent.MessengerApps.listLaunchers(context)
    }


    val appLockVm: de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM = viewModel()
    val lockedApps by appLockVm.lockedVirtualApps.collectAsStateWithLifecycle()
    val isLocked = lockedApps.contains("comms")
    var authGateUnlocked by remember { mutableStateOf(false) }

    de.mm20.launcher2.ui.component.AuthGate(
        enabled = isLocked,
        title = stringResource(I18nR.string.virtual_app_phone),
        unlocked = authGateUnlocked,
        onUnlocked = { authGateUnlocked = true },
        onCancelled = { (context as? android.app.Activity)?.finish() }
    ) {
    de.mm20.launcher2.ui.component.VirtualAppWindow {

    var showFontDialog by remember { mutableStateOf(false) }
    if (showFontDialog) {
        de.mm20.launcher2.ui.component.PerAppFontScaleDialog(
            appKey = "comms",
            appName = stringResource(I18nR.string.virtual_app_phone),
            onDismiss = { showFontDialog = false }
        )
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val drawerWidth = de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy.boundedDrawerWidth(maxWidth.value).dp
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.width(drawerWidth),
                drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
            ) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        stringResource(if (selectedTab == CommsTab.Messages) I18nR.string.hc_messages else I18nR.string.virtual_app_phone),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                    if (selectedTab == CommsTab.Messages) {
                        NavigationDrawerItem(
                            icon = { Icon(painterResource(BaseR.drawable.call_24px), contentDescription = null) },
                            label = { Text(stringResource(I18nR.string.virtual_app_phone)) },
                            selected = false,
                            onClick = {
                                coroutineScope.launch { drawerState.close() }
                                tabHistory.select(CommsTab.Recents)
                            },
                        )
                    }
                    NavigationDrawerItem(
                        icon = {
                            Icon(painterResource(BaseR.drawable.mic_24px), contentDescription = null)
                        },
                        label = { Text(stringResource(I18nR.string.hc_call_recordings)) },
                        selected = selectedTab == CommsTab.Recordings,
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            tabHistory.select(CommsTab.Recordings)
                        },
                    )
                    NavigationDrawerItem(
                        icon = {
                            Icon(painterResource(BaseR.drawable.settings_24px), contentDescription = null)
                        },
                        label = { Text(stringResource(I18nR.string.hc_settings)) },
                        selected = false,
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            backStack.add(CommsSettingsRoute)
                        },
                    )
                    NavigationDrawerItem(
                        icon = {
                            Icon(painterResource(BaseR.drawable.text_fields_24px), contentDescription = null)
                        },
                        label = { Text(stringResource(I18nR.string.per_app_font_size)) },
                        selected = false,
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            showFontDialog = true
                        },
                    )
                    NavigationDrawerItem(
                        icon = {
                            Icon(painterResource(BaseR.drawable.delete_24px), contentDescription = null)
                        },
                        label = { Text(stringResource(I18nR.string.comms_clear_history)) },
                        selected = false,
                        onClick = {
                            coroutineScope.launch { drawerState.close() }
                            showClearHistoryDialog = true
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                    Text(
                        stringResource(I18nR.string.comms_messengers),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                    if (messagesEnabled) {
                        NavigationDrawerItem(
                            icon = { Icon(painterResource(BaseR.drawable.mail_24px), contentDescription = null) },
                            label = { Text(stringResource(I18nR.string.hc_messages)) },
                            selected = selectedTab == CommsTab.Messages,
                            onClick = {
                                coroutineScope.launch { drawerState.close() }
                                tabHistory.select(CommsTab.Messages)
                            },
                        )
                    }
                    messengers.forEach { app ->
                        NavigationDrawerItem(
                            icon = {
                                Icon(painterResource(BaseR.drawable.mail_24px), contentDescription = null)
                            },
                            label = {
                                val dual = app.user != android.os.Process.myUserHandle()
                                Text(
                                    if (dual) "${app.label} · ${stringResource(I18nR.string.comms_dual_app)}" else app.label,
                                    maxLines = 1,
                                )
                            },
                            selected = false,
                            onClick = {
                                coroutineScope.launch { drawerState.close() }
                                de.mm20.launcher2.comms.intent.MessengerApps.launch(context, app)
                            },
                        )
                    }
                }
            }
        }
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val availableHeight = maxHeight
        val showNav = !messagesEntry || selectedTab != CommsTab.Messages
        val showRail = showNav && maxWidth >= 600.dp
        val navTabs = buildList {
            add(CommsTab.Recents to BaseR.drawable.home_24px)
            add(CommsTab.Keypad to BaseR.drawable.dialpad_24px)
            add(CommsTab.Contacts to BaseR.drawable.person_24px)
            if (showSmsTab) add(CommsTab.Messages to BaseR.drawable.sms_24px)
        }
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            topBar = {
                if (selectedTab != CommsTab.Messages && selectedTab != CommsTab.Keypad) {
                    TelosSearchBar(
                        modifier = Modifier.windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                        ),
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = stringResource(
                            when (selectedTab) {
                                CommsTab.Recordings -> I18nR.string.tsp_search_call_recordings
                                CommsTab.Contacts -> I18nR.string.tsp_search_contacts
                                else -> I18nR.string.tsp_search_calls
                            }
                        ),
                        trailing = {
                            if (selectedTab == CommsTab.Recents) {
                                IconToggleButton(checked = showFilters, onCheckedChange = { showFilters = it }) {
                                    TelosCyberIcon(
                                        painter = painterResource(BaseR.drawable.filter_alt_24px),
                                        contentDescription = stringResource(I18nR.string.hc_filter),
                                        isSelected = showFilters,
                                        accentColor = TelosCyber.NeonCyan,
                                        foregroundColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(onClick = { coroutineScope.launch { drawerState.open() } }) {
                                Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.comms_menu))
                            }
                        },
                    )
                }
            },
            bottomBar = {
                if (showNav && !showRail) {
                    AdaptiveNavigationBar {
                        navTabs.forEach { (tab, icon) ->
                            AdaptiveNavigationItem(
                                selected = selectedTab == tab,
                                onClick = { tabHistory.select(tab) },
                                onLongClick = when {
                                    tab == CommsTab.Messages -> {
                                        {
                                            commsSettings.setPhoneShowSmsTab(false)
                                            Toast.makeText(context, context.getString(I18nR.string.comms_sms_tab_hidden), Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    tab == CommsTab.Recents && messagesEnabled && !showSmsTab -> {
                                        {
                                            commsSettings.setPhoneShowSmsTab(true)
                                            Toast.makeText(context, context.getString(I18nR.string.comms_sms_tab_shown), Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                    else -> null
                                },
                                icon = {
                                    TelosCyberIcon(
                                        painter = painterResource(icon),
                                        contentDescription = null,
                                        isSelected = selectedTab == tab,
                                        accentColor = when (tab) {
                                            CommsTab.Recents -> TelosCyber.NeonGreen
                                            CommsTab.Keypad -> TelosCyber.NeonOrange
                                            CommsTab.Messages -> TelosCyber.NeonMagenta
                                            else -> TelosCyber.NeonCyan
                                        },
                                        iconSize = 22.dp,
                                        showIndicator = false,
                                        foregroundColor = LocalContentColor.current,
                                    )
                                },
                                label = {
                                    Text(
                                        stringResource(tab.label),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
            },
        ) { contentPadding ->
            androidx.compose.runtime.CompositionLocalProvider(
                de.mm20.launcher2.ui.component.scaffold.LocalTelosChromeOwner provides true,
            ) {
            Row(modifier = Modifier.padding(contentPadding).consumeWindowInsets(contentPadding).fillMaxSize()) {
                if (showRail) {
                    // Short landscape (e.g. dialpad): icon-only, narrower rail so the
                    // content keeps the width; labels would truncate/wrap anyway.
                    val compactRail = availableHeight < 480.dp ||
                        LocalDensity.current.fontScale > 1.3f
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = if (compactRail) Modifier.width(64.dp) else Modifier,
                    ) {
                        navTabs.forEach { (tab, icon) ->
                            NavigationRailItem(
                                selected = selectedTab == tab,
                                onClick = { tabHistory.select(tab) },
                                icon = {
                                    TelosCyberIcon(
                                        painter = painterResource(icon),
                                        contentDescription = if (compactRail) stringResource(tab.label) else null,
                                        isSelected = selectedTab == tab,
                                        accentColor = when (tab) {
                                            CommsTab.Recents -> TelosCyber.NeonGreen
                                            CommsTab.Keypad -> TelosCyber.NeonOrange
                                            CommsTab.Messages -> TelosCyber.NeonMagenta
                                            else -> TelosCyber.NeonCyan
                                        },
                                        iconSize = 22.dp,
                                        showIndicator = false,
                                        foregroundColor = LocalContentColor.current,
                                    )
                                },
                                label = if (compactRail) {
                                    null
                                } else {
                                    {
                                        Text(
                                            stringResource(tab.label),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                },
                                alwaysShowLabel = !compactRail,
                            )
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                when (selectedTab) {
                    CommsTab.Recents -> RecentsScreen(searchQuery = searchQuery, showFilters = showFilters, onClearSearch = { searchQuery = "" })
                    CommsTab.Recordings -> de.mm20.launcher2.ui.component.AuthGate(
                        enabled = lockCallRecordings,
                        title = stringResource(I18nR.string.auth_gate_recordings),
                        unlocked = recordingsUnlocked,
                        onUnlocked = { de.mm20.launcher2.comms.privacy.PrivacySession.unlockRecordings() },
                        onCancelled = { selectedTab = CommsTab.Recents },
                    ) {
                        CallRecordingsList(searchQuery = searchQuery, onClearSearch = { searchQuery = "" })
                    }
                    CommsTab.Contacts -> ContactsScreen(
                        searchQuery = searchQuery,
                        showLocalSearch = false,
                        showAddFab = false,
                        onClearSearch = { searchQuery = "" },
                    )
                    CommsTab.Keypad -> DialpadScreen(initialNumber = initialNumber)
                    CommsTab.Messages -> MessagesScreen(
                        searchQuery = messageQuery,
                        onSearchQueryChange = { messageQuery = it },
                        shareConsumed = messageShareConsumed,
                        onShareConsumed = { messageShareConsumed = true },
                        initialHandled = initialMessageHandled,
                        onInitialHandled = { initialMessageHandled = true },
                        onOpenAppMenu = { coroutineScope.launch { drawerState.open() } },
                        initialNumber = if (initialTab.lowercase() == "messages") initialNumber else "",
                        initialBody = initialBody,
                        initialAttachments = initialAttachments,
                        onClearSearch = { searchQuery = "" },
                    )
                }
                }
            }
            }
        }
        }
    }
    }

    if (showClearHistoryDialog) {
        val callLog: de.mm20.launcher2.comms.repository.CallLogRepository = koinInject()
        val ranges = listOf(
            I18nR.string.netfw_temp_1h to 3_600_000L,
            I18nR.string.netstats_day to 86_400_000L,
            I18nR.string.intruder_photo_retention_7d to 604_800_000L,
            I18nR.string.intruder_photo_retention_30d to 2_592_000_000L,
            I18nR.string.filter_all to null,
        )
        var selectedIndex by rememberSaveable { mutableIntStateOf(ranges.lastIndex) }
        var deleting by remember { mutableStateOf(false) }
        TelosDialog(
            scrollableBody = false,
            onDismissRequest = { if (!deleting) showClearHistoryDialog = false },
            containerColor = virtualAppPopup(),
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.comms_clear_history)) } },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ranges.forEachIndexed { index, (label, _) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable(enabled = !deleting) { selectedIndex = index }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selectedIndex == index, onClick = { selectedIndex = index }, enabled = !deleting)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(label))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !deleting, onClick = {
                    deleting = true
                    val end = System.currentTimeMillis()
                    val start = ranges[selectedIndex].second?.let { (end - it).coerceAtLeast(0L) }
                    coroutineScope.launch {
                        try {
                            callLog.deleteBetween(start, end)
                            showClearHistoryDialog = false
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            Toast.makeText(context, I18nR.string.hc_failed_try_again, Toast.LENGTH_LONG).show()
                        } finally {
                            deleting = false
                        }
                    }
                }) { Text(stringResource(I18nR.string.hc_clear)) }
            },
            dismissButton = {
                TextButton(enabled = !deleting, onClick = { showClearHistoryDialog = false }) {
                    Text(stringResource(I18nR.string.hc_cancel))
                }
            },
        )
    }
    }
    }
}

/** Use the same live custom-icon/icon-pack pipeline as launcher search and the dock. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
fun CommsLauncherIcon(packageName: String?, user: android.os.UserHandle = android.os.Process.myUserHandle()) {
    val applications: AppRepository = koinInject()
    val icons: IconService = koinInject()
    val pixels = with(LocalDensity.current) { 28.dp.roundToPx() }
    val icon by remember(packageName, user, pixels) {
        if (packageName == null) flowOf(null)
        else applications.findOne(packageName, user).flatMapLatest { app ->
            if (app == null) flowOf(null) else icons.getIcon(app, pixels)
        }
    }.collectAsStateWithLifecycle(null)
    if (icon != null) ShapedLauncherIcon(size = 28.dp, icon = { icon })
    else Icon(painterResource(BaseR.drawable.sms_24px), contentDescription = null)
}

@Composable
fun ThemedDrawerIcon(
    iconRes: Int,
    containerColor: Color,
    contentColor: Color
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.size(32.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
fun DefaultSmsLauncherIcon() {
    val context = LocalContext.current
    var packageName by remember { mutableStateOf(android.provider.Telephony.Sms.getDefaultSmsPackage(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        packageName = android.provider.Telephony.Sms.getDefaultSmsPackage(context)
    }
    // Telos hosts several virtual apps in one package; resolve the Messages virtual app explicitly.
    if (packageName == context.packageName || packageName.isNullOrBlank()) {
        val bitmap = remember(context) {
            de.mm20.launcher2.search.VirtualAppAppearance.largeIcon(context, "telos_messages_app")
        }
        if (bitmap != null) {
            val drawable = remember(bitmap, context) {
                android.graphics.drawable.BitmapDrawable(context.resources, bitmap)
            }
            val staticIcon = remember(drawable) {
                de.mm20.launcher2.icons.StaticLauncherIcon(
                    foregroundLayer = de.mm20.launcher2.icons.StaticIconLayer(drawable),
                    backgroundLayer = de.mm20.launcher2.icons.ColorLayer(0)
                )
            }
            ShapedLauncherIcon(
                size = 28.dp,
                icon = { staticIcon }
            )
        } else {
            ShapedLauncherIcon(size = 28.dp, icon = { null })
        }
    } else CommsLauncherIcon(packageName)
}