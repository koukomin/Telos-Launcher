package de.mm20.launcher2.ui.sync

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyberIcon
import de.mm20.launcher2.ui.component.TelosDotMatrixText
import de.mm20.launcher2.ui.component.telosTechSurface
import de.mm20.launcher2.ui.component.virtualAppPopup

@Composable
fun EngineCard(icon: Int, title: String, summary: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val isSelected = selected
    Column(
        modifier.heightIn(min = 120.dp).telosTechSurface().clickable(onClickLabel = title, role = Role.RadioButton, onClick = onClick).semantics { this.selected = isSelected }.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SyncIcon(icon, title)
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (selected) Text("●", color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun SyncIcon(icon: Int, label: String? = null) {
    TelosCyberIcon(painterResource(icon), contentDescription = label, isSelected = false, showIndicator = false)
}

@Composable
fun SyncBadge(provider: String) {
    val colors = MaterialTheme.colorScheme
    val (background, foreground) = when (provider) {
        "internxt", "protondrive", "crypt" -> colors.tertiaryContainer to colors.onTertiaryContainer
        "local", "sftp", "smb" -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.primaryContainer to colors.onPrimaryContainer
    }
    Surface(shape = RoundedCornerShape(14.dp), color = background, contentColor = foreground) {
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            when (provider) {
                "cloud", "local", "crypt" -> Icon(
                    painterResource(when (provider) {
                        "local" -> BaseR.drawable.folder_24px
                        "crypt" -> BaseR.drawable.lock_24px
                        else -> BaseR.drawable.cloud_20px
                    }),
                    contentDescription = null,
                )
                else -> Text(providerMark(provider), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
fun SyncJobCard(
    job: SyncJob, running: Boolean, progress: Progress?,
    sync: () -> Unit, preview: () -> Unit, edit: () -> Unit, history: () -> Unit, move: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val provider = gallery.values.firstNotNullOfOrNull { it[job.provider] } ?: job.provider
    Column(Modifier.fillMaxWidth().telosTechSurface().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SyncBadge(job.provider)
            Column(Modifier.weight(1f)) {
                Text(job.name, style = MaterialTheme.typography.titleMedium)
                Text(provider, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Box {
                IconButton({ menu = true }) { SyncIcon(BaseR.drawable.more_vert_24px, stringResource(I18nR.string.hc_more)) }
                DropdownMenu(menu, { menu = false }, containerColor = virtualAppPopup()) {
                    DropdownMenuItem({ Text(stringResource(I18nR.string.hc_edit)) }, { menu = false; edit() })
                    DropdownMenuItem({ Text("Kados / " + stringResource(I18nR.string.hf_store_versions)) }, { menu = false; history() })
                    DropdownMenuItem({ Text(stringResource(I18nR.string.telos_trash_move)) }, { menu = false; move() })
                }
            }
        }
        Surface(shape = RoundedCornerShape(14.dp), color = virtualAppPopup()) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SyncEndpoint(if (job.local.startsWith('/')) BaseR.drawable.folder_24px else BaseR.drawable.cloud_20px, job.local)
                Text(
                    when (job.direction) { Direction.UPLOAD -> "↓"; Direction.DOWNLOAD -> "↑"; Direction.BOTH -> "↕" },
                    Modifier.padding(start = 7.dp).clearAndSetSemantics {}, color = colors.primary,
                )
                SyncEndpoint(if (job.remote.startsWith('/')) BaseR.drawable.folder_24px else BaseR.drawable.cloud_20px, job.remote)
            }
        }
        if (job.status.startsWith("⚠")) Text(stringResource(syncStatusFailure(job.status).message), color = colors.error, style = MaterialTheme.typography.bodySmall)
        else if (job.status.isNotBlank()) {
            val status = when {
                job.status.startsWith("✓") -> stringResource(I18nR.string.au22_stremio_synced) + " · " + job.status.removePrefix("✓ ")
                job.status == "Ⅱ" -> stringResource(I18nR.string.dl_state_paused)
                job.status == "×" -> stringResource(I18nR.string.au_files_cancelled)
                else -> job.status
            }
            TelosDotMatrixText(status)
        }
        if (running) {
            if (progress == null || progress.totalBytes <= 0) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress = { progress.percent / 100f }, modifier = Modifier.fillMaxWidth())
            progress?.let { p ->
                TelosDotMatrixText("${p.percent}% · ${p.speed.toLong()} B/s · ETA ${p.eta ?: "—"}s")
                p.files.forEach { Text("${it.name} · ${it.percent}%", style = MaterialTheme.typography.bodySmall) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(sync, enabled = !running) {
                Text(stringResource(if (job.status == "Ⅱ") I18nR.string.dl_resume else I18nR.string.hc_sync_now))
            }
            TextButton(preview, enabled = !running) { Text(stringResource(I18nR.string.pdft_preview)) }
        }
    }
}

@Composable
private fun SyncEndpoint(icon: Int, path: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SyncIcon(icon)
        SelectionContainer { Text(path, style = MaterialTheme.typography.bodyMedium) }
    }
}
