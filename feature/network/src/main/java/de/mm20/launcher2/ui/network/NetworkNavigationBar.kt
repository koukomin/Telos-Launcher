package de.mm20.launcher2.ui.network
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.ui.component.AdaptiveNavigationBar
import de.mm20.launcher2.ui.component.AdaptiveNavigationItem
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy
import de.mm20.launcher2.ui.layout.UiSpacing
import de.mm20.launcher2.ui.network.firewall.NetworkFirewallRoute
import de.mm20.launcher2.ui.network.logs.NetworkLogsRoute

enum class NetworkSection { Home, Stats, Logs, Apps, Settings }

/** Shared Rethink-style destinations retain Telos typography, foregrounds and natural label heights. */
@Composable
fun NetworkNavigationBar(selected: NetworkSection) {
    val backStack = LocalBackStack.current
    val entries = remember { listOf(
        Triple(NetworkSection.Home, I18nR.string.net_hub_title, de.mm20.launcher2.base.R.drawable.ic_glyph_network),
        Triple(NetworkSection.Stats, I18nR.string.netstats_title, de.mm20.launcher2.base.R.drawable.bar_chart_24px),
        Triple(NetworkSection.Logs, I18nR.string.net_hub_logs, de.mm20.launcher2.base.R.drawable.manage_search_24px),
        Triple(NetworkSection.Apps, I18nR.string.netfw_l_apps, de.mm20.launcher2.base.R.drawable.apps_24px),
        Triple(NetworkSection.Settings, I18nR.string.net_hub_settings, de.mm20.launcher2.base.R.drawable.settings_24px),
    ) }
    BoxWithConstraints(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        val density = LocalDensity.current
        val fontScale = density.fontScale
        val width = AdaptiveLayoutPolicy.navigationTabWidth(fontScale).dp
        val scrollable = AdaptiveLayoutPolicy.navigationTabsNeedScrolling(
            (maxWidth - UiSpacing.Small * 2).value, entries.size, fontScale, UiSpacing.Small.value,
        )
        val offset = if (scrollable) with(density) {
            ((width + UiSpacing.Small) * entries.indexOfFirst { it.first == selected }.coerceAtLeast(0)).roundToPx()
        } else null
        AdaptiveNavigationBar(scrollFrom = offset) {
            entries.forEach { (section, title, glyph) ->
                AdaptiveNavigationItem(selected = section == selected, onClick = {
                    if (section != selected) {
                        val route = when (section) {
                            NetworkSection.Home -> NetworkRoute
                            NetworkSection.Stats -> NetworkStatsRoute
                            NetworkSection.Logs -> NetworkLogsRoute
                            NetworkSection.Apps -> NetworkFirewallRoute
                            NetworkSection.Settings -> NetworkSettingsRoute
                        }
                        // Reuse the existing root when present rather than accumulating repeated home routes.
                        if (NetworkRoute in backStack) {
                            while (backStack.lastOrNull() != NetworkRoute) backStack.removeLastOrNull()
                            if (section != NetworkSection.Home) backStack.add(route)
                        } else {
                            if (backStack.lastOrNull() in listOf(NetworkStatsRoute, NetworkLogsRoute, NetworkFirewallRoute, NetworkSettingsRoute)) backStack.removeLastOrNull()
                            backStack.add(route)
                        }
                    }
                }, icon = {
                    de.mm20.launcher2.ui.component.TelosCyberIcon(
                        painter = painterResource(glyph),
                        contentDescription = null,
                        isSelected = section == selected,
                        accentColor = when (section) {
                            NetworkSection.Home -> de.mm20.launcher2.ui.component.TelosCyber.NeonCyan
                            NetworkSection.Stats -> de.mm20.launcher2.ui.component.TelosCyber.NeonGreen
                            NetworkSection.Logs -> de.mm20.launcher2.ui.component.TelosCyber.NeonOrange
                            NetworkSection.Apps -> de.mm20.launcher2.ui.component.TelosCyber.NeonMagenta
                            NetworkSection.Settings -> de.mm20.launcher2.ui.component.TelosCyber.NeonCyan
                        },
                        iconSize = 22.dp,
                        showIndicator = false,
                    )
                }, label = {
                    Text(
                        stringResource(title),
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }, fixedWidth = width.takeIf { scrollable })
            }
        }
    }
}
