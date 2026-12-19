package de.mm20.launcher2.ui.network

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.comms.search.TelosSearch
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.api.WireguardLocalProxy
import de.mm20.launcher2.network.tor.TorController
import de.mm20.launcher2.search.WebAppShortcut
import de.mm20.launcher2.search.WebReader
import de.mm20.launcher2.searchable.SavableSearchableRepository
import de.mm20.launcher2.searchable.VisibilityLevel
import de.mm20.launcher2.ui.component.SearchEmptyState
import de.mm20.launcher2.ui.component.TelosSearchBar
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.settings.webapps.SavedWebAppEditSheet
import de.mm20.launcher2.ui.settings.webapps.WebAppsSettingsScreenVM
import de.mm20.launcher2.ui.settings.webapps.webAppBrowserLabel
import de.mm20.launcher2.ui.webapp.readerRoute
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data object NetworkWebAppsRoute : NavKey

@Composable
internal fun NetworkWebAppsScreen() {
    val saved: SavableSearchableRepository = koinInject()
    val editor: WebAppsSettingsScreenVM = viewModel()
    val context = LocalContext.current
    val tor: TorController = koinInject()
    val wireguard: WireguardLocalProxy = koinInject()
    val torSession by tor.socksSession.collectAsStateWithLifecycle()
    val localProxy by wireguard.state.collectAsStateWithLifecycle()
    val visible by remember(saved) {
        saved.get(includeTypes = listOf("webappshortcut"), minVisibility = VisibilityLevel.Default)
            .map { records -> records.filterIsInstance<WebAppShortcut>().sortedBy { (it.labelOverride ?: it.label).lowercase() } }
    }.collectAsStateWithLifecycle(initialValue = null)
    var query by rememberSaveable { mutableStateOf("") }
    var editingKey by rememberSaveable { mutableStateOf<String?>(null) }
    val results = remember(visible, query) {
        TelosSearch.filter(visible.orEmpty(), query) { listOf(it.labelOverride ?: it.label) }
    }
    PreferenceScreen(title = stringResource(I18nR.string.preference_category_app_lock_web_apps)) {
        item("search") { TelosSearchBar(query, { query = it }, stringResource(I18nR.string.netfw_search_apps)) }
        if (visible == null) {
            item("loading") { CircularProgressIndicator(Modifier.padding(16.dp)) }
        } else if (results.isEmpty() && query.isNotBlank()) {
            item("empty-search") { SearchEmptyState(query, onClear = { query = "" }) }
        } else if (results.isEmpty()) {
            item("empty") { Text(stringResource(I18nR.string.netfw_no_apps), Modifier.padding(16.dp)) }
        }
        items(results.size, key = { results[it].key }) { index ->
            val shortcut = results[index]
            val renderer = shortcut.rendererPackage
            val reader = WebReader.from(renderer)
            val mode = when {
                reader != null -> {
                    val status = if (readerRoute(reader, torSession, localProxy) != null) {
                        I18nR.string.nwg_status_up
                    } else {
                        I18nR.string.netfw_blocked
                    }
                    "${reader.network} · ${stringResource(I18nR.string.ermis_text_view)} · ${stringResource(status)}"
                }
                WebReader.reserved(renderer) -> stringResource(I18nR.string.shortcut_label_unavailable)
                renderer == null -> stringResource(I18nR.string.web_app_shortcut_renderer_embedded)
                else -> remember(renderer, context) { webAppBrowserLabel(context, renderer) }
            }
            Preference(
                icon = BaseR.drawable.language_24px,
                title = shortcut.labelOverride ?: shortcut.label,
                summary = mode,
                onClick = { editingKey = shortcut.key },
            )
        }
    }
    val selected = visible?.firstOrNull { it.key == editingKey }
    SavedWebAppEditSheet(editor, selected, onDismiss = { editingKey = null }, onSaved = { editingKey = null })
}
