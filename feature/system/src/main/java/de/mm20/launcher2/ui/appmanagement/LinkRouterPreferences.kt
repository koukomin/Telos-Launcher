package de.mm20.launcher2.ui.appmanagement

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.BrowserPackageCache
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun LinkRouterPreferences() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(BrowserPackageCache.enabled(context)) }
    var selected by remember { mutableStateOf(BrowserPackageCache.defaultBrowser(context).orEmpty()) }
    var browsers by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    LaunchedEffect(enabled) {
        if (enabled) browsers = withContext(Dispatchers.IO) {
            BrowserPackageCache.refresh(context)
                .mapNotNull { pkg -> BrowserPackageCache.browserLabel(context, pkg)?.let { it to pkg } }
                .sortedBy { it.first.lowercase() }
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        SwitchPreference(
            title = stringResource(I18nR.string.link_router_title),
            summary = stringResource(I18nR.string.link_router_summary),
            value = enabled,
            onValueChanged = { value ->
                BrowserPackageCache.setEnabled(context, value)
                enabled = value
            },
        )
        if (enabled) {
            ListPreference(
                title = stringResource(I18nR.string.link_router_default),
                items = listOf(stringResource(I18nR.string.link_router_ask) to "") + browsers,
                value = selected,
                onValueChanged = { pkg ->
                    selected = pkg
                    scope.launch(Dispatchers.IO) { BrowserPackageCache.setDefaultBrowser(context, pkg.ifEmpty { null }) }
                },
            )
        }
    }
}
