package de.mm20.launcher2.ui.store
import de.mm20.launcher2.i18n.R as I18nR

import de.mm20.launcher2.comms.search.TelosSearch
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.mm20.launcher2.preferences.comms.CommsSettings
import de.mm20.launcher2.store.action.StoreAction
import de.mm20.launcher2.store.action.StoreActionHandler
import de.mm20.launcher2.store.model.AppSource
import de.mm20.launcher2.store.model.StoreItem
import de.mm20.launcher2.store.options.GlobalOptions
import de.mm20.launcher2.store.options.ItemOptions
import de.mm20.launcher2.store.options.StoreOptions
import de.mm20.launcher2.store.parser.StoreUrlParser
import de.mm20.launcher2.store.repository.StoreRepository
import de.mm20.launcher2.store.updater.StoreTools
import de.mm20.launcher2.store.updater.StoreUpdater
import de.mm20.launcher2.freeze.AutoFreezeController
import de.mm20.launcher2.freeze.FreezeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import androidx.compose.runtime.Immutable

/** Per-item state of an in-progress/finished [StoreViewModel.onAppActionClicked] call. */
enum class StoreInstallUiState {
    Idle,
    Downloading,
    /**
     * Either a privileged (Shizuku/root) install is running silently, or the standard
     * [android.content.pm.PackageInstaller] session has been handed off to the system's install
     * confirmation UI. The real completion signal is the package manager showing the new version,
     * which [StoreViewModel.installStates] picks up (the Store reads what is installed live).
     */
    Installing,
    Installed,
    Failed,
}

enum class StoreFilter { All, Updates, Installed, NotInstalled, TrackOnly }

/** An app of the list together with its settings, ready to show. */
@Immutable
data class StoreRow(
    val item: StoreItem,
    val options: ItemOptions,
    /** A new version exists and the app is not pinned and the version was not skipped */
    val updateAvailable: Boolean,
)

/** An installed app that could be added to the Store. */
@Immutable
data class InstalledCandidate(val packageName: String, val label: String)

/**
 * The Store: tracked apps (the Obtainium side) and the Telos apps. Follows the `KoinComponent` +
 * `by inject()` pattern since this VM has a single, app-wide dependency shape.
 */
class StoreViewModel : ViewModel(), KoinComponent {

    private fun sourceText(s: AppSource): String = when (s) {
        is AppSource.GitHub -> "${s.owner} ${s.repo}"
        is AppSource.FDroid -> s.repoUrl
        is AppSource.DirectApk -> s.downloadUrl
        is AppSource.AffiliatePlayStore -> s.packageName
        is AppSource.AffiliateDirect -> s.downloadUrl
        is AppSource.GitLab -> "${s.host} ${s.path}"
        is AppSource.Gitea -> "${s.host} ${s.owner} ${s.repo}"
        is AppSource.SourceForge -> s.project
        is AppSource.Html -> s.pageUrl
    }

    private val context: Context by inject()
    private fun str(id: Int, vararg args: Any): String = context.getString(id, *args)
    private val repository: StoreRepository by inject()
    private val actionHandler: StoreActionHandler by inject()
    private val downloader: de.mm20.launcher2.store.installer.Downloader by inject()
    private val tools: StoreTools by inject()
    private val updater: StoreUpdater by inject()
    val options: StoreOptions by inject()
    val settings: CommsSettings by inject()
    private val freezeManager: FreezeManager by inject()
    private val autoFreeze: AutoFreezeController by inject()

    val items: StateFlow<List<StoreItem>> = repository.observeItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val appInstaller: de.mm20.launcher2.store.installer.AppInstaller by inject()
    private val fossUpdates: de.mm20.launcher2.appmanagement.FossUpdateRepository by inject()
    fun externalInstallers() = appInstaller.externalInstallers()

    val global: StateFlow<GlobalOptions> = options.global

