package de.mm20.launcher2.ui.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.store.fetcher.StoreFetcherRegistry
import de.mm20.launcher2.store.model.ReleaseHistoryEntry
import de.mm20.launcher2.store.model.ReleaseHistoryError
import de.mm20.launcher2.store.model.ReleaseHistoryResult
import de.mm20.launcher2.ui.component.virtualAppPopup
import java.text.DateFormat
import java.util.Date

/**
 * Release history is an explicit read-only action. Do not feed unverified historical
 * metadata to the installer or replace the tracked latest-release record.
 */
@Composable
internal fun StoreVersionHistory(row: StoreRow, onOpenRelease: (String) -> Unit) {
    val item = row.item
    var open by remember(item.id, item.source) { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(stringResource(I18nR.string.store_history_title))
    }
    if (!open) return

    val registry: StoreFetcherRegistry = org.koin.compose.koinInject()
    var request by remember(item.source) { mutableIntStateOf(0) }
    var state by remember(item.source) { mutableStateOf<ReleaseHistoryResult?>(null) }
    LaunchedEffect(item.source, request) {
        state = null
        state = registry.resolveReleaseHistory(item.source, forceRefresh = request > 0)
    }
    val result = state
    val history = when (result) {
        is ReleaseHistoryResult.Loaded -> result.history
        is ReleaseHistoryResult.Failed -> result.previous
        else -> null
    }
    AlertDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = { open = false },
        title = { Text(stringResource(I18nR.string.store_history_title)) },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(stringResource(I18nR.string.store_history_read_only), style = MaterialTheme.typography.bodyMedium)
                    if (row.options.pinned) {
                        Text(stringResource(I18nR.string.store_history_pinned), style = MaterialTheme.typography.labelMedium)
                    }
                    row.options.skippedVersion?.let { skipped ->
                        Text(stringResource(I18nR.string.store_history_skipped, skipped), style = MaterialTheme.typography.labelMedium)
                    }
                }
                when (result) {
                    null -> item {
                        CircularProgressIndicator()
                        Text(stringResource(I18nR.string.store_history_loading))
                    }
                    ReleaseHistoryResult.Unsupported -> item {
                        Text(stringResource(I18nR.string.store_history_unsupported))
                    }
                    is ReleaseHistoryResult.Failed -> item {
                        Text(stringResource(historyErrorResource(result.error)), color = MaterialTheme.colorScheme.error)
                        if (result.previous != null) {
                            Text(stringResource(I18nR.string.store_history_stale), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    is ReleaseHistoryResult.Loaded -> Unit
                }
                if (history != null) {
                    item {
                        Text(stringResource(I18nR.string.store_history_scope), style = MaterialTheme.typography.bodySmall)
                        val time = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(history.fetchedAt))
                        Text(
                            stringResource(
                                if (result is ReleaseHistoryResult.Loaded && !result.cached) I18nR.string.store_history_fetched
                                else I18nR.string.store_history_cached,
                                time,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (history.entries.isEmpty()) Text(stringResource(I18nR.string.store_history_empty))
                    }
                    items(history.entries, key = { it.id }) { release ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            HorizontalDivider()
                            StoreHistoryRelease(release, onOpenRelease)
                        }
                    }
                    if (history.mayHaveMore) item {
                        Text(stringResource(I18nR.string.store_history_more), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(I18nR.string.hc_close)) }
        },
        dismissButton = {
            if (result != ReleaseHistoryResult.Unsupported) {
                TextButton(onClick = { state = null; request++ }, enabled = result != null) {
                    Text(stringResource(I18nR.string.store_history_refresh))
                }
            }
        },
    )
}

@Composable
private fun StoreHistoryRelease(release: ReleaseHistoryEntry, onOpenRelease: (String) -> Unit) {
    Text(release.tag, style = MaterialTheme.typography.titleMedium)
    release.publishedAt?.let {
        Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it)), style = MaterialTheme.typography.bodySmall)
    }
    if (release.prerelease) {
        Text(stringResource(I18nR.string.store_history_prerelease), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val asset = release.matchingAsset
    if (asset == null) {
        Text(stringResource(I18nR.string.store_history_no_asset))
    } else {
        Text(stringResource(I18nR.string.store_history_asset, asset.name), style = MaterialTheme.typography.bodyMedium)
        asset.size?.let { Text(formatBytes(it), style = MaterialTheme.typography.bodySmall) }
        asset.reportedSha256?.let { digest ->
            Text(stringResource(I18nR.string.store_history_digest, digest.removePrefix("sha256:")), style = MaterialTheme.typography.bodySmall)
        }
    }
    release.changelog?.let {
        Text(it.take(1000), maxLines = 5, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
    }
    TextButton(onClick = { onOpenRelease(release.releaseUrl) }) {
        Text(stringResource(I18nR.string.store_history_open_release))
    }
}

private fun historyErrorResource(error: ReleaseHistoryError): Int = when (error) {
    ReleaseHistoryError.AccessOrRateLimit -> I18nR.string.store_history_access
    ReleaseHistoryError.NotAccessible -> I18nR.string.store_history_not_accessible
    ReleaseHistoryError.InvalidFilter -> I18nR.string.store_history_invalid_filter
    ReleaseHistoryError.Unavailable -> I18nR.string.store_history_error
}
