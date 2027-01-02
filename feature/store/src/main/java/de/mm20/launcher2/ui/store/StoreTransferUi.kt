package de.mm20.launcher2.ui.store

import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.store.installer.Downloader
import de.mm20.launcher2.store.installer.StoreDownloadStatus
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
fun StoreTransferProgress(id: String) {
    val downloader: Downloader = org.koin.compose.koinInject()
    val transfers by downloader.progress.collectAsStateWithLifecycle()
    val handler: de.mm20.launcher2.store.action.StoreActionHandler = org.koin.compose.koinInject()
    val queue by handler.queue.state.collectAsStateWithLifecycle()
    // A cancelled or previous-process partial is not an active task. Never display
    // old transfer state as though it were currently downloading.
    if (queue.entries.none { it.id == id && it.phase == de.mm20.launcher2.store.updater.StoreQueuePhase.Downloading }) return
    val transfer = transfers[id] ?: return
    if (transfer.status == StoreDownloadStatus.Complete || transfer.status == StoreDownloadStatus.Failed) return
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val total = transfer.total
        val fraction = if (total != null && total > 0) {
            (transfer.bytes.toFloat() / total).coerceIn(0f, 1f)
        } else null
        if (fraction != null) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(MaterialTheme.shapes.extraSmall),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(MaterialTheme.shapes.extraSmall),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
        }
        // Human progress: percent, downloaded/total, speed, ETA when known.
        val speed = transfer.bytesPerSecond
        val etaSeconds = if (total != null && speed > 0 && total > transfer.bytes) {
            (total - transfer.bytes) / speed
        } else null
        val detail = buildList {
            fraction?.let { add("${(it * 100).toInt()}%") }
            if (total != null && total > 0) {
                add("${formatBytes(transfer.bytes)} / ${formatBytes(total)}")
            } else if (transfer.bytes > 0) {
                add(formatBytes(transfer.bytes))
            }
            if (speed > 0) add("${formatBytes(speed)}/s")
            etaSeconds?.let { add("~${it / 60}:${(it % 60).toString().padStart(2, '0')}") }
        }.joinToString("  ·  ")
        Text(
            when (transfer.status) {
                StoreDownloadStatus.Paused -> stringResource(I18nR.string.telos_store_pause) +
                    if (detail.isNotEmpty()) "  ·  $detail" else ""
                StoreDownloadStatus.WaitingForNetwork -> stringResource(I18nR.string.hf_store_downloading_dots)
                else -> detail.ifEmpty { stringResource(I18nR.string.hf_store_downloading) }
            },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun StoreUpdateConsent(viewModel: StoreViewModel) {
    val pending by viewModel.pendingUpdates.collectAsStateWithLifecycle()
    if (pending.isEmpty()) return
    TelosDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = viewModel::dismissUpdates,
        title = { TelosCyberHeading {  Text(stringResource(I18nR.string.telos_store_auto_title))  } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(I18nR.string.telos_store_auto_explanation))
                Text(pending.joinToString { it.displayName }, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { viewModel.confirmUpdates(true) }) { Text(stringResource(I18nR.string.telos_store_auto_enable)) } },
        dismissButton = { TextButton(onClick = { viewModel.confirmUpdates(false) }) { Text(stringResource(I18nR.string.telos_store_update_once)) } },
    )
}


/** Live shared queue, not an estimate from the set of available updates. */
@Composable
fun StoreQueueControls() {
    val handler: de.mm20.launcher2.store.action.StoreActionHandler = org.koin.compose.koinInject()
    val queue by handler.queue.state.collectAsStateWithLifecycle()
    if (queue.entries.isEmpty() && !queue.paused) return
    var showQueue by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        TextButton(onClick = { showQueue = true }) {
            Text(stringResource(I18nR.string.store_queue_title, queue.entries.size))
        }
        TextButton(onClick = {
            if (queue.paused) handler.queue.resumeAll() else handler.queue.pauseAll()
        }) {
            Text(stringResource(if (queue.paused) I18nR.string.dl_resume_all else I18nR.string.dl_pause_all))
        }
    }
    if (showQueue) {
        TelosDialog(
            onDismissRequest = { showQueue = false },
            title = { Text(stringResource(I18nR.string.store_queue_title, queue.entries.size)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(I18nR.string.store_queue_process_local))
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(queue.entries.size, key = { queue.entries[it].id }) { index ->
                            val task = queue.entries[index]
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(task.label)
                                    Text(stringResource(when {
                                        task.awaitingResult -> I18nR.string.store_installer_pending
                                        task.phase == de.mm20.launcher2.store.updater.StoreQueuePhase.Installing -> I18nR.string.hf_store_installing
                                        task.paused || queue.paused -> I18nR.string.dl_state_paused
                                        task.phase == de.mm20.launcher2.store.updater.StoreQueuePhase.Queued -> I18nR.string.dl_state_queued
                                        else -> I18nR.string.hf_store_downloading
                                    }), style = MaterialTheme.typography.labelSmall)
                                }
                                if (task.phase != de.mm20.launcher2.store.updater.StoreQueuePhase.Installing) {
                                    TextButton(onClick = { handler.queue.cancel(task.id) }) {
                                        Text(stringResource(I18nR.string.hc_cancel))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQueue = false }) { Text(stringResource(I18nR.string.hc_close)) }
            },
            dismissButton = {
                TextButton(
                    enabled = queue.entries.any { it.phase != de.mm20.launcher2.store.updater.StoreQueuePhase.Installing },
                    onClick = { handler.queue.cancelAll() },
                ) { Text(stringResource(I18nR.string.store_queue_cancel_all)) }
            },
        )
    }
}
