package de.mm20.launcher2.ui.sync

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.*
import java.text.DateFormat
import java.util.Date
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
fun SyncHistory(jobId: String? = null, selectedTab: Int? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val setup by SyncStore.state.collectAsStateWithLifecycle()
    var ownTab by remember { mutableIntStateOf(1) }
    val tab = selectedTab ?: ownTab
    var filter by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var conflict by remember { mutableStateOf<HistoryItem?>(null) }
    val dates = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    fun restore(item: HistoryItem, copy: Boolean, confirmed: Boolean = false) {
        var ask = false
        scope.syncAction(context, { conflict = if (ask) item else null }) {
            val cli = AndroidCli(context).apply { detect() }
            if (!copy && !confirmed && !item.version && cli.stat(item.original) != null) ask = true
            else SyncEngine(context, cli).restore(item, copy)
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (selectedTab == null) SyncHistoryTabs(tab, false) { ownTab = it }
        LaunchedEffect(Unit) { scope.syncAction(context) {} }
        TelosCommandHud(emptyList(), searchQuery = query, onSearchQueryChange = { query = it }, searchPlaceholder = stringResource(I18nR.string.hc_search))
        Strip { listOf(stringResource(I18nR.string.net_dns_filter_all), stringResource(I18nR.string.preference_search_localfiles), stringResource(I18nR.string.au_files_cloud_default_name), stringResource(I18nR.string.dl_category_auto), stringResource(I18nR.string.tsync_manual_label)).forEachIndexed { i, label ->
            TelosTechPill(label, filter == i, { filter = i })
        } }
        val groups = setup?.items.orEmpty().filter {
            (jobId == null || jobId == it.jobId) && it.version == (tab == 2) &&
                (it.jobName.contains(query, true) || it.original.contains(query, true)) && when (filter) {
                1 -> !it.cloud
                2 -> it.cloud
                3 -> !it.manual
                4 -> it.manual
                else -> true
            }
        }.sortedByDescending { it.deletedAt }.groupBy { it.jobId }
        if (groups.isEmpty()) Surface(shape = MaterialTheme.shapes.large, color = virtualAppPopup()) {
            Text(stringResource(I18nR.string.od_no_results), Modifier.fillMaxWidth().padding(20.dp))
        }
        groups.values.forEach { items ->
            TelosCyberSectionLabel(items.first().jobName)
            items.forEach { item ->
                Column(
                    Modifier.fillMaxWidth().telosTechSurface().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SyncBadge(if (item.cloud) "cloud" else "local")
                        Column(Modifier.weight(1f)) {
                            Text(item.original.substringAfterLast('/'), style = MaterialTheme.typography.titleMedium)
                            Text(item.original, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    val origin = stringResource(if (item.manual) I18nR.string.tsync_manual_label else I18nR.string.tsync_auto_label)
                    Text("${dates.format(Date(item.deletedAt))} · ${item.size} B · $origin",
                        style = MaterialTheme.typography.bodySmall)
                    if (!item.version) Text((if (item.override) stringResource(I18nR.string.tsync_override_label) + " · " else "") + (item.expiresAt?.let { dates.format(Date(it)) } ?: stringResource(I18nR.string.au3_commsfreeze_never)))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({ restore(item, false) }) { Text(stringResource(if (item.version) I18nR.string.tsync_rollback_label else I18nR.string.hc_restore)) }
                        TextButton({ restore(item, true) }) { Text(stringResource(I18nR.string.tsync_restore_copy_label)) }
                    }
                }
            }
        }
    }
    conflict?.let { item ->
        TelosDialog(containerColor = virtualAppPopup(), onDismissRequest = { conflict = null }, title = { Text(stringResource(I18nR.string.tsync_exists_label)) }, text = { Text(item.original) },
            confirmButton = { TextButton({ restore(item, false, true) }) { Text(stringResource(I18nR.string.widget_action_replace)) } },
            dismissButton = { TextButton({ restore(item, true) }) { Text(stringResource(I18nR.string.tsync_keep_both_label)) } })
    }
}

@Composable
fun SyncHistoryTabs(tab: Int, showKados: Boolean, select: (Int) -> Unit) {
    Strip {
        if (showKados) TelosTechPill("Kados", tab == 0, { select(0) })
        TelosTechPill("Telos Sync", tab == 1, { select(1) })
        TelosTechPill(stringResource(I18nR.string.hf_store_versions), tab == 2, { select(2) })
    }
}
