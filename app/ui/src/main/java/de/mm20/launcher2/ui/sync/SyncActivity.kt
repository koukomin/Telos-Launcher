package de.mm20.launcher2.ui.sync

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCommandHud
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.telosTechSurface
import java.text.DateFormat
import java.util.Date

@Composable
internal fun SyncActivity(entries: List<SyncActivityEntry>) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableIntStateOf(0) }
    val dates = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    TelosCommandHud(emptyList(), searchQuery = query, onSearchQueryChange = { query = it }, searchPlaceholder = stringResource(I18nR.string.hc_search))
    Strip {
        listOf(I18nR.string.net_dns_filter_all, I18nR.string.dl_state_completed, I18nR.string.dl_state_failed,
            I18nR.string.dl_state_paused, I18nR.string.pdft_preview).forEachIndexed { index, label ->
            TelosTechPill(stringResource(label), filter == index, { filter = index })
        }
    }
    val visible = entries.asReversed().filter { entry ->
        entry.jobName.contains(query.trim(), true) && when (filter) {
            1 -> !entry.preview && entry.status.startsWith("✓")
            2 -> entry.status.startsWith("⚠")
            3 -> entry.status == "Ⅱ"
            4 -> entry.preview
            else -> true
        }
    }
    if (visible.isEmpty()) Text(stringResource(I18nR.string.od_no_results))
    visible.forEach { entry ->
        val status = when {
            entry.status.startsWith("⚠") -> stringResource(syncStatusFailure(entry.status).message)
            entry.status == "Ⅱ" -> stringResource(I18nR.string.dl_state_paused)
            entry.status == "×" -> stringResource(I18nR.string.au_files_cancelled)
            entry.preview -> stringResource(I18nR.string.pdft_preview) + " · " + entry.status
            else -> stringResource(I18nR.string.dl_state_completed)
        }
        Column(Modifier.fillMaxWidth().telosTechSurface().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(entry.jobName, style = MaterialTheme.typography.titleSmall)
            Text(status, color = if (entry.status.startsWith("⚠")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            Text(dates.format(Date(entry.time)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
