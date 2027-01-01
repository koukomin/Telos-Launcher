package de.mm20.launcher2.ui.network
import de.mm20.launcher2.i18n.R as I18nR

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.network.NetState
import de.mm20.launcher2.network.NetworkEngine
import de.mm20.launcher2.network.api.IpMode
import de.mm20.launcher2.network.api.NetworkSettings
import de.mm20.launcher2.network.api.NotificationDetail
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

private typealias IconsNetworkSettingsScreen = de.mm20.launcher2.base.R.drawable

@Serializable
data object NetworkSettingsRoute : NavKey

@Composable
fun NetworkSettingsScreen() {
    val context = LocalContext.current
    val backStack = de.mm20.launcher2.ui.locals.LocalBackStack.current
    val settings: NetworkSettings = koinInject()
    val engine: NetworkEngine = koinInject()
    val s by settings.values.collectAsStateWithLifecycle()
    val state by engine.state.collectAsStateWithLifecycle()

    var openFailed by rememberSaveable { mutableStateOf(false) }
    var showRestartConfirm by rememberSaveable { mutableStateOf(false) }
    var restartRequested by rememberSaveable { mutableStateOf(false) }

    fun open(action: String) {
        try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            openFailed = false
        } catch (e: Exception) {
            // No settings screen for this on the device: tell the user instead of failing silently.
            openFailed = true
        }
    }

    val mtuLabelAuto = stringResource(I18nR.string.net_settings_mtu_auto)

    var showFontDialog by rememberSaveable { mutableStateOf(false) }

    PreferenceScreen(title = { Text(stringResource(I18nR.string.net_settings_title), modifier = Modifier.padding(horizontal = 16.dp)) }, bottomBar = { NetworkNavigationBar(NetworkSection.Settings) }) {
        if (openFailed) {
            item {
                Text(
                    stringResource(I18nR.string.netui_b_settings_open_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        if (restartRequested) {
            item {
                Text(
                    stringResource(I18nR.string.netui_b_settings_restart_requested),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        item { de.mm20.launcher2.ui.component.preferences.Preference(title = stringResource(I18nR.string.netproxy_title), onClick = { backStack.add(NetworkProxiesRoute) }) }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.per_app_font_size)) {
                Preference(
                    title = stringResource(I18nR.string.per_app_font_size),
                    summary = stringResource(I18nR.string.per_app_font_preview),
                    icon = IconsNetworkSettingsScreen.text_fields_24px,
                    onClick = { showFontDialog = true }
                )
            }
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.net_settings_cat_start)) {
                SwitchPreference(
                    title = stringResource(I18nR.string.net_settings_boot),
                    summary = stringResource(I18nR.string.net_settings_boot_sum),
                    icon = IconsNetworkSettingsScreen.power_settings_new_24px,
                    value = s.startOnBoot,
                    onValueChanged = { settings.setStartOnBoot(it) },
                )
            }
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.telos_system_saved_wifi)) {
                de.mm20.launcher2.ui.system.SavedWifiPasswordsPreference()
            }
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.net_settings_cat_network)) {
                Preference(title = "Tor", summary = stringResource(I18nR.string.nt_onion),
                    icon = IconsNetworkSettingsScreen.visibility_off_24px,
                    onClick = { backStack.add(NetworkPrivacyRoute) })
                ListPreference(
                    title = stringResource(I18nR.string.net_settings_ip_mode),
                    icon = IconsNetworkSettingsScreen.language_24px,
                    items = listOf(
                        stringResource(I18nR.string.net_settings_ip_v4) to IpMode.V4,
                        stringResource(I18nR.string.net_settings_ip_v6) to IpMode.V6,
                        stringResource(I18nR.string.net_settings_ip_v46) to IpMode.V46,
                    ),
                    value = s.ipMode,
                    onValueChanged = { settings.setIpMode(it) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.net_settings_lan),
                    summary = stringResource(I18nR.string.net_settings_lan_sum),
                    icon = IconsNetworkSettingsScreen.lan_24px,
                    value = s.routeLan,
                    onValueChanged = { settings.setRouteLan(it) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.net_settings_exclude_self),
                    summary = stringResource(I18nR.string.net_settings_exclude_self_sum),
                    value = s.excludeSelf,
                    onValueChanged = { settings.setExcludeSelf(it) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.net_settings_bypass),
                    summary = stringResource(I18nR.string.net_settings_bypass_sum),
                    value = s.allowBypass,
                    onValueChanged = { settings.setAllowBypass(it) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.net_settings_metered),
                    summary = stringResource(I18nR.string.net_settings_metered_sum),
                    value = s.vpnMetered,
                    onValueChanged = { settings.setVpnMetered(it) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.net_settings_stall),
                    summary = stringResource(I18nR.string.net_settings_stall_sum),
                    value = s.stallOnNoNetwork,
                    onValueChanged = { settings.setStallOnNoNetwork(it) },
                )
                val mtuLabels = listOf(0, 1280, 1380, 1420, 1500).associateWith {
                    if (it == 0) mtuLabelAuto else stringResource(I18nR.string.netui_b_settings_mtu_value, it)
                }
                ListPreference(
                    title = stringResource(I18nR.string.net_settings_mtu),
                    items = mtuLabels.entries.map { it.value to it.key },
                    value = s.mtu,
                    summary = mtuLabels[s.mtu] ?: mtuLabelAuto,
                    onValueChanged = { settings.setMtu(it) },
                )
                Preference(
                    title = stringResource(I18nR.string.net_settings_apply),
                    summary = stringResource(I18nR.string.net_settings_apply_sum),
                    enabled = state is NetState.On,
                    onClick = { showRestartConfirm = true },
                )
            }
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.net_settings_cat_notif)) {
                ListPreference(
                    title = stringResource(I18nR.string.net_settings_notif_detail),
                    icon = IconsNetworkSettingsScreen.notifications_24px,
                    items = listOf(
                        stringResource(I18nR.string.net_settings_notif_minimal) to NotificationDetail.Minimal,
                        stringResource(I18nR.string.net_settings_notif_counters) to NotificationDetail.WithCounters,
                    ),
                    value = s.notificationDetail,
                    onValueChanged = { settings.setNotificationDetail(it) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.net_settings_notif_lock),
                    summary = stringResource(I18nR.string.net_settings_notif_lock_sum),
                    value = s.notificationHideOnLockScreen,
                    onValueChanged = { settings.setNotificationHideOnLockScreen(it) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.net_settings_notif_fail),
                    summary = stringResource(I18nR.string.net_settings_notif_fail_sum),
                    value = s.notifyOnFailure,
                    onValueChanged = { settings.setNotifyOnFailure(it) },
                )
            }
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.net_settings_cat_logs)) {
                SwitchPreference(
                    title = stringResource(I18nR.string.net_settings_log_conn),
                    icon = IconsNetworkSettingsScreen.manage_search_24px,
                    value = s.logConnections,
                    onValueChanged = { settings.setLogConnections(it) },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.net_settings_log_dns),
                    value = s.logDns,
                    onValueChanged = { settings.setLogDns(it) },
                )
                val logMaxLabels = listOf(1000, 5000, 20000, 100000).associateWith {
                    pluralStringResource(I18nR.plurals.netui_b_settings_log_max_value, it, it)
                }
                ListPreference(
                    title = stringResource(I18nR.string.net_settings_log_max),
                    items = logMaxLabels.entries.map { it.value to it.key },
                    value = s.logMaxEntries,
                    summary = logMaxLabels[s.logMaxEntries]
                        ?: pluralStringResource(I18nR.plurals.netui_b_settings_log_max_value, s.logMaxEntries, s.logMaxEntries),
                    onValueChanged = { settings.setLogMaxEntries(it) },
                )
                val untilLimit = stringResource(I18nR.string.net_settings_log_days_limit)
                val logDaysLabels = listOf(0, 1, 3, 7, 30, 90).associateWith {
                    if (it == 0) untilLimit
                    else pluralStringResource(I18nR.plurals.netui_b_settings_log_days_value, it, it)
                }
                ListPreference(
                    title = stringResource(I18nR.string.net_settings_log_days),
                    items = logDaysLabels.entries.map { it.value to it.key },
                    value = s.logRetentionDays,
                    summary = logDaysLabels[s.logRetentionDays] ?: untilLimit,
                    onValueChanged = { settings.setLogRetentionDays(it) },
                )
            }
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.net_settings_cat_android)) {
                Preference(
                    title = stringResource(I18nR.string.net_settings_always_on),
                    summary = stringResource(I18nR.string.net_settings_always_on_sum),
                    icon = IconsNetworkSettingsScreen.open_in_new_24px,
                    onClick = { open(Settings.ACTION_VPN_SETTINGS) },
                )
                Preference(
                    title = stringResource(I18nR.string.net_settings_battery),
                    summary = stringResource(I18nR.string.net_settings_battery_sum),
                    icon = IconsNetworkSettingsScreen.battery_full_24px,
                    onClick = { open(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) },
                )
            }
        }
        item {
            PreferenceCategory(title = stringResource(I18nR.string.net_settings_not_title)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    listOf(
                        I18nR.string.net_settings_not_1, I18nR.string.net_settings_not_2, I18nR.string.net_settings_not_3,
                        I18nR.string.net_settings_not_4, I18nR.string.net_settings_not_5, I18nR.string.net_settings_not_6,
                    ).forEach {
                        Text(
                            text = "• " + stringResource(it),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                }
            }
        }
    }

    if (showRestartConfirm) {
        AlertDialog(
            onDismissRequest = { showRestartConfirm = false },
            title = { Text(stringResource(I18nR.string.netui_b_settings_restart_title)) },
            text = { Text(stringResource(I18nR.string.netui_b_settings_restart_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestartConfirm = false
                        restartRequested = true
                        engine.restart()
                    },
                ) { Text(stringResource(I18nR.string.netui_b_settings_restart_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showRestartConfirm = false }) {
                    Text(stringResource(I18nR.string.netui_b_cancel))
                }
            },
        )
    }

    if (showFontDialog) {
        de.mm20.launcher2.ui.component.PerAppFontScaleDialog(
            appKey = "network",
            appName = stringResource(I18nR.string.net_hub_title),
            onDismiss = { showFontDialog = false }
        )
    }
}
