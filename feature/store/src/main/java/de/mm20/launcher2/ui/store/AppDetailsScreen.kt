package de.mm20.launcher2.ui.store

import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.ui.res.stringResource
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.produceState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import coil.compose.AsyncImage
import de.mm20.launcher2.ui.common.TelosActivityIntents
import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.parser.StoreUrlParser
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.media.MediaFrame
import kotlinx.serialization.Serializable
import java.text.DateFormat
import java.util.Date
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

internal suspend fun installedBy(context: android.content.Context, packageName: String): String? =
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        runCatching {
            de.mm20.launcher2.compat.PackageManagerCompat
                .getInstallSource(context.packageManager, packageName).installingPackageName
        }.getOrNull()
    }

@Serializable
data class AppDetailsRoute(val itemId: String) : NavKey

@Composable
fun AppDetailsScreen(itemId: String) {
    val viewModel: StoreViewModel = viewModel()
    val context = LocalContext.current
    val backStack = LocalBackStack.current

    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val row = rows.firstOrNull { it.item.id == itemId }
    val installStates by viewModel.installStates.collectAsStateWithLifecycle()
    val checking by viewModel.checking.collectAsStateWithLifecycle()

    StoreUpdateConsent(viewModel)
    MediaFrame(row?.item?.displayName ?: stringResource(I18nR.string.cfit_store_app_not_found)) {
        if (row == null) {
            // Rows load asynchronously and an item can be removed while open:
            // never leave a blank screen with no way to tell which happened.
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator()
                    Text(
                        stringResource(I18nR.string.cfit_store_app_not_found),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        stringResource(I18nR.string.cfit_store_app_not_found_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = { backStack.removeLastOrNull() }) {
                        Text(stringResource(I18nR.string.cfit_store_back))
                    }
                }
            }
            return@MediaFrame
        }
        val item = row.item
        val installerLabel by produceState<String?>(null, item.packageName, item.installedVersionCode) {
            value = if (item.installedVersionCode == null) null else installedBy(context, item.packageName)?.let { installer ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching {
                        val pm = context.packageManager
                        pm.getApplicationLabel(pm.getApplicationInfo(installer, 0)).toString()
                    }.getOrDefault(installer)
                }
            }
        }
        val o = row.options
        var confirmRemove by remember { mutableStateOf(false) }
        var renaming by remember { mutableStateOf(false) }
        var filterText by remember(item.source) { mutableStateOf(sourceRegex(item.source).orEmpty()) }
        var prerelease by remember(item.source) { mutableStateOf(sourcePrerelease(item.source)) }
        var category by remember(item.id) { mutableStateOf(o.category) }
        var note by remember(item.id) { mutableStateOf(o.note) }

        val screenshotUrls = remember(item.latestRelease?.changelog) {
            val changelog = item.latestRelease?.changelog.orEmpty()
            val regex = Regex("""(!\[.*?\]\((https?://\S+?\.(?:png|jpg|jpeg|webp|gif))\)|src=["'](https?://\S+?\.(?:png|jpg|jpeg|webp|gif))["']|https?://\S+?\.(?:png|jpg|jpeg|webp|gif))""", RegexOption.IGNORE_CASE)
            regex.findAll(changelog).mapNotNull {
                it.groups[2]?.value ?: it.groups[3]?.value ?: it.groups[1]?.value?.takeIf { u -> u.startsWith("http") }
            }.distinct().toList()
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 840.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                // Play-level hero: large icon, clear hierarchy, no neon chrome.
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Box(Modifier.padding(8.dp)) {
                            AppIcon(item.packageName, item.displayName, 72, item.installedVersionCode, item.source)
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.displayName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (item.packageName == "unknown.package") stringResource(I18nR.string.hf_store_package_unknown) else item.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val installerPkg by produceState<String?>(null, item.packageName) {
                            value = installedBy(context, item.packageName)
                        }
                        val pkg = installerPkg
                        installerLabel?.let { label: String ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 2.dp)
                            ) {
                                if (pkg != null && pkg.length > 0 && pkg != context.packageName) {
                                    AppIcon(packageName = pkg, name = label, size = 18)
                                }
                                Text(
                                    text = stringResource(I18nR.string.hf_store_source) + ": " + label,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Text(item.source.summary(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            val fdroidSource = item.source as? AppSource.FDroid
            if (fdroidSource != null) {
                item(key = "fdroid-media:${fdroidSource.repoUrl}:${fdroidSource.packageName}") {
                    StoreFdroidMediaCarousel(fdroidSource, item.displayName, screenshotUrls)
                }
            } else if (screenshotUrls.isNotEmpty()) {
                item {
                    Card(stringResource(I18nR.string.cfit_store_screenshots)) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                        ) {
                            items(screenshotUrls.withIndex().toList(), key = { it.value }) { (index, url) ->
                                AsyncImage(
                                    model = url,
                                    contentDescription = stringResource(I18nR.string.cfit_store_screenshot_desc, item.displayName, index + 1),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(168.dp)
                                        .aspectRatio(9f / 16f)
                                        .clip(MaterialTheme.shapes.medium)
                                        .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                                            context.startActivity(
                                                TelosActivityIntents.photoViewer(context, listOf(url), 0)
                                            )
                                        },
                                )
                            }
                        }
                    }
                }
            }
            item {
                // Stats row (only real data; no fake ratings/downloads).
                val stats = listOfNotNull(
                    item.latestRelease?.size?.let { formatBytes(it) to stringResource(I18nR.string.hf_store_size) },
                    item.latestRelease?.version?.let { "v$it" to stringResource(I18nR.string.hf_store_latest) },
                    item.installedVersionName?.let { "v$it" to stringResource(I18nR.string.hf_store_installed) },
                    item.latestRelease?.publishedAt?.let {
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)) to stringResource(I18nR.string.hf_store_published)
                    },
                )
                if (stats.isNotEmpty()) {
                    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            stats.take(4).forEachIndexed { index, (value, label) ->
                                if (index > 0) {
                                    VerticalDivider(Modifier.height(36.dp))
                                }
                                Column(
                                    Modifier.weight(1f).semantics { contentDescription = "$label: $value" },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                }
                            }
                        }
                    }
                }
            }
            // Sticky primary action stays reachable while scrolling long changelogs.
            stickyHeader {
                Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StoreActionButton(row, installStates[item.id] ?: StoreInstallUiState.Idle) { viewModel.onAppActionClicked(item) }
                            OutlinedButton(onClick = { viewModel.checkOne(item) }, enabled = !checking && row.options.checkForUpdates) {
                                if (checking) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text(stringResource(I18nR.string.hc_check_now))
                            }
                        }
                        StoreTransferProgress(item.id)
                    }
                }
            }
            item {
                Card(stringResource(I18nR.string.hf_store_versions)) {
                    InfoLine(stringResource(I18nR.string.hf_store_installed), item.installedVersionName?.let { "v$it" } ?: if (item.installedVersionCode != null) stringResource(I18nR.string.hf_store_version_code, item.installedVersionCode.toString()) else stringResource(I18nR.string.hf_store_not_installed))
                    InfoLine(stringResource(I18nR.string.hf_store_latest), item.latestRelease?.version?.let { "v$it" } ?: stringResource(I18nR.string.hf_store_not_checked))
                    InfoLine(stringResource(I18nR.string.cfit_store_source_provider), item.source.summary())
                    item.latestRelease?.size?.let { InfoLine(stringResource(I18nR.string.hf_store_size), formatBytes(it)) }
                    item.latestRelease?.publishedAt?.let { InfoLine(stringResource(I18nR.string.hf_store_published), DateFormat.getDateInstance().format(Date(it))) }
                    item.lastCheckedAt?.let { InfoLine(stringResource(I18nR.string.hf_store_last_checked), DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))) }
                    StoreVersionHistory(row, onOpenRelease = viewModel::openUrl)
                    if (row.updateAvailable) {
                        TextButton(onClick = { viewModel.setOptions(item.id) { it.copy(skippedVersion = item.latestRelease?.version) } }, contentPadding = PaddingValues(0.dp)) {
                            Text(stringResource(I18nR.string.hc_skip_this_version))
                        }
                    }
                    if (o.skippedVersion != null) {
                        TextButton(onClick = { viewModel.setOptions(item.id) { it.copy(skippedVersion = null) } }, contentPadding = PaddingValues(0.dp)) {
                            Text(stringResource(I18nR.string.hc_stop_skipping_version, o.skippedVersion.orEmpty()))
                        }
                    }
                }
            }
            item.latestRelease?.changelog?.takeIf { it.isNotBlank() }?.let { changelog ->
                item {
                    var expanded by remember(item.id, changelog) { mutableStateOf(false) }
                    Card(stringResource(I18nR.string.hf_store_changelog)) {
                        de.mm20.launcher2.ui.component.markdown.MarkdownText(
                            text = if (expanded) changelog else changelog.take(4000),
                            onTextChange = {}, // Read-only viewer
                        )
                        if (changelog.length > 4000) {
                            TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
                                Text(stringResource(if (expanded) I18nR.string.hc_close else I18nR.string.telos_link_router_expand))
                            }
                        }
                    }
                }
            }
            if (item.installedVersionCode != null) item {
                OutlinedButton(onClick = {
                    backStack.add(de.mm20.launcher2.ui.system.SystemAppDetailsRoute(item.packageName))
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(I18nR.string.preference_search_apps_show_details))
                }
            }
            item {
                Card(stringResource(I18nR.string.hf_store_app_settings)) {
                    SwitchLine(
                        stringResource(I18nR.string.store_check_updates_per_app),
                        stringResource(I18nR.string.store_check_updates_per_app_summary),
                        o.checkForUpdates,
                    ) { v -> viewModel.setOptions(item.id) { it.copy(checkForUpdates = v) } }
                    if (!item.isTelosLauncher(context.packageName)) {
                        SwitchLine(stringResource(I18nR.string.telos_store_auto_title), stringResource(I18nR.string.telos_store_auto_explanation), o.autoUpdate ?: viewModel.global.value.autoInstall) { v ->
                            viewModel.setOptions(item.id) { it.copy(autoUpdate = v) }
                        }
                    }
                    SwitchLine(stringResource(I18nR.string.hf_store_track_only), stringResource(I18nR.string.hf_store_track_only_desc), o.trackOnly) { v ->
                        viewModel.setOptions(item.id) { it.copy(trackOnly = v) }
                    }
                    SwitchLine(stringResource(I18nR.string.hf_store_pin), stringResource(I18nR.string.hf_store_pin_desc), o.pinned) { v ->
                        viewModel.setOptions(item.id) { it.copy(pinned = v) }
                    }
                    SwitchLine(stringResource(I18nR.string.hf_store_exclude_bg), stringResource(I18nR.string.hf_store_exclude_bg_desc), o.excludeFromBackground) { v ->
                        viewModel.setOptions(item.id) { it.copy(excludeFromBackground = v) }
                    }
                    OutlinedTextField(
                        category, { category = it; viewModel.setOptions(item.id) { o2 -> o2.copy(category = it.trim()) } },
                        label = { Text(stringResource(I18nR.string.hc_category)) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    OutlinedTextField(
                        note, { note = it; viewModel.setOptions(item.id) { o2 -> o2.copy(note = it) } },
                        label = { Text(stringResource(I18nR.string.hc_note)) }, modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = { renaming = true }, contentPadding = PaddingValues(0.dp)) { Text(stringResource(I18nR.string.hc_rename)) }
                }
            }
            if (hasFilter(item.source)) {
                item {
                    Card(stringResource(I18nR.string.hf_store_which_file)) {
                        OutlinedTextField(
                            filterText, { filterText = it }, label = { Text(stringResource(I18nR.string.hc_file_name_filter_regular_expression)) }, singleLine = true,
                            supportingText = { Text(stringResource(I18nR.string.hc_for_example_arm64_or_universal_empty_mea)) },
                            isError = filterText.isNotBlank() && runCatching { Regex(filterText) }.isFailure,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (hasPrerelease(item.source)) SwitchLine(stringResource(I18nR.string.hf_store_prereleases), null, prerelease) { prerelease = it }
                        Button(onClick = { viewModel.setSourceFilter(item, filterText, prerelease) }, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(I18nR.string.hc_apply_and_check)) }
                    }
                }
            }
            item {
                Card(stringResource(I18nR.string.hf_store_source)) {
                    Text(StoreUrlParser.toUrl(item.source), style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        OutlinedButton(onClick = { viewModel.openUrl(StoreUrlParser.toUrl(item.source)) }) { Text(stringResource(I18nR.string.hc_open)) }
                        OutlinedButton(onClick = {
                            val link = "obtainium://add/" + StoreUrlParser.toUrl(item.source)
                            context.startActivity(
                                Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link), null)
                            )
                        }) { Text(stringResource(I18nR.string.hc_share_link)) }
                    }
                }
            }
            item {
                val similar = remember(item.packageName) {
                    de.mm20.launcher2.store.catalog.RecommendedApps.all.filterNot { it.packageName == item.packageName }.take(6)
                }
                if (similar.isNotEmpty()) {
                    Card(stringResource(I18nR.string.store_similar_apps_title)) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                        ) {
                            items(similar, key = { it.name }) { rec ->
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.width(160.dp).clickable(
                                        onClickLabel = stringResource(I18nR.string.cfit_store_install_app, rec.name),
                                    ) {
                                        viewModel.addRecommended(rec) { _ -> }
                                    }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AppIcon(rec.packageName, rec.name, 40, source = rec.source)
                                        Text(rec.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            stringResource(I18nR.string.action_install),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    TextButton(onClick = { confirmRemove = true }) { Text(stringResource(I18nR.string.hc_remove_from_list)) }
                    if (item.installedVersionCode != null) TextButton(onClick = { viewModel.uninstall(item) }) { Text(stringResource(I18nR.string.hc_uninstall_app)) }
                }
            }
        }

        if (confirmRemove) {
            TelosDialog(
                containerColor = virtualAppPopup(),
                onDismissRequest = { confirmRemove = false },
                title = { TelosCyberHeading {  Text(stringResource(I18nR.string.hc_remove_item_question, item.displayName))  } },
                text = { Text(stringResource(I18nR.string.hc_it_is_only_removed_from_this_list_the_in)) },
                confirmButton = {
                    TextButton(onClick = { viewModel.remove(item); confirmRemove = false; backStack.removeLastOrNull() }) { Text(stringResource(I18nR.string.hc_remove)) }
                },
                dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(I18nR.string.hc_cancel)) } },
            )
        }
        if (renaming) {
            var name by remember { mutableStateOf(item.displayName) }
            TelosDialog(
                containerColor = virtualAppPopup(),
                onDismissRequest = { renaming = false },
                title = { TelosCyberHeading {  Text(stringResource(I18nR.string.hc_rename))  } },
                text = {
                    OutlinedTextField(
                        name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        isError = name.isBlank(),
                        supportingText = if (name.isBlank()) {
                            { Text(stringResource(I18nR.string.cfit_store_name_required)) }
                        } else null,
                    )
                },
                confirmButton = {
                    TextButton(
                        enabled = name.isNotBlank(),
                        onClick = { viewModel.rename(item, name); renaming = false },
                    ) { Text(stringResource(I18nR.string.hc_save)) }
                },
                dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(I18nR.string.hc_cancel)) } },
            )
        }
    }
}

