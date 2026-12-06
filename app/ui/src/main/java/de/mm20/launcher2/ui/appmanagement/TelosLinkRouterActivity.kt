package de.mm20.launcher2.ui.appmanagement

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import de.mm20.launcher2.applock.SettingsDeepLinkContract
import de.mm20.launcher2.appmanagement.TelosUrlSanitizer
import de.mm20.launcher2.base.BrowserPackageCache
import de.mm20.launcher2.comms.youtube.YouTubeWebLinks
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.parser.StoreUrlParser
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.media.youtube.telosYouTubeIntent
import de.mm20.launcher2.ui.theme.LauncherTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

class TelosLinkRouterActivity : ComponentActivity() {
    private val freeze: FreezeManager by inject()
    private var launchJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.dataString?.takeIf { intent.action == Intent.ACTION_VIEW }
            ?.let(TelosUrlSanitizer::webUrl)
        if (url == null || !BrowserPackageCache.enabled(this)) {
            finish()
            return
        }
        lifecycleScope.launch {
            val targets = withContext(Dispatchers.IO) { targets(url) }
            val favorite = BrowserPackageCache.defaultBrowser(this@TelosLinkRouterActivity)
            if (savedInstanceState == null && favorite in targets.map { it.packageName } &&
                favorite != null && openPackage(url, favorite)) {
                finish()
                return@launch
            }
            showChooser(url, targets)
        }
    }

    @Suppress("DEPRECATION")
    private fun targets(url: String): List<LinkTarget> {
        val installed = BrowserPackageCache.refresh(this) + packageManager
            .queryIntentActivities(webIntent(url), PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo.packageName }
        return (installed - packageName).mapNotNull { target ->
            browserLabel(this, target)?.let { LinkTarget(target, it, freeze.isFrozen(target)) }
        }.sortedBy { it.label.lowercase() }
    }

    private suspend fun openPackage(url: String, target: String): Boolean = try {
        val allowed = withContext(Dispatchers.IO) { freeze.temporarilyThawForExternalLaunch(target) }
        if (allowed) startActivity(webIntent(url).setPackage(target))
        allowed
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    private fun showChooser(url: String, targets: List<LinkTarget>) {
        val music = YouTubeWebLinks.musicTarget(url)
        val storeSource = StoreUrlParser.parseUrl(url)
        val showStore = storeSource != null && storeSource !is AppSource.Html
        setContent {
            var failed by remember { mutableStateOf(false) }
            LauncherTheme(wallpaperGlass = false) {
                AlertDialog(
                    onDismissRequest = ::finish,
                    containerColor = virtualAppPopup(),
                    title = { Text(stringResource(I18nR.string.link_router_title)) },
                    text = {
                        Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                            Text(url, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            if (failed || targets.isEmpty() && music == null && !showStore) {
                                Text(stringResource(I18nR.string.link_router_no_handler), color = MaterialTheme.colorScheme.error)
                            }
                            if (music != null) {
                                TextButton(onClick = {
                                    if (launchJob?.isActive != true) {
                                        startActivity(telosYouTubeIntent(this@TelosLinkRouterActivity, url, music))
                                        finish()
                                    }
                                }) { Text(stringResource(I18nR.string.link_router_media)) }
                            }
                            if (showStore) {
                                TextButton(onClick = {
                                    if (launchJob?.isActive != true) {
                                        startActivity(
                                            Intent().setClassName(
                                                this@TelosLinkRouterActivity,
                                                requireNotNull(SettingsDeepLinkContract.virtualAppActivityClassName(SettingsDeepLinkContract.ROUTE_STORE)),
                                            )
                                                .putExtra(SettingsDeepLinkContract.EXTRA_ROUTE, SettingsDeepLinkContract.ROUTE_STORE)
                                                .putExtra(SettingsDeepLinkContract.EXTRA_STORE_URL, url),
                                        )
                                        finish()
                                    }
                                }) { Text(stringResource(I18nR.string.link_router_store)) }
                            }
                            targets.forEach { target ->
                                TextButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        if (launchJob?.isActive != true) launchJob = lifecycleScope.launch {
                                            if (openPackage(url, target.packageName)) finish() else failed = true
                                        }
                                    },
                                ) {
                                    Text(if (target.frozen) stringResource(I18nR.string.link_router_frozen, target.label) else target.label)
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = ::finish) { Text(stringResource(android.R.string.cancel)) }
                    },
                )
            }
        }
    }
}

private data class LinkTarget(val packageName: String, val label: String, val frozen: Boolean)

private fun webIntent(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)

@Suppress("DEPRECATION")
private fun browserLabel(context: Context, packageName: String): String? =
    try {
        val pm = context.packageManager
        pm.getApplicationInfo(packageName, PackageManager.MATCH_DISABLED_COMPONENTS).loadLabel(pm).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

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
                .mapNotNull { pkg -> browserLabel(context, pkg)?.let { it to pkg } }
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
