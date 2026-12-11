package de.mm20.launcher2.ui.apps

import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.profiles.Profile
import de.mm20.launcher2.ui.component.TelosCommandHud
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberAppBarTitle
import de.mm20.launcher2.ui.component.TelosHudAction
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.VirtualAppWindow
import de.mm20.launcher2.ui.component.preferences.VirtualAppLockPreference
import de.mm20.launcher2.ui.component.preferences.VirtualAppTabLockPreference
import de.mm20.launcher2.ui.component.rememberPersistentUiState
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.network.firewall.NetworkFirewallScreen
import de.mm20.launcher2.ui.settings.freeze.FreezeDashboardScreen
import de.mm20.launcher2.ui.settings.freeze.FreezeSettingsRoute
import de.mm20.launcher2.ui.system.SystemAppDetailsRoute
import de.mm20.launcher2.ui.system.SystemAppsTab
import dev.izumi.appopsnext.EmbeddedAppOpsScreen
import kotlinx.serialization.Serializable

@Serializable
data object AppsRoute : NavKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen() {
    val backStack = LocalBackStack.current
    val context = LocalContext.current
    var currentTab by rememberPersistentUiState("apps.tab", 0)
    var menu by remember { mutableStateOf(false) }
    var hudQuery by rememberSaveable { mutableStateOf("") }
    var profileFilter by rememberSaveable { mutableIntStateOf(-1) }
    var unlockedProfiles by rememberSaveable { mutableStateOf(setOf(Profile.Type.Personal.name)) }

    val appLockVm: de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM = viewModel()
    val lockedApps = appLockVm.lockedVirtualApps.collectAsState().value
    val lockedTabs = appLockVm.lockedVirtualAppTabs.collectAsState().value
    val isLocked = lockedApps.contains("apps")
    var authGateUnlocked by remember { mutableStateOf(false) }

    val selectedProfile = Profile.Type.entries.getOrNull(profileFilter)
    val profileTabId = when (selectedProfile) {
        Profile.Type.Work -> "apps:work"
        Profile.Type.Private -> "apps:private"
        Profile.Type.Clone -> "apps:clone"
        else -> null
    }
    val profileLocked = profileTabId != null &&
        profileTabId in lockedTabs &&
        selectedProfile?.name !in unlockedProfiles

