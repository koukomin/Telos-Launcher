package de.mm20.launcher2.ui.sync

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
fun Strip(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}
@Composable
fun Field(label: String, value: String, secret: Boolean = false, lines: Int = 1, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = lines == 1, minLines = lines,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default)
}
@Composable
fun Toggle(label: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().semantics {}, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(on, change)
    }
}
@Composable
fun RetentionPicker(value: Retention?, change: (Retention?) -> Unit) {
    TelosCyberSectionLabel("Telos Kados · " + stringResource(I18nR.string.tsync_retention_label))
    Strip {
        TelosTechPill(stringResource(I18nR.string.preference_colors_default), value == null, { change(null) })
        listOf(7, 14, 30, 90, 365).forEach { n ->
            val label = when (n) {
                7 -> stringResource(I18nR.string.intruder_photo_retention_7d)
                30 -> stringResource(I18nR.string.intruder_photo_retention_30d)
                90 -> stringResource(I18nR.string.intruder_photo_retention_90d)
                365 -> stringResource(I18nR.string.intruder_photo_retention_1y)
                else -> "$n ${stringResource(I18nR.string.dl_p3_schedule_days)}"
            }
            TelosTechPill(label, value == Retention(n), { change(Retention(n)) })
        }
        TelosTechPill(stringResource(I18nR.string.au3_commsfreeze_never), value?.unit == PeriodUnit.NEVER, { change(Retention(unit = PeriodUnit.NEVER)) })
        TextButton({ change(Retention(1)) }) { Text(stringResource(I18nR.string.freeze_profile_custom)) }
    }
    if (value != null && value.unit != PeriodUnit.NEVER) {
        Field(stringResource(I18nR.string.tsync_duration_label), value.amount.takeIf { it > 0 }?.toString().orEmpty()) { change(value.copy(amount = it.toIntOrNull() ?: 0)) }
        Strip { PeriodUnit.entries.dropLast(1).forEach { unit ->
            val label = when (unit) { PeriodUnit.DAYS -> I18nR.string.dl_p3_schedule_days; PeriodUnit.WEEKS -> I18nR.string.tsync_weeks; PeriodUnit.MONTHS -> I18nR.string.tsync_months; PeriodUnit.NEVER -> I18nR.string.au3_commsfreeze_never }
            TelosTechPill(stringResource(label), value.unit == unit, { change(value.copy(unit = unit)) })
        } }
    }
}

