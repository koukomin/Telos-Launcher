package de.mm20.launcher2.ui.sync

import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyberSectionLabel
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Composable
internal fun ConflictSelector(value: Conflict, change: (Conflict) -> Unit) {
    TelosCyberSectionLabel(stringResource(I18nR.string.tsync_conflicts_label))
    val labels = listOf(I18nR.string.tsync_keep_newest_label, I18nR.string.tsync_keep_both_label,
        I18nR.string.tsync_prefer_source_label, I18nR.string.tsync_prefer_destination_label)
    Strip { Conflict.entries.forEachIndexed { index, item ->
        TelosTechPill(stringResource(labels[index]), value == item, { change(item) })
    } }
}

@Composable
internal fun ConflictReview(job: SyncJob, entry: PreviewEntry, dismiss: () -> Unit, apply: (Conflict) -> Unit) {
    val context = LocalContext.current
    var selected by remember(job.id, entry.path) { mutableStateOf(job.conflict) }
    var sizes by remember(job.id, entry.path) { mutableStateOf<Pair<Long?, Long?>?>(null) }
    var failure by remember(job.id, entry.path) { mutableStateOf<SyncFailure?>(null) }
    LaunchedEffect(job.id, entry.path) {
        try {
            sizes = withContext(Dispatchers.IO) {
                SyncStore.lock.withLock {
                    val cli = AndroidCli(context).apply { detect() }
                    val file = relative(entry.path)
                    cli.stat("${job.local}/$file") to cli.stat("${job.remote}/$file")
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { failure = syncFailure(e) }
    }
    AlertDialog(
        onDismissRequest = dismiss, containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.tsync_file_details)) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(entry.path, style = MaterialTheme.typography.titleSmall)
                if (failure != null) Text(stringResource(failure!!.message), color = MaterialTheme.colorScheme.error)
                else if (sizes == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else {
                    fun size(value: Long?) = value?.let { Formatter.formatShortFileSize(context, it) + " ($it B)" } ?: "—"
                    Text(stringResource(I18nR.string.hf_store_source) + " · " + job.local + " · " + size(sizes!!.first))
                    Text(stringResource(I18nR.string.netfw_l_d_destination) + " · " + job.remote + " · " + size(sizes!!.second))
                }
                Text(stringResource(I18nR.string.tsync_conflict_policy_scope), style = MaterialTheme.typography.bodySmall)
                ConflictSelector(selected) { selected = it }
            }
        },
        confirmButton = { TextButton({ apply(selected) }, enabled = sizes != null && failure == null) { Text(stringResource(I18nR.string.hc_save)) } },
        dismissButton = { TextButton(dismiss) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}
