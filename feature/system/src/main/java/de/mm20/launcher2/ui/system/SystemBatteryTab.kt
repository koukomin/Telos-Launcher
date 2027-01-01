package de.mm20.launcher2.ui.system

import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.appmanagement.battery.BatteryPolicy
import de.mm20.launcher2.ktx.PrivilegedShell
import de.mm20.launcher2.preferences.battery.BatterySettings
import de.mm20.launcher2.ui.component.Banner
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.layout.UiSpacing
import org.koin.compose.koinInject

/**
 * @param onOpenShizuku optional navigation to the Shizuku tab/screen. When null, a clear banner explains what is missing instead of a dead CTA.
 */
@Composable
fun SystemBatteryTab(onOpenShizuku: (() -> Unit)? = null) {
    val settings: BatterySettings = koinInject()
    val group by settings.data.collectAsStateWithLifecycle(
        de.mm20.launcher2.preferences.BatteryGroup(),
    )
    // Tri-state: null = still checking, so "needs Shizuku" never flashes on privileged devices.
    var privileged by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    // Re-check on every resume: Shizuku/root may have been started in another tab or app.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch { privileged = PrivilegedShell.available() }
    }
    val context = LocalContext.current
    val gpsInstalled = remember {
        BatteryPolicy.installedRecommended(context, BatteryPolicy.RECOMMENDED_GPS)
    }
    val callInstalled = remember {
        BatteryPolicy.installedRecommended(context, BatteryPolicy.RECOMMENDED_CALL)
    }
    val checking = privileged == null
    val hasPrivileged = privileged == true
    // Sub-settings stay editable only when they can actually take effect; otherwise they are
    // disabled (values are kept) and the summary says they will not be applied.
    val subEnabled = group.batteryGuardEnabled && hasPrivileged
    val notApplied = stringResource(I18nR.string.sysui_a_battery_not_applied)
    val notAppliedSuffix =
        if (!checking && !hasPrivileged && group.batteryGuardEnabled) "\n$notApplied" else ""
    val holdsNone = stringResource(I18nR.string.sysui_a_battery_holds_none)

    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "intro") {
            Text(
                stringResource(I18nR.string.battery_intro),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(UiSpacing.Content),
            )
        }
        item(key = "status") {
            when {
                checking -> Row(
                    Modifier
                        .padding(horizontal = UiSpacing.Content, vertical = UiSpacing.XSmall)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.padding(end = UiSpacing.Small))
                    Text(
                        stringResource(I18nR.string.sysui_a_battery_checking),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                !hasPrivileged -> Banner(
                    text = stringResource(I18nR.string.battery_needs_shizuku),
                    icon = BaseR.drawable.warning_24px,
                    modifier = Modifier.padding(horizontal = UiSpacing.Content, vertical = UiSpacing.XSmall),
                    primaryAction = if (onOpenShizuku != null) {
                        {
                            TextButton(onClick = onOpenShizuku) {
                                Text(stringResource(I18nR.string.sysui_a_battery_open_shizuku))
                            }
                        }
                    } else {
                        null
                    },
                )
                else -> Text(
                    stringResource(
                        if (!group.batteryGuardEnabled) {
                            I18nR.string.sysui_a_battery_status_off
                        } else {
                            I18nR.string.sysui_a_battery_status_on
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = UiSpacing.Content, vertical = UiSpacing.XSmall),
                )
            }
            if (!checking && !hasPrivileged && group.batteryGuardEnabled) {
                Text(
                    stringResource(I18nR.string.sysui_a_battery_status_no_privileged),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = UiSpacing.Content, vertical = UiSpacing.XSmall),
                )
            }
        }
        item(key = "master") {
            SwitchPreference(
                title = stringResource(I18nR.string.battery_master),
                summary = stringResource(I18nR.string.battery_master_summary),
                value = group.batteryGuardEnabled,
                onValueChanged = { settings.update { g -> g.copy(batteryGuardEnabled = it) } },
                // Turning off is always allowed; turning on waits for the privileged check.
                enabled = group.batteryGuardEnabled || hasPrivileged,
            )
        }
        item(key = "screen_off") {
            PreferenceCategory(title = stringResource(I18nR.string.battery_screen_off)) {
                SwitchPreference(
                    title = stringResource(I18nR.string.battery_gps),
                    summary = stringResource(I18nR.string.battery_gps_summary) + notAppliedSuffix,
                    value = group.batteryScreenOffGps,
                    onValueChanged = { settings.update { g -> g.copy(batteryScreenOffGps = it) } },
                    enabled = subEnabled,
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.battery_data),
                    summary = stringResource(I18nR.string.battery_data_summary) + notAppliedSuffix +
                        if (group.batteryScreenOffData) {
                            "\n" + stringResource(I18nR.string.sysui_a_battery_data_warning)
                        } else {
                            ""
                        },
                    value = group.batteryScreenOffData,
                    onValueChanged = { settings.update { g -> g.copy(batteryScreenOffData = it) } },
                    enabled = subEnabled,
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.battery_protect_active_data),
                    summary = stringResource(I18nR.string.battery_protect_active_data_summary) + notAppliedSuffix,
                    value = group.batteryProtectActiveData,
                    onValueChanged = { settings.update { g -> g.copy(batteryProtectActiveData = it) } },
                    enabled = subEnabled && group.batteryScreenOffData,
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.battery_mic),
                    summary = stringResource(I18nR.string.battery_mic_summary) + notAppliedSuffix,
                    value = group.batteryScreenOffMic,
                    onValueChanged = { settings.update { g -> g.copy(batteryScreenOffMic = it) } },
                    enabled = subEnabled,
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.battery_camera),
                    summary = stringResource(I18nR.string.battery_camera_summary) + notAppliedSuffix,
                    value = group.batteryScreenOffCamera,
                    onValueChanged = { settings.update { g -> g.copy(batteryScreenOffCamera = it) } },
                    enabled = subEnabled,
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.battery_sync),
                    summary = stringResource(I18nR.string.battery_sync_summary) + notAppliedSuffix,
                    value = group.batteryScreenOffSync,
                    onValueChanged = { settings.update { g -> g.copy(batteryScreenOffSync = it) } },
                    enabled = subEnabled,
                )
            }
        }
        item(key = "radio") {
            Text(
                stringResource(I18nR.string.battery_radio),
                Modifier.padding(horizontal = UiSpacing.Content, vertical = UiSpacing.Small),
                style = MaterialTheme.typography.titleSmall,
            )
            Column(
                Modifier
                    .padding(horizontal = UiSpacing.Medium)
                    .selectableGroup(),
            ) {
                listOf("" to I18nR.string.battery_radio_leave, "lte" to I18nR.string.battery_radio_lte, "wcdma" to I18nR.string.battery_radio_3g, "gsm" to I18nR.string.battery_radio_2g).forEach { (id, label) ->
                    FilterChip(
                        selected = group.batteryScreenOffRadio == id,
                        onClick = { settings.update { g -> g.copy(batteryScreenOffRadio = id) } },
                        enabled = subEnabled,
                        label = { Text(stringResource(label)) },
                        modifier = Modifier
                            .padding(end = UiSpacing.Small, bottom = UiSpacing.Small)
                            .selectable(
                                selected = group.batteryScreenOffRadio == id,
                                enabled = subEnabled,
                                role = Role.RadioButton,
                            ) {
                                settings.update { g -> g.copy(batteryScreenOffRadio = id) }
                            },
                    )
                }
            }
            if (group.batteryScreenOffRadio == "gsm") {
                Text(
                    stringResource(I18nR.string.sysui_a_battery_radio_2g_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = UiSpacing.Content, vertical = UiSpacing.XSmall),
                )
            }
            if (notAppliedSuffix.isNotEmpty()) {
                Text(
                    notApplied,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = UiSpacing.Content, vertical = UiSpacing.XSmall),
                )
            }
        }
        item(key = "schedulers") {
            PreferenceCategory(title = stringResource(I18nR.string.battery_schedulers)) {
                SwitchPreference(
                    title = stringResource(I18nR.string.battery_weather_wake),
                    summary = stringResource(I18nR.string.battery_weather_owned_data_summary) + notAppliedSuffix,
                    value = group.batteryWeatherWakeMinutes > 0,
                    onValueChanged = { on -> settings.update { g -> g.copy(batteryWeatherWakeMinutes = if (on) 60 else 0) } },
                    enabled = subEnabled,
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.battery_sync_wake),
                    summary = stringResource(I18nR.string.battery_sync_owned_data_summary) + notAppliedSuffix,
                    value = group.batterySyncWakeMinutes > 0,
                    onValueChanged = { on -> settings.update { g -> g.copy(batterySyncWakeMinutes = if (on) 60 else 0) } },
                    enabled = subEnabled,
                )
            }
        }
        item(key = "holds") {
            PreferenceCategory(title = stringResource(I18nR.string.battery_holds)) {
                Text(
                    stringResource(
                        I18nR.string.sysui_a_battery_holds_gps_label,
                        gpsInstalled.joinToString().ifBlank { holdsNone },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = UiSpacing.Content, vertical = UiSpacing.XSmall),
                )
                Text(
                    stringResource(
                        I18nR.string.sysui_a_battery_holds_call_label,
                        callInstalled.joinToString().ifBlank { holdsNone },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = UiSpacing.Content, vertical = UiSpacing.Small),
                )
            }
        }
    }
}