@Composable
fun JobEditor(initial: SyncJob, remotes: List<String>, guided: Boolean = false, preview: ((SyncJob) -> Unit)? = null, save: (SyncJob) -> Unit) {
    var job by remember(initial) { mutableStateOf(initial) }
    var advanced by remember { mutableStateOf(false) }
    var command by remember { mutableStateOf(false) }
    var folderTarget by remember { mutableStateOf(false) }
    var folderError by remember { mutableStateOf(false) }
    var attemptedSave by remember { mutableStateOf(false) }
    var browsingRemote by remember { mutableStateOf(false) }
    var browsingSource by remember { mutableStateOf(false) }
    var step by remember(initial.id) { mutableIntStateOf(0) }
    BackHandler(guided && step == 1) { step = 0 }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val folder = resolveDocumentTree(context, uri)
            folderError = folder == null
            if (folder != null) job = if (folderTarget) job.copy(remote = folder.path) else job.copy(local = folder.path)
        }
    }
    if (guided) {
        Text(if (step == 0) "1 / 2 · " + stringResource(I18nR.string.hf_store_source) + " → " + stringResource(I18nR.string.netfw_l_d_destination)
            else "2 / 2 · " + stringResource(I18nR.string.hc_settings), style = MaterialTheme.typography.labelLarge)
        LinearProgressIndicator(progress = { if (step == 0) 0.5f else 1f }, modifier = Modifier.fillMaxWidth())
    }
    if (!guided || step == 0) Column(Modifier.fillMaxWidth().telosTechSurface().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Field(stringResource(I18nR.string.telos_sync_folder_label), job.name) { job = job.copy(name = it) }
        Field(stringResource(I18nR.string.hf_store_source), job.local) { job = job.copy(local = it) }
        val volumes = remember(context) { listSyncVolumes(context) }
        Strip {
            volumes.forEach { volume ->
                val entire = if (volume.removable) stringResource(I18nR.string.telos_sync_entire_sd) else stringResource(I18nR.string.telos_sync_entire_internal)
                TelosTechPill(entire, job.local == volume.path.path, { job = job.copy(local = volume.path.path) })
            }
        }
        if (remotes.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            remotes.forEach { name -> TelosTechPill(name, job.local.substringBefore(':') == name, { job = job.copy(local = "$name:") }) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ folderTarget = false; picker.launch(null) }) { Text(stringResource(I18nR.string.hc_browse) + " · " + stringResource(I18nR.string.preference_search_localfiles)) }
            if (job.local.substringBefore(':') in remotes && ':' in job.local) {
                OutlinedButton({ browsingSource = true }) { Text(stringResource(I18nR.string.hc_browse) + " · " + stringResource(I18nR.string.au_files_cloud_default_name)) }
            }
        }
        if (job.local.substringBefore(':') in remotes && ':' in job.local) {
            key(job.local) {
                RemoteConnectionCheck(job.local, stringResource(I18nR.string.hf_store_source))
            }
        }
        if (remotes.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            remotes.forEach { name -> TelosTechPill(name, job.remote.substringBefore(':') == name, { job = job.copy(remote = "$name:") }) }
        }
        Field(stringResource(I18nR.string.netfw_l_d_destination), job.remote) { job = job.copy(remote = it) }
        if (job.remote.startsWith('/') || ':' !in job.remote) {
            OutlinedButton({ folderTarget = true; picker.launch(null) }) { Text(stringResource(I18nR.string.hc_browse)) }
        } else if (job.remote.substringBefore(':') in remotes && ':' in job.remote) {
            OutlinedButton({ browsingRemote = true }) { Text(stringResource(I18nR.string.hc_browse)) }
            key(job.remote) {
                RemoteConnectionCheck(job.remote, stringResource(I18nR.string.netfw_l_d_destination))
            }
        }
        if (folderError) Text(stringResource(I18nR.string.pdft_save_choose_folder), color = MaterialTheme.colorScheme.error)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Direction.entries.forEachIndexed { i, direction ->
                val label = syncDirectionLabel(direction, !job.local.startsWith('/') && ':' in job.local)
                TelosTechPill(label, job.direction.ordinal == i, { job = job.copy(direction = Direction.entries[i]) })
            }
        }
    }
    if (!guided || step == 1) {
        if (job.direction == Direction.BOTH) {
            ConflictSelector(job.conflict) { job = job.copy(conflict = it) }
        } else Toggle(stringResource(I18nR.string.tsync_mirror_label), job.mirror) { job = job.copy(mirror = it) }
        if (job.mirror || job.direction == Direction.BOTH) Text(stringResource(I18nR.string.tsync_delete_warning), color = MaterialTheme.colorScheme.error)
        Toggle(stringResource(I18nR.string.hf_store_daily) + " · " + stringResource(I18nR.string.ermis_sync), job.daily) { job = job.copy(daily = it) }
        OutlinedButton({ advanced = !advanced }, Modifier.fillMaxWidth()) { Text(stringResource(I18nR.string.websearch_dialog_advanced) + if (advanced) " −" else " +") }
        if (advanced) {
            listOf((stringResource(I18nR.string.tsync_bandwidth_label) + " · 0 = ∞") to job.bandwidth,
                stringResource(I18nR.string.tsync_transfers_label) to job.transfers, stringResource(I18nR.string.tsync_checkers_label) to job.checkers).forEachIndexed { i, (label, value) ->
                Text("$label · $value")
                Slider(value.toFloat(), { n -> job = when (i) {
                    0 -> job.copy(bandwidth = n.toInt())
                    1 -> job.copy(transfers = n.toInt())
                    else -> job.copy(checkers = n.toInt())
                } }, valueRange = if (i == 0) 0f..100f else 1f..32f)
            }
            Toggle(stringResource(I18nR.string.telos_sync_mode_wifi), job.wifi) { job = job.copy(wifi = it) }
            Field(stringResource(I18nR.string.tsync_optional_ssid), job.ssid) { job = job.copy(ssid = it) }
            if (job.ssid.isNotBlank()) {
                val context = LocalContext.current
                var granted by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) }
                val location = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                    granted = it[Manifest.permission.ACCESS_FINE_LOCATION] == true
                }
                if (!granted) TextButton({ location.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) }) {
                    Text("SSID · ${stringResource(I18nR.string.hc_allow_access)}")
                }
            }
            Toggle(stringResource(I18nR.string.telos_sync_charging_only), job.charging) { job = job.copy(charging = it) }
            Field(stringResource(I18nR.string.tsync_battery_min_label) + " %", job.battery.takeIf { it > 0 }?.toString().orEmpty()) { job = job.copy(battery = it.toIntOrNull() ?: 0) }
            TelosCyberSectionLabel(stringResource(I18nR.string.telos_store_filters))
            Strip { (listOf(".thumbnails/**", ".trash/**", "*.tmp", "*.log") + job.excludes).distinct().forEach { pattern ->
                val checked = pattern in job.excludes
                TelosTechPill(pattern, checked, { job = job.copy(excludes = if (checked) job.excludes - pattern else job.excludes + pattern) })
            } }
            var pattern by remember { mutableStateOf("") }
            Field(stringResource(I18nR.string.tsync_custom_filter_label) + " · *.ext", pattern) { pattern = it }
            TextButton({ job = job.copy(excludes = job.excludes + pattern); pattern = "" }, enabled = pattern.isNotBlank()) { Text("+ " + stringResource(I18nR.string.hc_filter)) }
            Field(stringResource(I18nR.string.tsync_max_deletions_label) + " %", job.maxDelete.takeIf { it >= 0 }?.toString().orEmpty()) { job = job.copy(maxDelete = it.toIntOrNull() ?: -1) }
            RetentionPicker(job.retention) { job = job.copy(retention = it) }
            Field("Kados · MiB", job.quotaMb?.toString().orEmpty()) { job = job.copy(quotaMb = it.toLongOrNull()) }
            Text(stringResource(I18nR.string.tsync_quota_label), style = MaterialTheme.typography.bodySmall)
            Toggle(stringResource(I18nR.string.pdft_files) + " · " + stringResource(I18nR.string.hf_store_versions), job.versioningEnabled) { job = job.copy(versioningEnabled = it) }
            if (job.versioningEnabled) {
                Strip { listOf(3, 5, 10).forEach { n -> TelosTechPill("$n", job.maxVersions == n, { job = job.copy(maxVersions = n) }) } }
                Field(stringResource(I18nR.string.tsync_max_versions_label), job.maxVersions.takeIf { it > 0 }?.toString().orEmpty()) { job = job.copy(maxVersions = it.toIntOrNull() ?: 0) }
                Field(stringResource(I18nR.string.tsync_max_age_label), job.maxAgeDays?.toString().orEmpty()) { job = job.copy(maxAgeDays = it.toIntOrNull()) }
            }
            Field(stringResource(I18nR.string.tsync_command_options) + " · --fast-list --tpslimit=5", job.flags) { job = job.copy(flags = it) }
            TextButton({ command = !command }) { Text(stringResource(I18nR.string.tsync_generated_command_label)) }
            if (command) Text(runCatching {
                "rclone " + job.command("<time>", false, 100, "<work>").joinToString(" ", transform = ::shellArg) +
                    if (job.mirror && job.direction != Direction.BOTH) "\n" + context.getString(I18nR.string.tsync_command_example) else ""
            }.getOrDefault(context.getString(I18nR.string.tsync_check_inputs)))
        }
    }
    val valid = runCatching { job.validate() }.isSuccess
    if (attemptedSave && !valid) {
        val field = when {
            job.name.isBlank() -> I18nR.string.telos_sync_folder_label
            job.local.isBlank() || (job.local.startsWith('/') && (job.local == "/" || java.io.File(job.local).parent == "/" || ':' in job.local)) ||
                (!job.local.startsWith('/') && !job.local.matches(Regex("[a-zA-Z0-9_-]+:.+"))) -> I18nR.string.hf_store_source
            job.remote.isBlank() || (!job.remote.startsWith('/') && !job.remote.matches(Regex("[a-zA-Z0-9_-]+:.+"))) -> I18nR.string.hf_remote_server_folder
            job.remote.startsWith('/') && (job.remote == "/" || java.io.File(job.remote).parent == "/" || ':' in job.remote ||
                "${job.local}/".startsWith("${job.remote}/") || "${job.remote}/".startsWith("${job.local}/")) -> I18nR.string.hf_remote_server_folder
            else -> null
        }
        val message = stringResource(I18nR.string.tsync_error_input)
        Text(if (field != null) stringResource(field) + " · " + message else message, color = MaterialTheme.colorScheme.error)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (guided && step == 0) {
            Button({ attemptedSave = true; if (valid) { attemptedSave = false; step = 1 } }) { Text(stringResource(I18nR.string.action_next)) }
        } else {
            if (guided) TextButton({ step = 0 }) { Text(stringResource(I18nR.string.hc_back)) }
            Button({ attemptedSave = true; if (valid) save(job) }) { Text(stringResource(I18nR.string.hc_save)) }
            if (preview != null) OutlinedButton({ attemptedSave = true; if (valid) preview(job) }) {
                Text(stringResource(I18nR.string.hc_save) + " · " + stringResource(I18nR.string.pdft_preview))
            }
        }
    }
    if (browsingRemote) {
        RemoteFolderPicker(job.remote.substringBefore(':')) { path ->
            browsingRemote = false
            if (path != null) job = job.copy(remote = path)
        }
    }
    if (browsingSource) {
        RemoteFolderPicker(job.local.substringBefore(':')) { path ->
            browsingSource = false
            if (path != null) job = job.copy(local = path)
        }
    }
}

