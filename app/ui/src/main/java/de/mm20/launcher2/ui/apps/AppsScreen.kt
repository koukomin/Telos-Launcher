package de.mm20.launcher2.ui.apps

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.profiles.Profile
import de.mm20.launcher2.ui.component.AuthGate
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.rememberPersistentUiState
import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.ui.component.scaffold.TelosAppScaffold
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.network.firewall.NetworkFirewallScreen
import de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM
import de.mm20.launcher2.ui.settings.freeze.FreezeDashboardScreen
import de.mm20.launcher2.ui.system.SystemAppDetailsRoute
import de.mm20.launcher2.ui.system.SystemAppsTab
import dev.izumi.appopsnext.EmbeddedAppOpsScreen
import kotlinx.serialization.Serializable

@Serializable
data object AppsRoute : NavKey

@Composable
fun AppsScreen() {
    val backStack = LocalBackStack.current
    val context = LocalContext.current
    var currentTab by rememberPersistentUiState("apps.tab", 0)
    val tabHistory = rememberVirtualTabHistory(currentTab) { currentTab = it }
    var hudQuery by rememberSaveable { mutableStateOf("") }
    var profileFilter by rememberSaveable { mutableIntStateOf(-1) }
    var unlockedProfiles by rememberSaveable { mutableStateOf(setOf(Profile.Type.Personal.name)) }

    val appLockVm: AppLockSettingsScreenVM = viewModel()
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

    AuthGate(
        enabled = isLocked,
        title = stringResource(I18nR.string.hc_apps),
        unlocked = authGateUnlocked,
        onUnlocked = { authGateUnlocked = true },
        onCancelled = { (context as? android.app.Activity)?.finish() },
    ) {
        TelosAppScaffold(
            title = stringResource(I18nR.string.hc_apps),
            accentColor = TelosCyber.NeonGreen,
            appKey = "apps",
            onOpenSettings = { backStack.add(AppsSettingsRoute) },
            subHeader = {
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
                        onClick = { tabHistory.select(0) },
                        accentColor = TelosCyber.NeonGreen,
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.preference_freeze_dashboard),
                        isSelected = currentTab == 1,
                        onClick = { tabHistory.select(1) },
                        accentColor = TelosCyber.NeonCyan,
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.telos_apps_tab_appops),
                        isSelected = currentTab == 2,
                        onClick = { tabHistory.select(2) },
                        accentColor = TelosCyber.NeonOrange,
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.net_hub_cat_firewall),
                        isSelected = currentTab == 3,
                        onClick = { tabHistory.select(3) },
                        accentColor = TelosCyber.NeonMagenta,
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.art_optimizer_title),
                        isSelected = currentTab == 4,
                        onClick = { tabHistory.select(4) },
                        accentColor = TelosCyber.NeonCyan,
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.telos_apps_tab_favorite_media),
                        isSelected = currentTab == 5,
                        onClick = { tabHistory.select(5) },
                        accentColor = TelosCyber.NeonCyan,
                    )
                    TelosTechPill(
                        text = stringResource(I18nR.string.telos_apps_tab_virtual_apps),
                        isSelected = currentTab == 6,
                        onClick = { tabHistory.select(6) },
                        accentColor = TelosCyber.NeonGreen,
                    )
                }
            },
        ) { innerPadding ->
            Box(Modifier.fillMaxSize().padding(innerPadding)) {
                when {
                    currentTab == 0 && profileLocked -> {
                        AuthGate(
                            enabled = true,
                            title = stringResource(I18nR.string.hc_apps),
                            unlocked = false,
                            onUnlocked = {
                                selectedProfile?.let { unlockedProfiles = unlockedProfiles + it.name }
                            },
                            onCancelled = { profileFilter = -1 },
                        ) { Text("") }
                    }
                    currentTab == 0 -> {
                        SystemAppsTab(
                            onOpenDetails = { pkg -> backStack.add(SystemAppDetailsRoute(pkg)) },
                            selectedProfile = profileFilter,
                            onSelectedProfile = { profileFilter = it },
                            hudQuery = hudQuery,
                            onHudQuery = { hudQuery = it },
                        )
                    }
                    currentTab == 1 -> FreezeDashboardScreen()
                    currentTab == 2 -> EmbeddedAppOpsScreen()
                    currentTab == 3 -> NetworkFirewallScreen(embedInApps = true)
                    currentTab == 4 -> DexOptimizationTab()
                    currentTab == 5 -> FavoriteMediaDrawerPage()
                    currentTab == 6 -> VirtualAppsManagerScreen()
                }
            }
        }
    }
}
