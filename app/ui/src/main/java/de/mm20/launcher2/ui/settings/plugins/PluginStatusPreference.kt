package de.mm20.launcher2.ui.settings.plugins

import android.app.PendingIntent
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.crashreporter.CrashReporter
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ktx.sendWithBackgroundPermission
import de.mm20.launcher2.plugin.PluginState
import de.mm20.launcher2.plugins.PluginWithState
import de.mm20.launcher2.ui.component.preferences.GuardedPreference
import de.mm20.launcher2.ui.component.preferences.SwitchPreference

@Composable
internal fun PluginStatusPreference(
    state: PluginState?,
    context: Context,
    preference: @Composable () -> Unit,
) {
    GuardedPreference(
        locked = state is PluginState.Error || state is PluginState.SetupRequired,
        icon = if (state is PluginState.Error) BaseR.drawable.error_24px else BaseR.drawable.info_24px,
        description = when (state) {
            is PluginState.Error -> {
                stringResource(I18nR.string.plugin_state_error)
            }

            is PluginState.SetupRequired -> {
                state.message
                    ?: stringResource(I18nR.string.plugin_state_setup_required)
            }

            else -> ""
        },
        onUnlock = if (state is PluginState.SetupRequired) {
            {
                try {
                    state.setupActivity.sendWithBackgroundPermission(
                        context
                    )
                } catch (e: PendingIntent.CanceledException) {
                    CrashReporter.logException(e)
                }
            }
        } else null,
        preference = preference,
    )
}

@Composable
internal fun PluginSearchStatusSwitches(
    plugins: Iterable<PluginWithState>,
    enabledPlugins: Set<String>?,
    context: Context,
    onPluginEnabled: (String, Boolean) -> Unit,
) {
    for (plugin in plugins) {
        val state = plugin.state
        PluginStatusPreference(state, context) {
            SwitchPreference(
                title = plugin.plugin.label,
                enabled = enabledPlugins != null && state is PluginState.Ready,
                summary = (state as? PluginState.Ready)?.text
                    ?: (state as? PluginState.SetupRequired)?.message
                    ?: plugin.plugin.description,
                value = enabledPlugins?.contains(plugin.plugin.authority) == true && state is PluginState.Ready,
                onValueChanged = {
                    onPluginEnabled(
                        plugin.plugin.authority,
                        it
                    )
                },
                iconPadding = false,
            )
        }
    }
}
