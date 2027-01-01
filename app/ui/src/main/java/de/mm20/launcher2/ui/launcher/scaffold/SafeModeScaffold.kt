package de.mm20.launcher2.ui.launcher.scaffold

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.LauncherStartupGuard
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.preferences.SearchBarStyle
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.launcher.scaffold.components.ScaffoldComponent
import de.mm20.launcher2.ui.launcher.scaffold.components.SearchComponent
import de.mm20.launcher2.ui.settings.SettingsActivity
import kotlinx.coroutines.launch

@Composable
internal fun SafeModeScaffold() {
    val search = remember { SearchComponent(openKeyboard = false) }
    LauncherScaffold(
        modifier = Modifier.fillMaxSize(),
        safeMode = true,
        config = ScaffoldConfiguration(
            homeComponent = SafeModeHome,
            searchComponent = search,
            swipeUp = ScaffoldGesture(search, ScaffoldAnimation.Push),
            searchBarPosition = SearchBarPosition.Bottom,
            searchBarStyle = SearchBarStyle.Solid,
            fixedSearchBar = true,
            backgroundColor = MaterialTheme.colorScheme.surface,
            wallpaperBlurRadius = 0.dp,
        ),
    )
}

private object SafeModeHome : ScaffoldComponent() {
    @Composable
    override fun Component(modifier: Modifier, insets: PaddingValues, state: LauncherScaffoldState) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val accent = MaterialTheme.colorScheme.primary
        Column(modifier.padding(insets).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Column(
                Modifier.fillMaxWidth()
                    .telosTechCard(borderColor = accent, backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow, iridescent = false)
                    .padding(16.dp),
            ) {
                Text(stringResource(I18nR.string.startup_safe_mode), color = accent, style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = {
                    scope.launch {
                        val report = LauncherStartupGuard.report(context) ?: return@launch
                        val clip = ClipData.newPlainText(context.getString(I18nR.string.startup_copy_report), report)
                        clip.description.extras = android.os.PersistableBundle().apply {
                            putBoolean("android.content.extra.IS_SENSITIVE", true)
                        }
                        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
                    }
                }) { Text(stringResource(I18nR.string.startup_copy_report), color = accent) }
                TextButton(onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)) }) {
                    Text(stringResource(I18nR.string.startup_open_settings), color = accent)
                }
                TextButton(onClick = { scope.launch { state.onSearchBarTap() } }) {
                    Text(stringResource(I18nR.string.startup_open_drawer), color = accent)
                }
                TextButton(onClick = {
                    scope.launch {
                        if (!LauncherStartupGuard.exit(context)) {
                            Toast.makeText(context, I18nR.string.startup_action_failed, Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text(stringResource(I18nR.string.startup_exit_safe_mode), color = accent) }
            }
        }
    }
}
