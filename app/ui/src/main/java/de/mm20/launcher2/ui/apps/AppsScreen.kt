package de.mm20.launcher2.ui.apps

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.freeze.AppControlHistory
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.api.FirewallController
import de.mm20.launcher2.profiles.Profile
import de.mm20.launcher2.ui.component.AuthGate
import de.mm20.launcher2.ui.component.TelosConnectedButtonGroup
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.rememberPersistentUiState
import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.ui.component.scaffold.TelosAppScaffold
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.network.firewall.NetworkFirewallScreen
import de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM
import de.mm20.launcher2.ui.settings.freeze.FreezeDashboardScreen
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import de.mm20.launcher2.ui.component.readableTechTextColor
import de.mm20.launcher2.ui.system.AppControlHistorySheet
import de.mm20.launcher2.ui.system.SystemAppDetailsRoute
import de.mm20.launcher2.ui.system.SystemAppDetailsScreen
import de.mm20.launcher2.ui.system.SystemAppsTab
import de.mm20.launcher2.ui.system.SystemDashboardRoute
import dev.izumi.appopsnext.EmbeddedAppOpsScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data object AppsRoute : NavKey

private data class AppsDestination(
    val index: Int,
    val labelRes: Int,
    val iconRes: Int,
    val accent: Color,
)

private val AppsDestinations = listOf(
    AppsDestination(0, I18nR.string.hc_apps, BaseR.drawable.apps_24px, TelosCyber.NeonGreen),
    AppsDestination(1, I18nR.string.net_hub_cat_firewall, BaseR.drawable.rule_settings_24px, TelosCyber.NeonMagenta),
    AppsDestination(2, I18nR.string.telos_apps_tab_appops, BaseR.drawable.lock_24px, TelosCyber.NeonOrange),
    AppsDestination(3, I18nR.string.apps_nav_tools, BaseR.drawable.extension_24px, TelosCyber.NeonCyan),
)

