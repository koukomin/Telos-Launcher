package de.mm20.launcher2.ui.store

import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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

@Composable
fun StoreTransferProgress(id: String) {
    val downloader: Downloader = org.koin.compose.koinInject()
    val transfers by downloader.progress.collectAsStateWithLifecycle()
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
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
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
    AlertDialog(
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