@Composable
private fun RemoteConnectionCheck(remote: String, label: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var tested by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<SyncFailure?>(null) }
    var capabilities by remember { mutableStateOf<BackendCapabilities?>(null) }
    OutlinedButton({
        testing = true
        failure = null
        scope.launch {
            try {
                val detected = withContext(Dispatchers.IO) {
                    SyncStore.lock.withLock {
                        val cli = AndroidCli(context).apply { detect() }
                        cli.checkConnection(remote)
                        runCatching { cli.capabilities(remote) }.getOrNull()
                    }
                }
                capabilities = detected
                tested = true
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { capabilities = null; tested = false; failure = syncFailure(e) }
            finally { testing = false }
        }
    }, enabled = !testing) {
        Text("$label · " + stringResource(I18nR.string.hc_test) + " " + stringResource(I18nR.string.hc_connection) +
            if (testing) " · …" else if (tested) " · ✓" else "")
    }
    failure?.let { Text(stringResource(it.message), color = MaterialTheme.colorScheme.error) }
    capabilities?.let { info ->
        fun mark(value: Boolean?) = when (value) { true -> "✓"; false -> "×"; null -> "?" }
        Text(stringResource(I18nR.string.hc_server) + " · " + stringResource(I18nR.string.au7_vidfolders_move) + " ${mark(info.move)} · " +
            stringResource(I18nR.string.hc_copy) + " ${mark(info.copy)}", style = MaterialTheme.typography.bodySmall)
        Text(stringResource(I18nR.string.hc_checksums) + " · " + (info.hashes?.joinToString()?.ifEmpty {
            stringResource(I18nR.string.shortcut_label_unavailable)
        } ?: "?"), style = MaterialTheme.typography.bodySmall)
    }
    if (tested && capabilities == null) Text(stringResource(I18nR.string.hc_server) + " · ?", style = MaterialTheme.typography.bodySmall)
    if (tested) CapabilityHelp()
}

