package de.mm20.launcher2.ui.apps

import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberAppBarTitle
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.VirtualAppWindow
import de.mm20.launcher2.ui.locals.LocalBackStack
import kotlinx.serialization.Serializable
import de.mm20.launcher2.ui.component.rememberPersistentUiState
import de.mm20.launcher2.ui.system.SystemAppDetailsRoute
import de.mm20.launcher2.ui.system.SystemAppsTab
import de.mm20.launcher2.ui.settings.freeze.FreezeDashboardScreen
import dev.izumi.appopsnext.EmbeddedAppOpsScreen
import de.mm20.launcher2.ui.network.firewall.NetworkFirewallScreen

@Serializable
data object AppsRoute : NavKey

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen() {
    val backStack = LocalBackStack.current
    var currentTab by rememberPersistentUiState("apps.tab", 0)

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
                )
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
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
                        text = "AppOps",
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
                        text = "Dex Optimization",
                        isSelected = currentTab == 4,
                        onClick = { currentTab = 4 },
                        accentColor = TelosCyber.NeonCyan,
                    )
                }

                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (currentTab == 0) SystemAppsTab(onOpenDetails = { pkg -> backStack.add(SystemAppDetailsRoute(pkg)) })
                    else if (currentTab == 1) FreezeDashboardScreen()
                    else if (currentTab == 2) EmbeddedAppOpsScreen()
                    else if (currentTab == 3) NetworkFirewallScreen()
                    else if (currentTab == 4) DexOptimizationTab()
                }
            }
        }
    }
}
