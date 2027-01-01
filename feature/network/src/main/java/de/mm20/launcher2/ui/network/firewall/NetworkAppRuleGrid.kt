package de.mm20.launcher2.ui.network.firewall
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.network.api.AppRule

private enum class RiskyTile { BypassFirewall, ExcludeFromVpn }

/** Rethink-style primary actions; columns adapt to font scale without reducing label text. */
@Composable
fun NetworkAppRuleGrid(rule: AppRule, allowExclusion: Boolean, onRule: (AppRule) -> Unit) {
    val density = LocalDensity.current
    // Enabling bypass/exclusion weakens protection: confirm first. Disabling stays one tap.
    var pendingRisky by remember { mutableStateOf<RiskyTile?>(null) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp)) {
        val columns = (maxWidth / (100 * density.fontScale.coerceAtLeast(1f)).dp).toInt().coerceIn(1, 3)
        val width = (maxWidth - 8.dp * (columns - 1)) / columns
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable fun Tile(label: Int, icon: Int, active: Boolean, enabled: Boolean = true, action: () -> Unit) {
                val colors = MaterialTheme.colorScheme
                val background = if (!enabled) colors.surfaceContainerHighest else if (active) colors.secondaryContainer else colors.surfaceContainerLow
                val foreground = if (!enabled) colors.onSurfaceVariant else if (active) colors.onSecondaryContainer else colors.onSurface
                val stateText = stringResource(if (active) I18nR.string.netui_c_rule_on else I18nR.string.netui_c_rule_off)
                Column(
                    Modifier.width(width).heightIn(min = 112.dp).clip(MaterialTheme.shapes.large).background(background)
                        // Border + On/Off text: state is never carried by colour alone.
                        .border(1.dp, if (active && enabled) colors.secondary else colors.outlineVariant, MaterialTheme.shapes.large)
                        .semantics(mergeDescendants = true) { stateDescription = stateText }
                        .toggleable(active, enabled = enabled, role = Role.Checkbox) { action() }.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(painterResource(icon), null, Modifier.size(28.dp), tint = foreground)
                    Text(stringResource(label), color = foreground, style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Text(stateText, color = foreground, style = MaterialTheme.typography.labelMedium)
                }
            }
            val editable = !rule.blockAll && !rule.bypassFirewall && !rule.excludeFromVpn
            Tile(I18nR.string.netstats_unmetered, BaseR.drawable.wifi_24px, !rule.blockUnmetered, editable) { onRule(rule.copy(blockUnmetered = !rule.blockUnmetered)) }
            Tile(I18nR.string.netstats_metered, BaseR.drawable.signal_cellular_alt_24px, !rule.blockMetered, editable) { onRule(rule.copy(blockMetered = !rule.blockMetered)) }
            Tile(I18nR.string.netfw_blocked, BaseR.drawable.rule_settings_24px, rule.blockAll) { onRule(if (rule.blockAll) rule.copy(blockAll = false) else rule.copy(blockAll = true, bypassFirewall = false, excludeFromVpn = false)) }
            Tile(I18nR.string.netfw_bypass_firewall, BaseR.drawable.check_circle_24px, rule.bypassFirewall) {
                if (rule.bypassFirewall) onRule(rule.copy(bypassFirewall = false)) else pendingRisky = RiskyTile.BypassFirewall
            }
            Tile(I18nR.string.netfw_ignore_universal, BaseR.drawable.public_24px, rule.ignoreUniversalRules) { onRule(rule.copy(ignoreUniversalRules = !rule.ignoreUniversalRules)) }
            Tile(I18nR.string.netfw_exclude_vpn, BaseR.drawable.close_24px, rule.excludeFromVpn, allowExclusion) {
                if (rule.excludeFromVpn) onRule(rule.copy(excludeFromVpn = false)) else pendingRisky = RiskyTile.ExcludeFromVpn
            }
        }
    }
    pendingRisky?.let { risky ->
        AlertDialog(
            onDismissRequest = { pendingRisky = null },
            title = {
                Text(
                    stringResource(
                        if (risky == RiskyTile.BypassFirewall) I18nR.string.netui_c_grid_bypass_title
                        else I18nR.string.netui_c_grid_exclude_title,
                    ),
                )
            },
            text = {
                Text(
                    stringResource(
                        if (risky == RiskyTile.BypassFirewall) I18nR.string.netui_c_grid_bypass_body
                        else I18nR.string.netui_c_grid_exclude_body,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRule(
                            if (risky == RiskyTile.BypassFirewall) {
                                rule.copy(bypassFirewall = true, blockAll = false, excludeFromVpn = false)
                            } else {
                                rule.copy(excludeFromVpn = true, blockAll = false, bypassFirewall = false)
                            },
                        )
                        pendingRisky = null
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(stringResource(I18nR.string.netui_c_enable), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRisky = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(I18nR.string.hc_cancel))
                }
            },
        )
    }
}
