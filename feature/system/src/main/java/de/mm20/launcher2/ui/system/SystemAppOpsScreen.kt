package de.mm20.launcher2.ui.system

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.scaffold.TelosAppScaffold
import kotlinx.serialization.Serializable

@Serializable
data class SystemAppOpsRoute(val packageName: String? = null) : NavKey

@Composable
fun SystemAppOpsScreen(packageName: String? = null) {
    TelosAppScaffold(
        title = stringResource(I18nR.string.telos_apps_tab_appops),
        accentColor = TelosCyber.NeonOrange,
    ) { innerPadding ->
        if (Build.VERSION.SDK_INT >= 35) {
            Box(Modifier.fillMaxSize().padding(innerPadding)) {
                dev.izumi.appopsnext.EmbeddedAppOpsScreen(packageName)
            }
        }
    }
}

/** Called off Main; background policy recovery is enabled only after this feature was explicitly opened. */
suspend fun restoreSystemAppOps(context: android.content.Context) {
    if (
        android.os.Build.VERSION.SDK_INT >= 35 &&
            context
                .getSharedPreferences("appopsnext_host", android.content.Context.MODE_PRIVATE)
                .getBoolean("enabled", false)
    ) {
        dev.izumi.appopsnext.AppOpsNextApplication.get(context)
    }
}