    de.mm20.launcher2.ui.component.AuthGate(
        enabled = isLocked,
        title = stringResource(I18nR.string.hc_apps),
        unlocked = authGateUnlocked,
        onUnlocked = { authGateUnlocked = true },
        onCancelled = { (context as? android.app.Activity)?.finish() },
    ) {
    VirtualAppWindow {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                    title = {
                        TelosCyberAppBarTitle(
                            title = stringResource(I18nR.string.hc_apps),
                            statusColor = TelosCyber.NeonGreen,
                        )
                    },
                    navigationIcon = {
                        if (backStack.size > 1) {
                            IconButton(onClick = { backStack.removeLastOrNull() }) {
                                Icon(painterResource(BaseR.drawable.arrow_back_24px), contentDescription = stringResource(I18nR.string.hc_back))
                            }
                        }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { menu = true }) {
                                Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.hc_more))
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(I18nR.string.preference_screen_freeze)) },
                                    onClick = {
                                        menu = false
                                        backStack.add(FreezeSettingsRoute)
                                    },
                                )
                                VirtualAppLockPreference(appId = "apps")
                                VirtualAppTabLockPreference(tabId = "apps:work", title = stringResource(I18nR.string.apps_profile_work))
                                VirtualAppTabLockPreference(tabId = "apps:private", title = stringResource(I18nR.string.apps_profile_private))
                                VirtualAppTabLockPreference(tabId = "apps:clone", title = stringResource(I18nR.string.apps_profile_clone))
                            }
                        }
                    },
                )
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                TelosCommandHud(
                    searchQuery = hudQuery,
                    onSearchQueryChange = { hudQuery = it },
                    searchPlaceholder = stringResource(I18nR.string.hf_freeze_search_apps),
                    status = stringResource(I18nR.string.apps_hud_status).uppercase(),
                    actions = listOf(
                        TelosHudAction(
                            id = "all",
                            icon = BaseR.drawable.ic_glyph_apps,
                            label = stringResource(I18nR.string.filter_all),
                            selected = profileFilter < 0,
                            accent = TelosCyber.NeonCyan,
                            onClick = { profileFilter = -1 },
                        ),
                        TelosHudAction(
                            id = "work",
                            icon = BaseR.drawable.ic_glyph_apps,
                            label = stringResource(I18nR.string.apps_profile_work),
                            selected = profileFilter == Profile.Type.Work.ordinal,
                            accent = TelosCyber.NeonOrange,
                            onClick = { profileFilter = Profile.Type.Work.ordinal },
                        ),
                        TelosHudAction(
                            id = "private",
                            icon = BaseR.drawable.ic_glyph_apps,
                            label = stringResource(I18nR.string.apps_profile_private),
                            selected = profileFilter == Profile.Type.Private.ordinal,
                            accent = TelosCyber.NeonMagenta,
                            onClick = { profileFilter = Profile.Type.Private.ordinal },
                        ),
                        TelosHudAction(
                            id = "clone",
                            icon = BaseR.drawable.ic_glyph_apps,
                            label = stringResource(I18nR.string.apps_profile_clone),
                            selected = profileFilter == Profile.Type.Clone.ordinal,
                            accent = TelosCyber.NeonGreen,
                            onClick = { profileFilter = Profile.Type.Clone.ordinal },
                        ),
                    ),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TelosTechPill(
                        text = stringResource(I18nR.string.hc_apps),
                        isSelected = currentTab == 0,
                        onClick = { currentTab = 0 },
                        accentColor = TelosCyber.NeonGreen,
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.preference_freeze_dashboard),
                        isSelected = currentTab == 1,
                        onClick = { currentTab = 1 },
                        accentColor = TelosCyber.NeonCyan,
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.telos_apps_tab_appops),
                        isSelected = currentTab == 2,
                        onClick = { currentTab = 2 },
                        accentColor = TelosCyber.NeonOrange,
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.net_hub_cat_firewall),
                        isSelected = currentTab == 3,
                        onClick = { currentTab = 3 },
                        accentColor = TelosCyber.NeonMagenta,
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.art_optimizer_title),
                        isSelected = currentTab == 4,
                        onClick = { currentTab = 4 },
                        accentColor = TelosCyber.NeonCyan,
                    )
                    TelosTechPill(
                        text = "Favorite Media",
                        isSelected = currentTab == 5,
                        onClick = { currentTab = 5 },
                        accentColor = TelosCyber.NeonCyan,
                    )
                    TelosTechPill(
                        text = "Virtual Apps",
                        isSelected = currentTab == 6,
                        onClick = { currentTab = 6 },
                        accentColor = TelosCyber.NeonGreen,
                    )
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (profileLocked) {
                        de.mm20.launcher2.ui.component.AuthGate(
                            enabled = true,
                            title = stringResource(I18nR.string.hc_apps),
                            unlocked = false,
                            onUnlocked = {
                                selectedProfile?.let { unlockedProfiles = unlockedProfiles + it.name }
                            },
                            onCancelled = { profileFilter = -1 },
                        ) { Text("") }
                    } else if (currentTab == 0) {
                        SystemAppsTab(
                            onOpenDetails = { pkg -> backStack.add(SystemAppDetailsRoute(pkg)) },
                            selectedProfile = profileFilter,
                            onSelectedProfile = { profileFilter = it },
                            hudQuery = hudQuery,
                            onHudQuery = { hudQuery = it },
                        )
                    } else if (currentTab == 1) FreezeDashboardScreen()
                    else if (currentTab == 2) EmbeddedAppOpsScreen()
                    else if (currentTab == 3) NetworkFirewallScreen(embedInApps = true)
                    else if (currentTab == 4) DexOptimizationTab()
                    else if (currentTab == 5) FavoriteMediaDrawerPage()
                    else if (currentTab == 6) VirtualAppsManagerScreen()
                }
            }
        }
    }
    }
}