@Composable
fun AppsScreen() {
    val backStack = LocalBackStack.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val freezeManager: FreezeManager = koinInject()
    val firewallController: FirewallController = koinInject()
    val history: AppControlHistory = koinInject()
    val historyEntries by history.entries.collectAsStateWithLifecycle()
    val activeBackend by freezeManager.activeBackend.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        freezeManager.refreshBackendState()
    }

    var currentTab by rememberPersistentUiState("apps.tab", 0)
    val activeTab = currentTab.coerceIn(0, AppsDestinations.lastIndex)
    LaunchedEffect(currentTab) {
        if (currentTab !in 0..AppsDestinations.lastIndex) currentTab = activeTab
    }
    val tabHistory = rememberVirtualTabHistory(activeTab) { currentTab = it }
    var appOpsSubTab by rememberSaveable { mutableIntStateOf(0) }
    var toolsSubTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedDetailPkg by rememberSaveable { mutableStateOf<String?>(null) }
    var hudQuery by rememberSaveable { mutableStateOf("") }
    var profileFilter by rememberSaveable { mutableIntStateOf(-1) }
    var unlockedProfiles by rememberSaveable { mutableStateOf(setOf(Profile.Type.Personal.name)) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var historyUndoBusyId by remember { mutableStateOf<String?>(null) }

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

    val activeAccent = AppsDestinations.getOrElse(activeTab) { AppsDestinations.first() }.accent

    AuthGate(
        enabled = isLocked,
        title = stringResource(I18nR.string.hc_apps),
        unlocked = authGateUnlocked,
        onUnlocked = { authGateUnlocked = true },
        onCancelled = { (context as? android.app.Activity)?.finish() },
    ) {
        TelosAppScaffold(
            title = stringResource(I18nR.string.hc_apps),
            accentColor = activeAccent,
            appKey = "apps",
            onOpenSettings = { backStack.add(AppsSettingsRoute) },
            actions = {
                // Live Shizuku / Root / Device Owner health pill
                val backendConnected = activeBackend != null
                val pillAccent = if (backendConnected) TelosCyber.NeonGreen else TelosCyber.NeonOrange
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = pillAccent.copy(alpha = 0.16f),
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .clickable {
                            backStack.add(SystemDashboardRoute(tab = "shizuku", requestId = System.currentTimeMillis()))
                        },
                ) {
                    Text(
                        text = activeBackend?.name ?: stringResource(I18nR.string.apps_backend_disconnected),
                        style = MaterialTheme.typography.labelSmall,
                        color = readableTechTextColor(MaterialTheme.colorScheme.surfaceContainerHigh, pillAccent),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
                IconButton(onClick = { showHistorySheet = true }) {
                    BadgedBox(
                        badge = {
                            if (historyEntries.isNotEmpty()) {
                                Badge { Text(historyEntries.size.coerceAtMost(99).toString()) }
                            }
                        }
                    ) {
                        Icon(
                            painter = painterResource(BaseR.drawable.settings_backup_restore_24px),
                            contentDescription = stringResource(I18nR.string.apps_history_title),
                        )
                    }
                }
            },
            bottomBar = {
                NavigationBar {
                    AppsDestinations.forEach { dest ->
                        NavigationBarItem(
                            selected = activeTab == dest.index,
                            onClick = { tabHistory.select(dest.index) },
                            icon = {
                                Icon(
                                    painter = painterResource(dest.iconRes),
                                    contentDescription = stringResource(dest.labelRes),
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(dest.labelRes),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            },
            navigationRail = {
                NavigationRail(containerColor = Color.Transparent) {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        AppsDestinations.forEach { dest ->
                            NavigationRailItem(
                                selected = activeTab == dest.index,
                                onClick = { tabHistory.select(dest.index) },
                                icon = {
                                    Icon(
                                        painter = painterResource(dest.iconRes),
                                        contentDescription = stringResource(dest.labelRes),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            BoxWithConstraints(Modifier.fillMaxSize().padding(innerPadding)) {
                val twoPane = AdaptiveLayoutPolicy.sideBySide(
                    width = maxWidth.value,
                    height = maxHeight.value,
                    fontScale = LocalDensity.current.fontScale,
                )
                when {
                    activeTab == 0 && profileLocked -> {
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
                    activeTab == 0 && twoPane -> {
                        Row(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(0.46f).fillMaxHeight()) {
                                SystemAppsTab(
                                    onOpenDetails = { pkg -> selectedDetailPkg = pkg },
                                    selectedProfile = profileFilter,
                                    onSelectedProfile = { profileFilter = it },
                                    hudQuery = hudQuery,
                                    onHudQuery = { hudQuery = it },
                                    highlightedPackage = selectedDetailPkg,
                                    onOpenHistory = { showHistorySheet = true },
                                )
                            }
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            Box(Modifier.weight(0.54f).fillMaxHeight()) {
                                val pkg = selectedDetailPkg
                                if (pkg != null) {
                                    key(pkg) {
                                        SystemAppDetailsScreen(pkg)
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(32.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(BaseR.drawable.apps_24px),
                                            contentDescription = null,
                                            modifier = Modifier.size(48.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        )
                                        Text(
                                            text = stringResource(I18nR.string.apps_control_select_hint),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.padding(top = 12.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    activeTab == 0 -> {
                        SystemAppsTab(
                            onOpenDetails = { pkg -> backStack.add(SystemAppDetailsRoute(pkg)) },
                            selectedProfile = profileFilter,
                            onSelectedProfile = { profileFilter = it },
                            hudQuery = hudQuery,
                            onHudQuery = { hudQuery = it },
                            onOpenHistory = { showHistorySheet = true },
                        )
                    }
                    activeTab == 1 -> NetworkFirewallScreen(embedInApps = true)
                    activeTab == 2 -> {
                        Column(Modifier.fillMaxSize()) {
                            TelosConnectedButtonGroup(
                                items = listOf(
                                    0 to stringResource(I18nR.string.telos_apps_tab_appops),
                                    1 to stringResource(I18nR.string.apps_audit_title),
                                ),
                                selected = appOpsSubTab,
                                onSelect = { appOpsSubTab = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                if (appOpsSubTab == 0) EmbeddedAppOpsScreen() else PrivacyAuditTab()
                            }
                        }
                    }
                    activeTab == 3 -> {
                        Column(Modifier.fillMaxSize()) {
                            TelosConnectedButtonGroup(
                                items = listOf(
                                    0 to stringResource(I18nR.string.art_optimizer_title),
                                    1 to stringResource(I18nR.string.telos_apps_tab_virtual_apps),
                                    2 to stringResource(I18nR.string.preference_freeze_dashboard),
                                ),
                                selected = toolsSubTab,
                                onSelect = { toolsSubTab = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                when (toolsSubTab) {
                                    0 -> DexOptimizationTab()
                                    1 -> VirtualAppsManagerScreen()
                                    else -> FreezeDashboardScreen()
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showHistorySheet) {
            AppControlHistorySheet(
                entries = historyEntries,
                busyId = historyUndoBusyId,
                onUndo = { action ->
                    historyUndoBusyId = action.id
                    scope.launch {
                        try {
                            val ok = history.undo(action, freezeManager, firewallController)
                            Toast.makeText(
                                context,
                                context.getString(
                                    if (ok) I18nR.string.apps_history_undone else I18nR.string.hc_failed_try_again
                                ),
                                Toast.LENGTH_SHORT,
                            ).show()
                        } finally {
                            historyUndoBusyId = null
                        }
                    }
                },
                onClear = { history.clear() },
                onDismiss = { showHistorySheet = false },
            )
        }
    }
}
