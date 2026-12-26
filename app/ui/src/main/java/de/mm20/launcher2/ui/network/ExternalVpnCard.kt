package de.mm20.launcher2.ui.network

import android.content.Intent
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.vpn.ExternalVpnDnsSync
import de.mm20.launcher2.network.vpn.ExternalVpnState
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.tabularNumbers
import de.mm20.launcher2.ui.component.telosTechSurface

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExternalVpnStatusCard(
    state: ExternalVpnState,
    onToggleDropAlert: (Boolean) -> Unit,
    onDismissDropAlert: () -> Unit,
    onToggleTorrentKillSwitch: (Boolean) -> Unit,
    onToggleAutoResumeTelos: (Boolean) -> Unit,
    onSelectDnsSync: (ExternalVpnDnsSync) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    if (!state.isExternalActive && !state.droppedAlertActive && !state.torrentKillSwitchEngaged) return

    fun openExternalVpnOrSettings() {
        val launchIntent = state.packageName?.let { context.packageManager.getLaunchIntentForPackage(it) }
        val target = launchIntent ?: Intent(Settings.ACTION_VPN_SETTINGS)
        runCatching {
            context.startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    if ((state.droppedAlertActive || state.torrentKillSwitchEngaged) && !state.isExternalActive) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .telosTechSurface(
                    borderColor = MaterialTheme.colorScheme.error,
                    shape = RoundedCornerShape(18.dp),
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    painter = painterResource(BaseR.drawable.warning_24px),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(I18nR.string.net_extvpn_dropped_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = if (state.torrentKillSwitchEngaged) {
                    stringResource(I18nR.string.net_extvpn_killswitch_engaged)
                } else {
                    stringResource(I18nR.string.net_extvpn_dropped_summary)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { openExternalVpnOrSettings() }, modifier = Modifier.heightIn(min = 40.dp)) {
                    Text(stringResource(I18nR.string.net_extvpn_open_settings))
                }
                TextButton(onClick = onDismissDropAlert, modifier = Modifier.heightIn(min = 40.dp)) {
                    Text(stringResource(I18nR.string.net_hub_dismiss))
                }
            }
        }
        return
    }

    val rxRate = Formatter.formatShortFileSize(context, state.rxBytesPerSec) + "/s"
    val txRate = Formatter.formatShortFileSize(context, state.txBytesPerSec) + "/s"
    val vpnLabel = state.appName ?: stringResource(I18nR.string.net_extvpn_unknown_app)
    val iface = state.interfaceName ?: "tun0"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .telosTechSurface(
                borderColor = TelosCyber.NeonGreen,
                shape = RoundedCornerShape(18.dp),
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(TelosCyber.NeonGreen),
            )
            Text(
                text = vpnLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Surface(
                shape = CircleShape,
                color = TelosCyber.NeonGreen.copy(alpha = 0.16f),
                contentColor = TelosCyber.NeonGreen,
            ) {
                Text(
                    text = iface,
                    style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "↓ $rxRate   ↑ $txRate",
                style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
            OutlinedButton(
                onClick = { openExternalVpnOrSettings() },
                modifier = Modifier.heightIn(min = 36.dp),
            ) {
                Icon(painterResource(BaseR.drawable.open_in_new_24px), contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (state.packageName != null) {
                        stringResource(I18nR.string.net_extvpn_open_app, vpnLabel)
                    } else {
                        stringResource(I18nR.string.net_extvpn_open_settings)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Text(
            text = stringResource(I18nR.string.net_extvpn_single_vpn_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                selected = state.dropAlertEnabled,
                onClick = { onToggleDropAlert(!state.dropAlertEnabled) },
                label = { Text(stringResource(I18nR.string.net_extvpn_drop_alert)) },
                shape = CircleShape,
            )
            FilterChip(
                selected = state.torrentKillSwitchEnabled,
                onClick = { onToggleTorrentKillSwitch(!state.torrentKillSwitchEnabled) },
                label = { Text(stringResource(I18nR.string.net_extvpn_torrent_killswitch)) },
                shape = CircleShape,
            )
            FilterChip(
                selected = state.autoResumeTelosVpn,
                onClick = { onToggleAutoResumeTelos(!state.autoResumeTelosVpn) },
                label = { Text(stringResource(I18nR.string.net_extvpn_auto_resume)) },
                shape = CircleShape,
            )
            FilterChip(
                selected = state.dnsSyncMode != ExternalVpnDnsSync.Keep,
                onClick = {
                    val next = when (state.dnsSyncMode) {
                        ExternalVpnDnsSync.Keep -> ExternalVpnDnsSync.Auto
                        ExternalVpnDnsSync.Auto -> ExternalVpnDnsSync.NextDns
                        ExternalVpnDnsSync.NextDns -> ExternalVpnDnsSync.Keep
                    }
                    onSelectDnsSync(next)
                },
                label = {
                    val modeLabel = when (state.dnsSyncMode) {
                        ExternalVpnDnsSync.Keep -> stringResource(I18nR.string.net_extvpn_dns_keep)
                        ExternalVpnDnsSync.Auto -> stringResource(I18nR.string.net_extvpn_dns_auto)
                        ExternalVpnDnsSync.NextDns -> "NextDNS"
                    }
                    Text("${stringResource(I18nR.string.net_hub_dns)}: $modeLabel")
                },
                shape = CircleShape,
            )
        }
    }
}