@Composable
fun CapabilityHelp() {
    var expanded by remember { mutableStateOf(false) }
    TextButton({ expanded = !expanded }) {
        Text(stringResource(I18nR.string.hc_more) + if (expanded) " −" else " +")
    }
    if (expanded) {
        Text(stringResource(I18nR.string.tsync_capability_server), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(I18nR.string.tsync_capability_history), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(I18nR.string.tsync_capability_comparison), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun RemoteFolderPicker(remote: String, close: (String?) -> Unit) {
    val context = LocalContext.current
    var path by remember(remote) { mutableStateOf("$remote:") }
    var directories by remember { mutableStateOf<List<String>?>(null) }
    var failure by remember { mutableStateOf<SyncFailure?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(path, attempt) {
        directories = null
        failure = null
        try {
            directories = withContext(Dispatchers.IO) {
                SyncStore.lock.withLock { AndroidCli(context).apply { detect() }.directories(path) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { failure = syncFailure(e) }
    }
    TelosDialog(
        scrollableBody = false,
        onDismissRequest = { close(null) }, containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.pdft_save_choose_folder)) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(path, style = MaterialTheme.typography.bodySmall)
                if (path != "$remote:") TextButton({
                    val folder = path.substringAfter(':')
                    path = "$remote:" + if ('/' in folder) folder.substringBeforeLast('/') else ""
                }) { Text("↑") }
                if (failure != null) {
                    Text(stringResource(failure!!.message), color = MaterialTheme.colorScheme.error)
                    TextButton({ attempt++ }) { Text(stringResource(I18nR.string.hc_retry)) }
                }
                else if (directories == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (directories.orEmpty().isEmpty()) Text(stringResource(I18nR.string.hf_files_folder_empty))
                else directories.orEmpty().forEach { name ->
                    TextButton({ path = path.trimEnd('/') + (if (path.endsWith(':')) "" else "/") + name }) { Text(name) }
                }
            }
        },
        confirmButton = { TextButton({ close(path) }, enabled = path != "$remote:" && failure == null && directories != null) { Text(stringResource(I18nR.string.hc_save)) } },
        dismissButton = { TextButton({ close(null) }) { Text(stringResource(I18nR.string.hc_cancel)) } },
    )
}

@Composable
fun syncDirectionLabel(direction: Direction, sourceRemote: Boolean = false): String {
    val local = stringResource(if (sourceRemote) I18nR.string.hf_store_source else I18nR.string.preference_search_localfiles)
    val cloud = stringResource(if (sourceRemote) I18nR.string.netfw_l_d_destination else I18nR.string.au_files_cloud_default_name)
    return when (direction) {
        Direction.UPLOAD -> "$local ➔ $cloud"
        Direction.DOWNLOAD -> "$cloud ➔ $local"
        Direction.BOTH -> "$local ⇄ $cloud"
    }
}
