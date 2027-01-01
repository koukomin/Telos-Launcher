package de.mm20.launcher2.ui.settings.tweaks
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.appmanagement.tweaks.DeviceTweak
import de.mm20.launcher2.ui.component.Banner
import de.mm20.launcher2.ui.component.telosAccentFor
import de.mm20.launcher2.ui.component.TelosFeatureCard
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.layout.UiRadius
import de.mm20.launcher2.ui.layout.UiSpacing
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

    val snackbarHostState = remember { SnackbarHostState() }
    val toggleFailedMessage = stringResource(I18nR.string.sysui_a_tweaks_toggle_failed)
    LaunchedEffect(state.toggleFailures) {
        if (state.toggleFailures > 0) {
            snackbarHostState.showSnackbar(toggleFailedMessage)
        }
    }
    var rechecking by remember { mutableStateOf(false) }

    // Never claim "disconnected" before the first probe has finished.
    val backendStatusSummary = when {
        !state.checked -> stringResource(I18nR.string.sysui_a_tweaks_checking)
        state.isRootAvailable && state.isShizukuAvailable -> stringResource(I18nR.string.freeze_backend_root) + " · " + stringResource(I18nR.string.freeze_backend_shizuku)
        state.isRootAvailable -> stringResource(I18nR.string.freeze_backend_root)
        state.isShizukuAvailable -> stringResource(I18nR.string.freeze_backend_shizuku)
        else -> stringResource(I18nR.string.hf_freeze_disconnected)
    }
    val unsupportedSuffix = "\n" + stringResource(I18nR.string.sysui_a_tweaks_unsupported)
    val requiresPrivilegedSuffix = "\n" + stringResource(I18nR.string.tweaks_requires_privileged)
    val pendingSuffix = "\n" + stringResource(I18nR.string.sysui_a_tweaks_pending)

    Box(Modifier.fillMaxSize()) {
        PreferenceScreen(
            title = { Text(stringResource(I18nR.string.tweaks_title)) },
        ) {
            item(key = "banner") {
                if (state.checked && !state.hasPrivilegedBackend) {
                    Banner(
                        text = stringResource(I18nR.string.sysui_a_tweaks_no_backend),
                        icon = BaseR.drawable.warning_24px,
                        primaryAction = {
                            TextButton(
                                enabled = !rechecking,
                                onClick = {
                                    rechecking = true
                                    scope.launch {
                                        try {
                                            vm.refreshBackendState()
                                        } finally {
                                            rechecking = false
                                        }
                                    }
                                },
                            ) {
                                Text(
                                    stringResource(
                                        if (rechecking) {
                                            I18nR.string.sysui_a_tweaks_checking
                                        } else {
                                            I18nR.string.sysui_a_tweaks_recheck
                                        },
                                    ),
                                )
                            }
                        },
                    )
                } else {
                    Banner(
                        text = stringResource(I18nR.string.tweaks_banner) + " " + backendStatusSummary,
                        icon = BaseR.drawable.settings_24px,
                    )
                }
            }

            if (!state.checked) {
                item(key = "checking") {
                    Row(
                        Modifier
                            .padding(horizontal = UiSpacing.Content, vertical = UiSpacing.Small)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.padding(end = UiSpacing.Small))
                        Text(
                            stringResource(I18nR.string.sysui_a_tweaks_checking),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (state.checked && state.supported.isEmpty() && state.hasPrivilegedBackend) {
                item(key = "unavailable") {
                    Text(
                        stringResource(I18nR.string.virtual_telemetry_unavailable),
                        modifier = Modifier.padding(horizontal = UiSpacing.Content),
                    )
                }
            }

            if (state.checked && state.supported.isNotEmpty()) item(key = "warning") {
                Surface(
                    shape = RoundedCornerShape(UiRadius.Medium),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = UiSpacing.Content, vertical = UiSpacing.XSmall + UiSpacing.XSmall / 2),
                ) {
                    Column(modifier = Modifier.padding(UiSpacing.Medium)) {
                        Text(
                            text = stringResource(I18nR.string.tweaks_warning_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = stringResource(I18nR.string.tweaks_warning_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f),
                        )
                    }
                }
            }

            if (state.checked && (state.supported.isNotEmpty() || state.persistOnBoot)) item(key = "boot") {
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

            if (state.checked) {
                for ((category, rows) in tweakGroups) {
                    item(key = "tweak_group_$category") {
                        PreferenceCategory(title = stringResource(category)) {
                            rows.forEach { row ->
                                val supported = row.tweak in state.supported
                                val pending = row.tweak in state.pendingTweaks
                                val on = state.enabled[row.tweak] == true
                                TelosFeatureCard(
                                    title = stringResource(row.title),
                                    // The real summary is always visible; the reason a tweak
                                    // cannot be changed is appended instead of replacing it.
                                    summary = stringResource(row.summary) + when {
                                        pending -> pendingSuffix
                                        // Without a backend, support is unknown, not "unsupported".
                                        !state.hasPrivilegedBackend -> requiresPrivilegedSuffix
                                        !supported -> unsupportedSuffix
                                        else -> ""
                                    },
                                    icon = BaseR.drawable.settings_24px,
                                    accent = telosAccentFor(3),
                                    checked = on,
                                    checkedEnabled = supported && state.hasPrivilegedBackend && !pending,
                                    onCheckedChange = { vm.toggle(row.tweak, it) },
                                    // TelosFeatureCard ignores onClick in toggle mode; the
                                    // switch semantics above are the single interaction.
                                    onClick = {},
                                )
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(UiSpacing.Content),
        )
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
