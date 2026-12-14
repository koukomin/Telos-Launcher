package de.mm20.launcher2.ui.settings.tweaks
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.appmanagement.tweaks.DeviceTweak
import de.mm20.launcher2.ui.component.Banner
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import kotlinx.serialization.Serializable
import kotlinx.coroutines.launch

@Serializable
data object TweaksSettingsRoute : NavKey

@Composable
fun TweaksSettingsScreen() {
    val vm: TweaksSettingsScreenVM = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()

    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        scope.launch { vm.refreshBackendState() }
    }
    de.mm20.launcher2.ui.component.PrivilegedConnectionEffect {
        scope.launch { vm.refreshBackendState() }
    }

    val backendStatusSummary = when {
        state.isRootAvailable && state.isShizukuAvailable -> stringResource(I18nR.string.freeze_backend_root) + " · " + stringResource(I18nR.string.freeze_backend_shizuku)
        state.isRootAvailable -> stringResource(I18nR.string.freeze_backend_root)
        state.isShizukuAvailable -> stringResource(I18nR.string.freeze_backend_shizuku)
        else -> stringResource(I18nR.string.hf_freeze_disconnected)
    }

    PreferenceScreen(
        title = { Text(stringResource(I18nR.string.tweaks_title)) },
    ) {
        item {
            Banner(
                text = stringResource(I18nR.string.tweaks_banner) + " " + backendStatusSummary,
                icon = BaseR.drawable.settings_24px,
            )
        }

        if (state.checked && state.supported.isEmpty() && state.hasPrivilegedBackend) {
            item {
                Text(
                    stringResource(I18nR.string.virtual_telemetry_unavailable),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        if (state.supported.isNotEmpty()) item {
            androidx.compose.material3.Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                androidx.compose.foundation.layout.Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = stringResource(I18nR.string.tweaks_warning_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = stringResource(I18nR.string.tweaks_warning_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f)
                    )
                }
            }
        }

        if (state.supported.isNotEmpty() || state.persistOnBoot) item {
            PreferenceCategory(title = stringResource(I18nR.string.tweaks_cat_boot)) {
                SwitchPreference(
                    title = stringResource(I18nR.string.tweaks_persist_boot),
                    summary = stringResource(I18nR.string.tweaks_persist_boot_sum),
                    value = state.persistOnBoot,
                    enabled = state.persistOnBoot || state.hasPrivilegedBackend && state.supported.isNotEmpty(),
                    onValueChanged = vm::togglePersistOnBoot,
                )
            }
        }

        for ((category, rows) in tweakGroups) {
            val visible = rows.filter { it.tweak in state.supported }
            if (visible.isEmpty()) continue
            item {
                PreferenceCategory(title = stringResource(category)) {
                    visible.forEach { row ->
                        val on = state.enabled[row.tweak] == true
                        de.mm20.launcher2.ui.component.TelosFeatureCard(
                            title = stringResource(row.title),
                            summary = stringResource(if (state.hasPrivilegedBackend) row.summary else I18nR.string.tweaks_requires_privileged),
                            icon = BaseR.drawable.settings_24px,
                            accent = de.mm20.launcher2.ui.component.TelosCyber.NeonOrange,
                            checked = on,
                            checkedEnabled = state.hasPrivilegedBackend,
                            onCheckedChange = { vm.toggle(row.tweak, it) },
                            onClick = { if (state.hasPrivilegedBackend) vm.toggle(row.tweak, !on) },
                        )
                    }
                }
            }
        }
    }
}

private data class TweakRow(val tweak: DeviceTweak, val title: Int, val summary: Int)

private val tweakGroups = listOf(
    I18nR.string.tweaks_cat_display to listOf(
        TweakRow(DeviceTweak.ClockSeconds, I18nR.string.tweaks_clock_seconds, I18nR.string.tweaks_clock_seconds_sum),
        TweakRow(DeviceTweak.PeakRefresh120, I18nR.string.tweaks_peak_refresh, I18nR.string.tweaks_peak_refresh_sum),
        TweakRow(DeviceTweak.AlwaysOnDisplay, I18nR.string.tweaks_aod, I18nR.string.tweaks_aod_sum),
    ),
    I18nR.string.tweaks_cat_sound to listOf(
        TweakRow(DeviceTweak.LegacySafeVolume, I18nR.string.tweaks_disable_safe_volume, I18nR.string.tweaks_disable_safe_volume_sum),
        TweakRow(DeviceTweak.CallVibration, I18nR.string.tweaks_call_vibrate, I18nR.string.tweaks_call_vibrate_sum),
    ),
    I18nR.string.tweaks_cat_network to listOf(
        TweakRow(DeviceTweak.MobileDataAlwaysOn, I18nR.string.tweaks_mobile_data_always, I18nR.string.tweaks_mobile_data_always_sum),
    ),
)