    /** Addresses of the tracked apps, to show which recommended apps are already in the list */
    val trackedUrls: StateFlow<Set<String>> = items
        .map { list -> list.map { StoreUrlParser.toUrl(it.source).lowercase() }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    // ---- list state ----

    val query = MutableStateFlow("")
    val filter = MutableStateFlow(StoreFilter.All)
    val category = MutableStateFlow<String?>(null)

    val rows: StateFlow<List<StoreRow>> = combine(items, options.items) { list, opts ->
        list.map { item ->
            val o = opts[item.id] ?: ItemOptions()
            val update = item.hasUpdate && !o.pinned && !(o.skippedVersion != null && o.skippedVersion == item.latestRelease?.version)
            StoreRow(item, o, update)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val visibleRows: StateFlow<List<StoreRow>> = combine(rows, query, filter, category) { all, q, f, c ->
        all.asSequence()
            .filter { row ->
                when (f) {
                    StoreFilter.All -> true
                    StoreFilter.Updates -> row.updateAvailable
                    StoreFilter.Installed -> row.item.installedVersionCode != null
                    StoreFilter.NotInstalled -> row.item.installedVersionCode == null
                    StoreFilter.TrackOnly -> row.options.trackOnly
                }
            }
            .filter { c == null || it.options.category == c }
            .filter { q.isBlank() || TelosSearch.matches(q, it.item.displayName, it.item.packageName, sourceText(it.item.source), it.options.note, it.options.category) }
            .sortedWith(storeUpdateOrder(context.packageName))
            .toList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<String>> = rows.map { r ->
        r.map { it.options.category }.filter { it.isNotBlank() }.distinct().sorted()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // ---- install state ----

    private val _installStates = MutableStateFlow<Map<String, StoreInstallUiState>>(emptyMap())

    /** [_installStates] without the transient entries of apps that now show as installed and current */
    val installStates: StateFlow<Map<String, StoreInstallUiState>> =
        combine(items, _installStates, actionHandler.queue.state) { items, localStates, queue ->
            val states = localStates + queue.entries.associate { entry ->
                entry.id to if (entry.phase == de.mm20.launcher2.store.updater.StoreQueuePhase.Installing)
                    StoreInstallUiState.Installing else StoreInstallUiState.Downloading
            }
            val itemsById = items.associateBy { it.id }
            states.filterKeys { id ->
                val item = itemsById[id] ?: return@filterKeys true
                val state = states.getValue(id)
                val isTransient = state == StoreInstallUiState.Downloading || state == StoreInstallUiState.Installing
                val resolved = item.installedVersionCode != null && !item.hasUpdate
                !(isTransient && resolved)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message
    fun consumeMessage() { _message.value = null }
    private val _installationError = MutableStateFlow<String?>(null)
    val installationError: StateFlow<String?> = _installationError
    fun consumeInstallationError() { _installationError.value = null }

    init {
        viewModelScope.launch {
            de.mm20.launcher2.store.installer.InstallEvents.events.collect { event ->
                items.value.filter { it.packageName == event.packageName }.forEach {
                    setState(it.id, if (event.success) StoreInstallUiState.Installed else StoreInstallUiState.Failed)
                }
                if (!event.success) _installationError.value = event.packageName + ": " +
                    str(I18nR.string.au_store_msg_install_failed) + "\n" + event.details
            }
        }
    }

    fun item(id: String): Flow<StoreItem?> = repository.observeItem(id)

    // ---- adding ----

    fun addFromUrl(url: String, packageName: String = "", onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val result = runCatching { tools.addFromUrl(url.trim(), packageName) }.getOrElse { Result.failure(it) }
            result.onSuccess { onResult(null) }.onFailure { onResult(it.message ?: str(I18nR.string.au_store_msg_add_failed)) }
        }
    }

    /** Adds an app of the recommended list and immediately triggers direct installation */
    fun addRecommended(app: de.mm20.launcher2.store.catalog.RecommendedApp, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val result = runCatching { tools.addSource(app.source, app.name, app.packageName) }.getOrElse { Result.failure(it) }
            result.onSuccess { item ->
                item?.let { performUpdates(listOf(it)) }
                onResult(null)
            }.onFailure { onResult(it.message ?: str(I18nR.string.au_store_msg_add_failed)) }
        }
    }

    fun getOrCreateItemForPackage(packageName: String, onReady: (String) -> Unit) {
        val existing = rows.value.firstOrNull { it.item.packageName == packageName }
        if (existing != null) {
            onReady(existing.item.id)
            return
        }
        viewModelScope.launch {
            val label = runCatching {
                val pm = context.packageManager
                val info = pm.getApplicationInfo(packageName, 0)
                pm.getApplicationLabel(info).toString()
            }.getOrDefault(packageName)

            val source = AppSource.DirectApk("https://play.google.com/store/apps/details?id=$packageName")
            val id = runCatching {
                tools.addSource(source, label, packageName).getOrNull()?.id
            }.getOrNull()

            if (id != null) {
                onReady(id)
            } else {
                val idMatch = rows.value.firstOrNull { it.item.packageName == packageName }?.item?.id
                if (idMatch != null) onReady(idMatch)
            }
        }
    }

    private val _pendingLinkImport = MutableStateFlow<de.mm20.launcher2.store.transfer.StoreLinkImport?>(null)
    val pendingLinkImport: StateFlow<de.mm20.launcher2.store.transfer.StoreLinkImport?> = _pendingLinkImport

    /** Prepare a locally validated import or prefill the ordinary Add dialog. Never add on receipt. */
    fun handleLink(link: String, onPrefill: (String) -> Unit) {
        if (link.isBlank()) return
        _pendingLinkImport.value = null
        if (link.length > 256 * 1024) {
            _message.value = str(I18nR.string.au_store_msg_link_unreadable)
            return
        }
        val uri = Uri.parse(link)
        if (uri.scheme.equals("obtainium", true) &&
            (uri.host.equals("app", true) || uri.host.equals("apps", true))) {
            val payload = Uri.decode(uri.encodedPath.orEmpty().removePrefix("/"))
            _pendingLinkImport.value = de.mm20.launcher2.store.transfer.StoreLinkImport.preview(
                payload, multiple = uri.host.equals("apps", true),
            )
            if (_pendingLinkImport.value == null) _message.value = str(I18nR.string.au_store_msg_link_unreadable)
            return
        }
        val address = if (uri.scheme.equals("obtainium", true) && uri.host.equals("add", true))
            uri.getQueryParameter("url") ?: Uri.decode(uri.encodedPath.orEmpty().removePrefix("/"))
        else link
        if (StoreUrlParser.parse(address) == null) {
            _message.value = str(I18nR.string.au_store_msg_link_unreadable)
        } else onPrefill(address)
    }

    fun dismissLinkImport() { _pendingLinkImport.value = null }

    fun confirmLinkImport() {
        val pending = _pendingLinkImport.value ?: return
        _pendingLinkImport.value = null
        viewModelScope.launch {
            val summary = runCatching { tools.importObtainium(pending.json) }.getOrNull()
            _message.value = when {
                summary == null -> str(I18nR.string.au_store_msg_link_unreadable)
                summary.added > 0 -> str(I18nR.string.au_store_msg_app_added)
                summary.skipped > 0 -> str(I18nR.string.au_store_msg_already_listed)
                else -> str(I18nR.string.au_store_msg_unsupported)
            }
        }
    }

    // ---- checking and installing ----

    fun checkAll() {
        if (_checking.value) return
        viewModelScope.launch {
            _checking.value = true
            // Never delete tracked items here: a frozen, work-profile or temporarily
            // invisible package would lose its source and options silently.

            val summary = try {
                runCatching { updater.checkAll(background = false) }.getOrNull()
            } finally {
                _checking.value = false
            }
            _message.value = when {
                summary == null -> str(I18nR.string.au_store_msg_check_failed)
                summary.updates.isNotEmpty() -> str(I18nR.string.au_store_msg_updates_available, summary.updates.size)
                summary.failed > 0 -> str(I18nR.string.au_store_msg_up_to_date_unreachable, summary.failed)
                else -> str(I18nR.string.au_store_msg_all_up_to_date)
            }
            publishStoreBadge()
        }
    }

    private fun publishStoreBadge() {
        val foss = rows.value.count { it.updateAvailable }
        val play = _playApps.value.count { it.updateAvailable == true }
        fossUpdates.setStoreUpdateCount(foss + play)
    }

    fun checkOne(item: StoreItem) {
        if (_checking.value) return
        viewModelScope.launch {
            _checking.value = true
            val ok = try {
                runCatching { updater.checkOne(item) }.getOrDefault(false)
            } finally {
                _checking.value = false
            }
            if (!ok) _message.value = str(I18nR.string.au_store_msg_source_unreachable, item.displayName)
        }
    }

    val pendingUpdates = MutableStateFlow<List<StoreItem>>(emptyList())
    private val activeInstalls = mutableSetOf<String>()

    fun updateAll() {
        requestUpdates(
            rows.value
                .filter { it.updateAvailable && !it.options.trackOnly }
                .sortedWith(storeUpdateOrder(context.packageName))
                .map { it.item },
        )
    }

    private fun requestUpdates(targets: List<StoreItem>) {
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val silent = runCatching { appInstaller.canInstallSilently() }.getOrDefault(false)
            val needsConsent = !silent && targets.any {
                !it.isTelosLauncher(context.packageName) &&
                    !(options.item(it.id).autoUpdate ?: global.value.autoInstall)
            }
            if (needsConsent) {
                pendingUpdates.value = mergePendingStoreUpdates(pendingUpdates.value, targets)
            } else performUpdates(targets)
        }
    }

    fun confirmUpdates(automatic: Boolean) {
        val targets = pendingUpdates.value
        pendingUpdates.value = emptyList()
        if (automatic) targets.filterNot { it.isTelosLauncher(context.packageName) }
            .forEach { item -> options.update(item.id) { it.copy(autoUpdate = true) } }
        performUpdates(targets)
    }

    fun dismissUpdates() { pendingUpdates.value = emptyList() }
    private fun performUpdates(targets: List<StoreItem>) {
        if (targets.isEmpty()) return
        viewModelScope.launch {
            // Register every approved request now; the shared queue, not each ViewModel,
            // admits at most three (or one) and reserves a launcher-exclusive final slot.
            coroutineScope {
                targets.sortedWith(storeBulkUpdateOrder(context.packageName)).forEach { item ->
                    launch(start = CoroutineStart.UNDISPATCHED) { installNow(item, targets.size == 1) }
                }
            }
        }
    }

    /**
     * Installs/updates [item], or - if it's already installed and up to date - launches it. For apps
     * that are only tracked, the source page opens instead (they are never installed from here).
     */
    fun resumeDownload(item: StoreItem) {
        if (actionHandler.queue.resume(item.id)) return
        // A cancelled or previous-process partial is not an install authorization.
        requestUpdates(listOf(item))
    }

    fun onAppActionClicked(item: StoreItem) {
        if (actionHandler.queue.state.value.entries.any { it.id == item.id }) return
        val o = options.item(item.id)
        if (item.installedVersionCode != null && !item.hasUpdate) {
            openApp(item.packageName)
            return
        }
        if (o.trackOnly) {
            openUrl(StoreUrlParser.toUrl(item.source))
            return
        }
        if (downloader.progress.value[item.id]?.status == de.mm20.launcher2.store.installer.StoreDownloadStatus.Paused) {
            resumeDownload(item)
            return
        }
        if (item.installedVersionCode != null && item.hasUpdate) requestUpdates(listOf(item))
        else viewModelScope.launch { installNow(item) }
    }

    private suspend fun installNow(item: StoreItem, openSourceOnMismatch: Boolean = true) {
        if (!activeInstalls.add(item.id)) return
        try {
        setState(item.id, StoreInstallUiState.Downloading)
        val result = try {
            actionHandler.install(item) { setState(item.id, StoreInstallUiState.Installing) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            setState(item.id, StoreInstallUiState.Idle)
            throw e
        } catch (e: Exception) {
            StoreAction.Failed(e.message ?: str(I18nR.string.au_store_msg_install_failed), e)
        }
        when (val action = result) {
            is StoreAction.Installed -> setState(item.id, StoreInstallUiState.Installed)
            is StoreAction.Installing -> setState(item.id, StoreInstallUiState.Idle) // retained queue entry owns the pending UI
            is StoreAction.Skipped, is StoreAction.LaunchedPlayStore -> setState(item.id, StoreInstallUiState.Idle)
            is StoreAction.Failed -> {
                if (action.signatureMismatch && openSourceOnMismatch && openInstallingStore(item.packageName)) {
                    setState(item.id, StoreInstallUiState.Idle)
                    return
                }
                setState(item.id, StoreInstallUiState.Failed)
                _installationError.value = "${item.displayName}: ${action.reason}"
            }
        }
        } finally { activeInstalls.remove(item.id) }
    }

    private suspend fun openInstallingStore(packageName: String): Boolean {
        val installer = installedBy(context, packageName) ?: return false
        if (installer == context.packageName || installer == packageName) return false
        val preferred = context.packageManager.getLaunchIntentForPackage(installer)?.component
        return freezeManager.launchThawed(installer, android.os.Process.myUserHandle(), preferred) { component ->
            val details = android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("market://details").buildUpon().appendQueryParameter("id", packageName).build())
                .setPackage(installer).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(details) }.isSuccess ||
                runCatching {
                    context.startActivity(android.content.Intent.makeMainActivity(component)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }.isSuccess
        }
    }

    fun uninstall(item: StoreItem) = actionHandler.uninstall(item.packageName)

    fun remove(item: StoreItem) {
        actionHandler.queue.cancel(item.id)
        viewModelScope.launch {
            repository.deleteItem(item.id)
            options.remove(item.id)
        }
    }

    // ---- per-app settings ----

    fun setOptions(id: String, change: (ItemOptions) -> ItemOptions) = options.update(id, change)

    /** Changes the filter and the pre-release switch of an app's source */
    fun setSourceFilter(item: StoreItem, regex: String?, includePrereleases: Boolean) {
        val r = regex?.takeIf { it.isNotBlank() }
        val source = when (val s = item.source) {
            is AppSource.GitHub -> s.copy(assetNameRegex = r, includePrereleases = includePrereleases)
            is AppSource.GitLab -> s.copy(assetNameRegex = r, includePrereleases = includePrereleases)
            is AppSource.Gitea -> s.copy(assetNameRegex = r, includePrereleases = includePrereleases)
            is AppSource.SourceForge -> s.copy(assetNameRegex = r)
            is AppSource.Html -> s.copy(linkRegex = r)
            else -> return
        }
        viewModelScope.launch {
            // A release from the old asset filter is not authorization for the new source.
            val changed = item.copy(source = source, latestRelease = null, lastCheckedAt = null)
            repository.insertItem(changed)
            updater.checkOne(changed)
        }
    }

    fun rename(item: StoreItem, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.insertItem(item.copy(displayName = name.trim())) }
    }

    fun setGlobal(change: (GlobalOptions) -> GlobalOptions) = options.updateGlobal(change)

    // ---- import and export ----

    fun export(uri: Uri) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = tools.exportObtainium()
                    context.contentResolver.openOutputStream(uri)!!.use { it.write(json.toByteArray()) }
                }.isSuccess
            }
            _message.value = if (ok) str(I18nR.string.au_store_msg_exported) else str(I18nR.string.au_store_msg_export_failed)
        }
    }

    fun import(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)!!.bufferedReader().use {
                        de.mm20.launcher2.store.transfer.ObtainiumTransfer.readExport(it)
                    }
                }.getOrNull()
            }
            if (text == null) {
                _message.value = str(I18nR.string.au_store_msg_read_failed)
                return@launch
            }
            runCatching { tools.importObtainium(text) }
                .onSuccess {
                    _message.value = listOfNotNull(
                        str(I18nR.string.au_store_msg_imported_added, it.added),
                        if (it.skipped > 0) str(I18nR.string.au_store_msg_imported_skipped, it.skipped) else null,
                        if (it.unsupported > 0) str(I18nR.string.au_store_msg_imported_unsupported, it.unsupported) else null,
                    ).joinToString(", ")
                    if (it.added > 0) checkAll()
                }
                .onFailure { _message.value = str(I18nR.string.au_store_msg_not_obtainium) }
        }
    }

    // ---- apps that are already installed ----

    suspend fun installedCandidates(): List<InstalledCandidate> = withContext(Dispatchers.IO) {
        val tracked = repository.getAll().map { it.packageName }.toSet()
        val pm = context.packageManager
        pm.getInstalledApplications(0)
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != context.packageName && it.packageName !in tracked }
            .map { InstalledCandidate(it.packageName, pm.getApplicationLabel(it).toString()) }
            .sortedBy { it.label.lowercase() }
    }

    /** Looks each app up in F-Droid and IzzyOnDroid and adds those that are found. */
    fun importInstalled(selected: List<InstalledCandidate>, onDone: (found: Int) -> Unit) {
        viewModelScope.launch {
            var found = 0
            for (app in selected) {
                val source = runCatching { tools.findSourceForInstalled(app.packageName) }.getOrNull() ?: continue
                val item = StoreItem(
                    id = java.util.UUID.randomUUID().toString(),
                    packageName = app.packageName,
                    displayName = app.label,
                    source = source,
                )
                options.update(item.id) { de.mm20.launcher2.store.updater.StoreUpdatePolicy.discoveredOptions() }
                repository.insertItem(item)
                found++
            }
            if (found > 0) runCatching { updater.checkAll(background = false) }
            onDone(found)
        }
    }

    // ---- Telos apps ----

    val disabledTelosApps: StateFlow<Set<String>> = settings.disabledVirtualApps
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    fun setTelosAppEnabled(key: String, enabled: Boolean) {
        if (enabled) de.mm20.launcher2.base.VirtualAppGuard.reset(context, key)
        settings.setVirtualAppEnabled(key, enabled)
    }

    // ---- Play Store inventory ----

    val playStoreInstalled: Boolean = PlayStoreInventory.isPlayStoreInstalled(context)

    val playQuery = MutableStateFlow("")
    val playFilterUpdates = MutableStateFlow(false)
    private val _playApps = MutableStateFlow<List<PlayStoreApp>>(emptyList())
    val playApps: StateFlow<List<PlayStoreApp>> = _playApps
    val playChecking = MutableStateFlow(false)

    val visiblePlayApps: StateFlow<List<PlayStoreApp>> =
        combine(_playApps, playQuery, playFilterUpdates) { list, q, updatesOnly ->
            val pkg = context.packageName
            list.asSequence()
                .filter { !updatesOnly || it.updateAvailable == true }
                .filter { q.isBlank() || TelosSearch.matches(q, it.label, it.packageName, it.versionName) }
                .sortedWith(
                    compareByDescending<PlayStoreApp> { it.updateAvailable == true && it.packageName == pkg }
                        .thenByDescending { it.updateAvailable == true }
                        .thenBy { it.label.lowercase() },
                )
                .toList()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun refreshPlayApps() {
        if (!playStoreInstalled) return
        viewModelScope.launch {
            val listed = withContext(Dispatchers.IO) {
                PlayStoreInventory.installedFromPlay(context) { freezeManager.isFrozen(it) }
            }
            _playApps.value = listed
        }
    }

    fun checkPlayUpdates() {
        if (!playStoreInstalled) return
        viewModelScope.launch {
            playChecking.value = true
            try {
                val current = _playApps.value.ifEmpty {
                    withContext(Dispatchers.IO) {
                        PlayStoreInventory.installedFromPlay(context) { freezeManager.isFrozen(it) }
                    }
                }
                val updated = current.toMutableList()
                for (i in updated.indices) {
                    val listing = withContext(Dispatchers.IO) {
                        PlayStoreInventory.listingVersion(updated[i].packageName)
                    }
                    val app = updated[i]
                    updated[i] = app.copy(
                        playVersion = listing,
                        updateAvailable = PlayStoreInventory.updateAvailable(app.versionName, listing),
                    )
                    _playApps.value = updated.toList()
                }
            } finally {
                playChecking.value = false
                publishStoreBadge()
            }
        }
    }

    fun updatePlayApp(packageName: String) {
        viewModelScope.launch {
            autoFreeze.pauseForPlayUpdates(
                listOf(packageName),
                blockNetwork = options.global.value.playUpdateBlockNetwork,
            )
            waitUntilUnfrozen(listOf(packageName, PlayStoreInventory.PLAY_PACKAGE))
            PlayStoreInventory.openPlayApp(context, packageName)
        }
    }

    fun updateAllPlayApps() {
        viewModelScope.launch {
            val listed = _playApps.value.ifEmpty {
                withContext(Dispatchers.IO) {
                    PlayStoreInventory.installedFromPlay(context) { freezeManager.isFrozen(it) }
                }.also { _playApps.value = it }
            }
            val thaw = listed.map { it.packageName }
            autoFreeze.pauseForPlayUpdates(
                thaw,
                blockNetwork = options.global.value.playUpdateBlockNetwork,
            )
            waitUntilUnfrozen(thaw + PlayStoreInventory.PLAY_PACKAGE)
            PlayStoreInventory.openPlayUpdates(context)
        }
    }

    private suspend fun waitUntilUnfrozen(packages: Collection<String>) {
        val deadline = System.currentTimeMillis() + PLAY_THAW_WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            val stillFrozen = withContext(Dispatchers.IO) {
                packages.filter { freezeManager.isFrozen(it) }
            }
            if (stillFrozen.isEmpty()) return
            delay(200)
        }
    }

    // ---- helpers ----

    fun installState(id: String): StoreInstallUiState = installStates.value[id] ?: StoreInstallUiState.Idle

    private fun openApp(packageName: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun setState(id: String, state: StoreInstallUiState) {
        _installStates.value = _installStates.value + (id to state)
    }

    private companion object {
        const val PLAY_THAW_WAIT_MS = 20_000L
    }
}

fun StoreRow.isTelosLauncher(launcherPackage: String): Boolean {
    return item.isTelosLauncher(launcherPackage)
}

fun StoreItem.isTelosLauncher(launcherPackage: String): Boolean {
    return de.mm20.launcher2.store.updater.StoreUpdatePolicy.isTelosLauncher(this, launcherPackage)
}

fun storeBulkUpdateOrder(launcherPackage: String): Comparator<StoreItem> =
    compareBy<StoreItem> { it.isTelosLauncher(launcherPackage) }
        .thenBy { it.displayName.lowercase() }

fun mergePendingStoreUpdates(
    current: List<StoreItem>,
    extra: List<StoreItem>,
): List<StoreItem> = (current + extra).distinctBy { it.id }

fun storeUpdateOrder(launcherPackage: String): Comparator<StoreRow> =
    compareByDescending<StoreRow> { it.updateAvailable && it.isTelosLauncher(launcherPackage) }
        .thenByDescending { it.updateAvailable }
        .thenBy { it.item.displayName.lowercase() }