private fun sourceRegex(s: AppSource): String? = when (s) {
    is AppSource.GitHub -> s.assetNameRegex
    is AppSource.GitLab -> s.assetNameRegex
    is AppSource.Gitea -> s.assetNameRegex
    is AppSource.SourceForge -> s.assetNameRegex
    is AppSource.Html -> s.linkRegex
    else -> null
}

private fun sourcePrerelease(s: AppSource): Boolean = when (s) {
    is AppSource.GitHub -> s.includePrereleases
    is AppSource.GitLab -> s.includePrereleases
    is AppSource.Gitea -> s.includePrereleases
    else -> false
}

private fun hasFilter(s: AppSource) = s is AppSource.GitHub || s is AppSource.GitLab || s is AppSource.Gitea || s is AppSource.SourceForge || s is AppSource.Html
private fun hasPrerelease(s: AppSource) = s is AppSource.GitHub || s is AppSource.GitLab || s is AppSource.Gitea

@Composable
private fun Card(title: String, content: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 8.dp))
            content()
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    // Root cause of the vertical-letters bug: the unweighted value Text measured
    // at its full intrinsic width first, squeezing the weighted label to ~1 char.
    // Both sides now share the row; long values wrap on the right, never crush
    // the label. Stack when the value is very long (source paths/URLs).
    if (value.length > 42) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth())
        }
    } else {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                label,
                Modifier.weight(0.42f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                value,
                Modifier.weight(0.58f),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun SwitchLine(label: String, description: String?, value: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label)
            description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = value, onCheckedChange = onChange, enabled = enabled)
    }
}
