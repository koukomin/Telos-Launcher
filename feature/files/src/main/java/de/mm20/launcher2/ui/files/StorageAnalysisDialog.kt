package de.mm20.launcher2.ui.files

import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.helper.StorageAnalysis
import kotlinx.coroutines.*
import java.io.File
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun StorageAnalysisDialog(path: String, onOpenFolder: (String) -> Unit, onDismiss: () -> Unit) {
    var scan by remember(path) { mutableStateOf<StorageAnalysisSummary?>(null) }
    var duplicates by remember(path) { mutableStateOf<List<List<StorageAnalysis.Record>>?>(null) }
    var busy by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val prefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("telos_files_analysis", android.content.Context.MODE_PRIVATE)
    var excluded by remember { mutableStateOf(prefs.getString("duplicateExclusions", "").orEmpty()) }
    LaunchedEffect(path) {
        try {
            scan = withContext(Dispatchers.IO) {
                val job = currentCoroutineContext()
                val result = StorageAnalysis.scan(File(path)) { job.ensureActive() }
                summarizeStorageAnalysis(result) { job.ensureActive() }
            }
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) { failed = true }
        finally { busy = false }
    }
    TelosDialog(scrollableBody = false, containerColor = virtualAppPopup(), onDismissRequest = onDismiss,
        title = { TelosCyberHeading {  Text(stringResource(I18nR.string.telos_files_analyze))  } },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 500.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(stringResource(I18nR.string.telos_files_analyzing)) }
                if (failed) Text(stringResource(I18nR.string.telos_files_analysis_failed), color = MaterialTheme.colorScheme.error)
                scan?.let { summary ->
                    val result = summary.result
                    Text(stringResource(I18nR.string.telos_files_analysis_total, result.files.size, formatSize(summary.totalBytes)), style = MaterialTheme.typography.titleMedium)
                    if (result.truncated || result.unreadable > 0) Text(stringResource(I18nR.string.telos_files_analysis_partial), color = MaterialTheme.colorScheme.tertiary)
                    summary.categories.forEach { (kind, bytes) ->
                        Text("${stringResource(kind.labelRes)} · ${formatSize(bytes)}")
                        LinearProgressIndicator(progress = { if (summary.totalBytes > 0) bytes.toFloat() / summary.totalBytes else 0f }, modifier = Modifier.fillMaxWidth())
                    }
                    Text(stringResource(I18nR.string.telos_files_largest), style = MaterialTheme.typography.titleMedium)
                    summary.largest.forEach { record ->
                        Column(Modifier.fillMaxWidth().clickable { onOpenFolder(record.file.parent.orEmpty()); onDismiss() }.padding(vertical = 4.dp)) {
                            Text(record.file.name, style = MaterialTheme.typography.bodyMedium)
                            Text("${formatSize(record.size)} · ${record.file.parent}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedTextField(excluded, { excluded = it.take(2048); duplicates = null }, label = { Text(stringResource(I18nR.string.telos_files_duplicates_exclude)) },
                        supportingText = { Text(stringResource(I18nR.string.telos_files_duplicates_exclude_hint)) }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(enabled = !busy && duplicates == null, onClick = {
                        prefs.edit().putString("duplicateExclusions", excluded).apply()
                        val skip = duplicateExclusions(excluded)
                        scope.launch {
                            busy = true
                            try {
                                duplicates = withContext(Dispatchers.IO) {
                                    val job = currentCoroutineContext()
                                    val candidates = result.files.filterNot { record -> job.ensureActive(); isExcluded(record.file, path, skip) }
                                    StorageAnalysis.duplicates(candidates) { job.ensureActive() }
                                }
                            } catch (e: CancellationException) { throw e }
                              catch (_: Exception) { failed = true }
                            finally { busy = false }
                        }
                    }) { Text(stringResource(I18nR.string.telos_files_find_duplicates)) }
                    duplicates?.let { groups ->
                        Text(stringResource(I18nR.string.telos_files_duplicates_count, groups.size), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(I18nR.string.telos_files_duplicates_hint), style = MaterialTheme.typography.bodySmall)
                        groups.take(50).forEach { group ->
                            HorizontalDivider()
                            Text(formatSize(group.first().size * (group.size - 1)), style = MaterialTheme.typography.titleSmall)
                            group.forEach { record -> Text(record.file.path, style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.fillMaxWidth().clickable { onOpenFolder(record.file.parent.orEmpty()); onDismiss() }.padding(vertical = 6.dp)) }
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(I18nR.string.hc_close)) } })
}

/** Folder names ("Android", ".thumbnails") or paths below the analysed folder ("DCIM/Camera"), one per comma or line */
internal fun duplicateExclusions(text: String): List<String> =
    text.split(',', '\n').map { it.trim().trim('/') }.filter { it.isNotEmpty() }.take(64)

internal fun isExcluded(file: File, root: String, exclusions: List<String>): Boolean {
    if (exclusions.isEmpty()) return false
    val relative = file.invariantSeparatorsPath.removePrefix(File(root).invariantSeparatorsPath.trimEnd('/')).trim('/')
    val folders = relative.split('/').dropLast(1)
    return exclusions.any { rule ->
        if ('/' in rule) relative.startsWith("$rule/", ignoreCase = true) else folders.any { it.equals(rule, ignoreCase = true) }
    }
}
