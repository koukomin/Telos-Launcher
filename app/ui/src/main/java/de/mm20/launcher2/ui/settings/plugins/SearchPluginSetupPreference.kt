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
import de.mm20.launcher2.ui.component.preferences.GuardedPreference

@Composable
internal fun SearchPluginSetupPreference(
    state: PluginState?,
    context: Context,
    preference: @Composable () -> Unit,
) {
    GuardedPreference(
        locked = state is PluginState.SetupRequired,
        onUnlock = {
            try {
                (state as PluginState.SetupRequired).setupActivity.sendWithBackgroundPermission(context)
            } catch (e: PendingIntent.CanceledException) {
                CrashReporter.logException(e)
            }
        },
        description = (state as? PluginState.SetupRequired)?.message
            ?: stringResource(id = I18nR.string.plugin_state_setup_required),
        icon = BaseR.drawable.error_24px,
        unlockLabel = stringResource(id = I18nR.string.plugin_action_setup),
        preference = preference,
    )
}
