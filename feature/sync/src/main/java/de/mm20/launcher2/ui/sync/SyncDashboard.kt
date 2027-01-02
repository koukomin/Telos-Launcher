package de.mm20.launcher2.ui.sync

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import de.mm20.launcher2.base.R as BaseR
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

fun CoroutineScope.syncAction(context: Context, done: () -> Unit = {}, action: (Setup) -> Unit) = launch {
    try {
        withContext(Dispatchers.IO) { SyncStore.lock.withLock { action(SyncStore.load(context)) } }
        done()
    } catch (e: CancellationException) { throw e }
    catch (e: Exception) { Toast.makeText(context, context.getString(syncFailure(e).message), Toast.LENGTH_LONG).show() }
}

private enum class Page { HOME, JOB, GALLERY, REMOTE, HISTORY, ACTIVITY, SETUP, DESKTOP, DELETE, PREVIEW }

@Composable
fun SyncDashboard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val setup by SyncStore.state.collectAsStateWithLifecycle()
    val mode by SyncStore.mode.collectAsStateWithLifecycle()
    val running by SyncStore.running.collectAsStateWithLifecycle()
    val progress by SyncStore.progress.collectAsStateWithLifecycle()
    val report by SyncStore.preview.collectAsStateWithLifecycle()
    var page by remember { mutableStateOf(Page.HOME) }
    var editing by remember { mutableStateOf(SyncJob()) }
    var backends by remember { mutableStateOf(emptyMap<String, String>()) }
    var provider by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var configPass by remember { mutableStateOf("") }
    var engine by rememberSaveable { mutableStateOf("cloud") }
    var pendingSync by remember { mutableStateOf<SyncJob?>(null) }
    var reviewing by remember { mutableStateOf<PreviewEntry?>(null) }
    var previewRequest by remember { mutableStateOf<java.util.UUID?>(null) }
    val previewWork by produceState<WorkInfo?>(initialValue = null, previewRequest) {
        value = null
        previewRequest?.let { id -> WorkManager.getInstance(context).getWorkInfoByIdFlow(id).collect { value = it } }
    }
    fun showPreview(job: SyncJob) {
        editing = job
        SyncStore.preview.value = null
        previewRequest = enqueue(context, job, true)
        page = Page.PREVIEW
    }
    fun requestSync(job: SyncJob) {
        if (job.mirror || job.direction == Direction.BOTH) pendingSync = job else enqueue(context, job, false)
    }
    fun home() { page = Page.HOME; password = ""; configPass = "" }
    fun persist(transform: (Setup) -> Setup) {
        scope.syncAction(context, ::home) { setup ->
            val next = transform(setup)
            SyncStore.save(context, next)
            scheduleSync(context, next)
        }
    }
    fun saveJob(job: SyncJob, preview: Boolean) {
        var saved: SyncJob? = null
        scope.syncAction(context, { if (preview) saved?.let(::showPreview) else home() }) { current ->
            val old = current.jobs.find { it.id == job.id }
            if (old != null && (old.local != job.local || old.remote != job.remote)) {
                require(current.items.none { it.jobId == job.id } && current.pending.none { it.job.id == job.id } && current.moving?.jobId != job.id)
            }
            val updated = job.copy(provider = current.providerFor(job.remote),
                sourceProvider = if (job.local.startsWith('/')) "" else current.providerFor(job.local))
            val next = current.save(updated)
            SyncStore.save(context, next)
            scheduleSync(context, next)
            saved = next.jobs.single { it.id == job.id }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) scope.syncAction(context, ::home) {
            val data = SyncStore.export(it, password)
            requireNotNull(context.contentResolver.openOutputStream(uri)).use { out -> out.write(data) }
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) persist { current -> SyncStore.restore(current, context.readDocument(uri), password) }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) persist { current ->
            val raw = context.readDocument(uri).decodeToString()
            val text = if ("RCLONE_ENCRYPT_V0:" in raw) NativeConfig.decrypt(raw, configPass) else raw
            val existing = sections(current.plain())
            require(sections(text).isNotEmpty() && sections(text).none { it in existing })
            current.configured(current.plain() + "\n" + text)
        }
    }
    LaunchedEffect(Unit) {
        scope.syncAction(context) {
            scheduleSync(context, it)
            AndroidCli(context).detect()
        }
    }
    fun back() {
        if (page == Page.REMOTE) page = Page.GALLERY else home()
    }
    BackHandler(page != Page.HOME) { back() }
    var appMenu by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (page != Page.HOME) IconButton(::back) {
                SyncIcon(BaseR.drawable.arrow_back_24px, stringResource(I18nR.string.hc_back))
            }
            val title = when (page) {
                Page.HOME -> stringResource(I18nR.string.telos_sync_app_label)
                Page.GALLERY, Page.REMOTE -> stringResource(I18nR.string.hc_cloud_and_network_storage)
                Page.JOB -> if (editing.name.isBlank()) "+ " + stringResource(I18nR.string.ermis_sync) else editing.name
                Page.HISTORY -> stringResource(I18nR.string.hf_store_versions)
                Page.ACTIVITY -> stringResource(I18nR.string.pdft_history)
                Page.SETUP -> stringResource(I18nR.string.hc_settings)
                Page.DESKTOP -> stringResource(I18nR.string.desktop_settings_desktop)
                Page.DELETE -> stringResource(I18nR.string.telos_trash_move)
                Page.PREVIEW -> stringResource(I18nR.string.pdft_preview)
            }
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            if (page == Page.HOME) Box {
                IconButton({ appMenu = true }) { SyncIcon(BaseR.drawable.more_vert_24px, stringResource(I18nR.string.hc_more)) }
                DropdownMenu(appMenu, { appMenu = false }, containerColor = virtualAppPopup()) {
                    DropdownMenuItem({ Text(stringResource(I18nR.string.hc_settings)) }, { appMenu = false; page = Page.SETUP })
                    DropdownMenuItem({ Text(stringResource(I18nR.string.pdft_history)) }, { appMenu = false; page = Page.ACTIVITY })
                    DropdownMenuItem({ Text(stringResource(I18nR.string.desktop_settings_desktop)) }, { appMenu = false; page = Page.DESKTOP })
                }
            }
        }
        if (page == Page.DESKTOP) { DesktopPairingScreen(); return@Column }
        key(page) {
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (page) {
                    Page.HOME -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            EngineCard(
                                icon = BaseR.drawable.cloud_20px,
                                title = stringResource(I18nR.string.telos_sync_engine_cloud),
                                summary = stringResource(I18nR.string.telos_sync_engine_cloud_sum),
                                selected = engine == "cloud",
                                modifier = Modifier.weight(1f),
                            ) { engine = "cloud" }
                            EngineCard(
                                icon = BaseR.drawable.share_24px,
                                title = stringResource(I18nR.string.telos_sync_engine_devices),
                                summary = stringResource(I18nR.string.telos_sync_engine_devices_sum),
                                selected = engine == "devices",
                                modifier = Modifier.weight(1f),
                            ) { engine = "devices" }
                        }
                        if (engine == "devices") {
                            SyncthingHome()
                        } else {
                        Column(
                            Modifier.fillMaxWidth().telosTechSurface().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                SyncIcon(BaseR.drawable.cloud_20px)
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(I18nR.string.telos_sync_app_label), style = MaterialTheme.typography.titleLarge)
                                    Text(stringResource(I18nR.string.telos_sync_engine_cloud_sum), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            TelosTechPill(mode, true, { scope.syncAction(context) { AndroidCli(context).update() } })
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button({ editing = SyncJob(); page = Page.JOB }) { Text("+ " + stringResource(I18nR.string.ermis_sync)) }
                                OutlinedButton({ page = Page.GALLERY }) { Text(stringResource(I18nR.string.hc_cloud_and_network_storage)) }
                            }
                        }
                        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
                            TextButton({ context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:${context.packageName}"))) }) { Text(stringResource(I18nR.string.hc_allow_access) + " · " + stringResource(I18nR.string.pdft_files)) }
                        }
                        if (running == null && mode.contains("—")) {
                            Column(
                                Modifier.fillMaxWidth().telosTechSurface(
                                    borderColor = MaterialTheme.colorScheme.error,
                                    shape = MaterialTheme.shapes.large,
                                ).padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(stringResource(I18nR.string.tsync_binary_unavailable), color = MaterialTheme.colorScheme.error)
                                Button(
                                    onClick = { scope.syncAction(context) { AndroidCli(context).update() } },
                                ) {
                                    Text(stringResource(I18nR.string.dl_m_add_one) + " · rclone (SHA-256)")
                                }
                            }
                        }
                        if (setup?.jobs?.isEmpty() == true) {
                            Column(Modifier.fillMaxWidth().telosTechSurface().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SyncIcon(BaseR.drawable.folder_24px)
                                Text(stringResource(I18nR.string.tsync_empty_setup),
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        setup?.jobs.orEmpty().forEach { job ->
                            key(job.id) {
                                SyncJobCard(
                                    job, running == job.id, progress?.takeIf { it.first == job.id }?.second,
                                    sync = { requestSync(job) },
                                    preview = { showPreview(job) },
                                    edit = { editing = job; page = Page.JOB },
                                    history = { editing = job; page = Page.HISTORY },
                                    move = { editing = job; page = Page.DELETE },
                                )
                            }
                        }
                        }
                    }
                    Page.GALLERY -> {
                        LaunchedEffect(Unit) { backends = withContext(Dispatchers.IO) { runCatching { RemoteTools(context).backends() }.getOrDefault(emptyMap()) } }
                        Field(stringResource(I18nR.string.hc_password), configPass, true) { configPass = it }
                        OutlinedButton({ import.launch(arrayOf("*/*")) }) { Text(stringResource(I18nR.string.action_import) + " rclone.conf") }
                        RemoteGallery(backends) { type ->
                            provider = type
                            if (type == "local") { editing = SyncJob(provider = type); page = Page.JOB } else page = Page.REMOTE
                        }
                    }
                    Page.REMOTE -> RemoteEditor(provider) { name, options, vault ->
                        scope.syncAction(context, {
                            editing = SyncJob(provider = provider, remote = "$name:")
                            page = Page.JOB
                        }) { current -> SyncStore.save(context, current.addRemote(name, provider, options, vault, RemoteTools(context)::obscure)) }
                    }
                    Page.JOB -> JobEditor(editing, remember(setup?.config) { setup?.plain()?.let(::sections).orEmpty() },
                        guided = editing.name.isBlank(), preview = { saveJob(it, true) }) { job -> saveJob(job, false) }
                    Page.HISTORY -> SyncHistory(editing.id)
                    Page.ACTIVITY -> SyncActivity(setup?.activity.orEmpty())
                    Page.PREVIEW -> {
                        Text(editing.name, style = MaterialTheme.typography.titleMedium)
                        val current = report?.takeIf { it.jobId == editing.id }
                        when {
                            current != null && previewWork?.state == WorkInfo.State.SUCCEEDED -> {
                                Text(current.summary.toString(), style = MaterialTheme.typography.headlineSmall)
                                Text(syncDirectionLabel(editing.direction, !editing.local.startsWith('/')), style = MaterialTheme.typography.labelMedium)
                                Text(stringResource(I18nR.string.tsync_preview_changes_warning), style = MaterialTheme.typography.bodySmall)
                                if (current.hasRenames) {
                                    Text(stringResource(I18nR.string.tsync_preview_conflicts), color = MaterialTheme.colorScheme.error)
                                }
                                current.entries.forEach { entry ->
                                    val marker = when (entry.action) {
                                        PreviewAction.ADD -> "+"
                                        PreviewAction.MODIFY -> "~"
                                        PreviewAction.DELETE -> "−"
                                        PreviewAction.RENAME -> "↪"
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("$marker  ${entry.path}", Modifier.weight(1f))
                                        if (entry.action == PreviewAction.RENAME && editing.direction == Direction.BOTH) {
                                            TextButton({ reviewing = entry }, enabled = running != editing.id) { Text(stringResource(I18nR.string.tsync_file_details)) }
                                        }
                                    }
                                }
                                if (current.truncated) Text(stringResource(I18nR.string.tsync_preview_limit))
                                Button({ requestSync(setup?.jobs?.find { it.id == editing.id } ?: editing) }) {
                                    Text(stringResource(I18nR.string.hc_sync_now))
                                }
                            }
                            previewWork?.state == WorkInfo.State.FAILED || previewWork?.state == WorkInfo.State.CANCELLED -> {
                                val failedJob = setup?.jobs?.find { it.id == editing.id }
                                Text(stringResource(syncStatusFailure(failedJob?.status).message))
                                TextButton({ showPreview(editing) }) { Text(stringResource(I18nR.string.hc_retry)) }
                            }
                            else -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                    Page.DELETE -> {
                        var root by remember { mutableStateOf(editing.local) }
                        var path by remember { mutableStateOf("") }
                        Strip { listOf(editing.local, editing.remote).forEach { TelosTechPill(it, it == root, { root = it }) } }
                        Field(stringResource(I18nR.string.tsync_relative_path_label), path) { path = it }
                        Button({ scope.syncAction(context, ::home) {
                            SyncEngine(context, AndroidCli(context).apply { detect() }).manual(editing, root, path)
                        } }, enabled = runCatching { relative(path) }.isSuccess) { Text(stringResource(I18nR.string.telos_trash_move)) }
                    }
                    Page.SETUP -> {
                        de.mm20.launcher2.ui.component.preferences.VirtualAppLockPreference(appId = "sync")
                        de.mm20.launcher2.ui.component.PerAppFontScaleSetting(appKey = "sync")
                        var global by remember(setup?.global) { mutableStateOf(setup?.global) }
                        RetentionPicker(global) { global = it }
                        Button({ persist { global?.expires(0); it.copy(global = global) } }) { Text(stringResource(I18nR.string.hc_save)) }
                        TelosCyberSectionLabel(stringResource(I18nR.string.hc_encrypted_backup))
                        Field(stringResource(I18nR.string.hc_password) + " · 10+", password, true) { password = it }
                        Text(stringResource(I18nR.string.tsync_import_replace_warning))
                        Strip {
                            OutlinedButton({ export.launch("TelosSync.bin") }, enabled = password.length >= 10) { Text(stringResource(I18nR.string.hc_export)) }
                            OutlinedButton({ restore.launch(arrayOf("*/*")) }, enabled = password.length >= 10) { Text(stringResource(I18nR.string.action_import)) }
                        }
                    }
                    Page.DESKTOP -> Unit
                }
            }
        }
    }
    pendingSync?.let { job ->
        TelosDialog(
            onDismissRequest = { pendingSync = null },
            containerColor = virtualAppPopup(),
            title = { Text(job.name) },
            text = { Text(stringResource(I18nR.string.tsync_delete_warning)) },
            confirmButton = { TextButton({ pendingSync = null; enqueue(context, job, false) }) { Text(stringResource(I18nR.string.hc_sync_now)) } },
            dismissButton = {
                Row {
                    TextButton({ pendingSync = null }) { Text(stringResource(I18nR.string.hc_cancel)) }
                    TextButton({ pendingSync = null; showPreview(job) }) { Text(stringResource(I18nR.string.pdft_preview)) }
                }
            },
        )
    }
    reviewing?.let { entry ->
        ConflictReview(editing, entry, dismiss = { reviewing = null }) { selected ->
            val reviewedJob = editing
            reviewing = null
            var saved: SyncJob? = null
            scope.syncAction(context, { saved?.let(::showPreview) }) { current ->
                val old = current.jobs.single { it.id == reviewedJob.id }
                require(old.local == reviewedJob.local && old.remote == reviewedJob.remote && old.direction == reviewedJob.direction)
                val next = old.copy(conflict = selected)
                SyncStore.save(context, current.save(next))
                saved = next
            }
        }
    }
}

private fun Context.readDocument(uri: Uri): ByteArray = requireNotNull(contentResolver.openInputStream(uri)).use { input ->
    val data = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        require(data.size() + n <= 16 * 1024 * 1024)
        data.write(buffer, 0, n)
    }
    data.toByteArray()
}
