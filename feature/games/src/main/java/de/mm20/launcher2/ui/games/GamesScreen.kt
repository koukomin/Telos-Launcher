package de.mm20.launcher2.ui.games

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Process
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.preferences.freeze.FreezeSettings
import de.mm20.launcher2.search.SearchService
import de.mm20.launcher2.search.VirtualApplication
import de.mm20.launcher2.searchable.SavableSearchableRepository
import de.mm20.launcher2.searchable.VisibilityLevel
import de.mm20.launcher2.store.catalog.RecommendedCategory
import de.mm20.launcher2.ui.component.AuthGate
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.VirtualAppLockPreference
import de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.common.AppLaunch
import de.mm20.launcher2.ui.games.arcade.MiniGame
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.store.StoreDashboardRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject


@Serializable
data object GamesRoute : NavKey

@Composable
fun GamesTaskGate(content: @Composable () -> Unit) {
    val backStack = LocalBackStack.current
    if (backStack.firstOrNull() != GamesRoute) {
        content()
        return
    }
    val locks: AppLockSettingsScreenVM = viewModel()
    val locked by locks.lockedVirtualApps.collectAsStateWithLifecycle(initialValue = null)
    val isLocked = locked?.contains("games") ?: return
    var unlocked by remember { mutableStateOf(!isLocked) }
    AuthGate(
        enabled = isLocked,
        title = stringResource(I18nR.string.telos_games_title),
        unlocked = unlocked,
        onUnlocked = { unlocked = true },
        onCancelled = { backStack.clear() },
        content = content,
    )
}

@Composable
fun GamesScreen() {
    val context = LocalContext.current
    val pm = context.packageManager
    val backStack = LocalBackStack.current
    val search: SearchService = koinInject()
    val saved: SavableSearchableRepository = koinInject()
    val freeze: FreezeSettings = koinInject()
    val games by remember(search, saved, freeze, pm) {
        combine(
            search.getAllApps(),
            saved.getKeys(maxVisibility = VisibilityLevel.SearchOnly, includeTypes = listOf("app")),
            freeze.hideFromLauncher,
        ) { apps, hidden, hideFrozen ->
            val hiddenKeys = hidden.toHashSet()
            apps.standardProfileApps.filter { app ->
                app !is VirtualApplication &&
                    app.user == Process.myUserHandle() &&
                    app.key !in hiddenKeys &&
                    !(hideFrozen && app.isSuspended) &&
                    pm.isGame(app.componentName.packageName)
            }
        }.flowOn(Dispatchers.IO)
    }.collectAsStateWithLifecycle(initialValue = null)

    PreferenceScreen(title = { Text(stringResource(I18nR.string.telos_games_title)) }) {
        items(MiniGame.entries, key = { "arcade_" + it.name }) { game ->
            Preference(
                title = stringResource(game.titleRes),
                icon = BaseR.drawable.sports_esports_24px,
                onClick = { backStack.add(ArcadeRoute(game)) },
            )
        }
        item {
            Preference(
                title = stringResource(I18nR.string.recommendation_category_emulators),
                icon = BaseR.drawable.sports_esports_24px,
                onClick = {
                    backStack.add(StoreDashboardRoute(recommendedCategory = RecommendedCategory.Emulators))
                },
            )
        }
        item { VirtualAppLockPreference("games") }
        val installed = games
        if (installed == null) {
            item {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator()
                    Text(stringResource(I18nR.string.cfit_games_loading))
                }
            }
        } else {
            if (installed.isEmpty()) {
                item { Preference(title = stringResource(I18nR.string.cfit_games_empty)) }
            } else {
                itemsIndexed(installed, key = { index, app -> "${app.key}#$index" }) { _, app ->
                    Preference(title = app.labelOverride ?: app.label, onClick = { AppLaunch.launch(context, app) })
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun PackageManager.isGame(packageName: String): Boolean = try {
    val info = getApplicationInfo(packageName, 0)
    info.category == ApplicationInfo.CATEGORY_GAME || info.flags and ApplicationInfo.FLAG_IS_GAME != 0
} catch (_: PackageManager.NameNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
