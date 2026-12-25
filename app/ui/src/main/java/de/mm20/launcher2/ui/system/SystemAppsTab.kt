package de.mm20.launcher2.ui.system

import android.app.ActivityManager
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Process
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.base.R as BaseR
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import de.mm20.launcher2.freeze.AppControlHistory
import de.mm20.launcher2.freeze.AppHardeningPreset
import de.mm20.launcher2.freeze.AppHardeningPresets
import de.mm20.launcher2.freeze.AppPowerTools
import de.mm20.launcher2.freeze.AppStandbyBucket
import de.mm20.launcher2.freeze.AppUsageStatsProvider
import de.mm20.launcher2.freeze.BloatDescriptions
import de.mm20.launcher2.freeze.CustomHardeningPreset
import de.mm20.launcher2.freeze.CustomHardeningPresetsStore
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.freeze.UadSafetyTier
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.api.AppRule
import de.mm20.launcher2.network.api.LogController
import de.mm20.launcher2.preferences.freeze.FreezeSettings
import de.mm20.launcher2.profiles.Profile
import de.mm20.launcher2.profiles.ProfileManager
import de.mm20.launcher2.ui.component.TelosCommandHud
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.TelosFloatingGlassToolbar
import de.mm20.launcher2.ui.component.TelosHudAction
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.dialogs.TelosBottomSheet
import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import de.mm20.launcher2.ui.component.readableTechTextColor
import de.mm20.launcher2.ui.component.tabularNumbers
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.layout.UiSpacing
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.network.firewall.NetworkPackageFirewallRoute
import de.mm20.launcher2.ui.network.firewall.NetworkRuleToggle
import de.mm20.launcher2.ui.settings.freeze.FreezeDashboardRoute
import de.mm20.launcher2.ui.store.AppIcon
import de.mm20.launcher2.ui.store.EmptyMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

private enum class FreezeDeskFilter {
    All,
    Frozen,
    NetBlocked,
    Dormant,
    Running,
    SafeBloat,
    Bloat,
    User,
    System,
}

private enum class FreezeDeskSort {
    Name,
    Size,
    Recent,
    Dormant,
    Blocked,
}

private enum class BatchOperation {
    Freeze,
    Unfreeze,
    BlockNet,
    Optimize,
}

internal data class InstalledSystemRow(
    val pkg: String,
    val label: String,
    val size: String,
    val frozen: Boolean,
    val system: Boolean,
    val running: Boolean,
    val bloat: Boolean,
    val userId: Int = Process.myUid() / 100000,
    val profile: Profile.Type = Profile.Type.Personal,
    val firewallBlocked: Boolean = false,
    val firewallLimited: Boolean = false,
    val uadTier: UadSafetyTier = UadSafetyTier.Unknown,
    val appId: Int = -1,
    val sizeBytes: Long = 0L,
    val lastUpdateTimeMs: Long = 0L,
    val lastTimeUsedMs: Long = 0L,
    val dormant: Boolean = false,
    val blockedHits: Int = 0,
) {
    val rowKey: String get() = "$userId:$pkg"
}

/** Applications hub: Freeze Desk (compact Command HUD, sorting, dormant advisor, multi-select batch bar, 1-tap presets). */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SystemAppsTab(
    onOpenDetails: (String) -> Unit,
    selectedProfile: Int? = null,
    onSelectedProfile: ((Int) -> Unit)? = null,
    hudQuery: String? = null,
    onHudQuery: ((String) -> Unit)? = null,
    highlightedPackage: String? = null,
    onOpenHistory: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backStack = LocalBackStack.current
    val freeze: FreezeManager = koinInject()
    val firewall: de.mm20.launcher2.network.api.FirewallController = koinInject()
    val directory: de.mm20.launcher2.network.api.AppDirectory = koinInject()
    val logController: LogController = koinInject()
    val usageStats: AppUsageStatsProvider = koinInject()
    val descriptions: BloatDescriptions = koinInject()
    val settings: FreezeSettings = koinInject()
    val profileManager: ProfileManager = koinInject()
    val history: AppControlHistory = koinInject()
    val customPresetsStore: CustomHardeningPresetsStore = koinInject()
    val profiles by profileManager.profiles.collectAsStateWithLifecycle(emptyList())
    val uad by descriptions.data.collectAsStateWithLifecycle()
    val backend by freeze.activeBackend.collectAsStateWithLifecycle()
    val appRules by firewall.appRules.collectAsStateWithLifecycle()
    val dirApps by directory.apps.collectAsStateWithLifecycle()
    val logSummaries by logController.appSummaries.collectAsStateWithLifecycle()
    val historyEntries by history.entries.collectAsStateWithLifecycle()
    val customPresets by customPresetsStore.presets.collectAsStateWithLifecycle()

    val gridState = rememberLazyGridState()
    var listView by rememberSaveable { mutableStateOf(true) }
    var selectedPackage by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedKeys by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var localQuery by rememberSaveable { mutableStateOf("") }
    val query = hudQuery ?: localQuery
    val setQuery: (String) -> Unit = onHudQuery ?: { localQuery = it }
    var filterOrdinal by rememberSaveable { mutableIntStateOf(FreezeDeskFilter.All.ordinal) }
    val filter = FreezeDeskFilter.entries.getOrElse(filterOrdinal) { FreezeDeskFilter.All }
    var sortOrdinal by rememberSaveable { mutableIntStateOf(FreezeDeskSort.Name.ordinal) }
    val sort = FreezeDeskSort.entries.getOrElse(sortOrdinal) { FreezeDeskSort.Name }
    var showSortMenu by remember { mutableStateOf(false) }
    var localProfileFilter by rememberSaveable { mutableIntStateOf(-1) }
    val profileFilter = selectedProfile ?: localProfileFilter
    val setProfileFilter: (Int) -> Unit = onSelectedProfile ?: { localProfileFilter = it }
    var apps by remember { mutableStateOf<List<InstalledSystemRow>>(emptyList()) }
    var revision by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var busyPkg by remember { mutableStateOf<String?>(null) }
    var batchBusy by remember { mutableStateOf(false) }
    var pendingBatch by remember { mutableStateOf<BatchOperation?>(null) }
    var showBatchPresets by remember { mutableStateOf(false) }
    var showBatchBucket by remember { mutableStateOf(false) }
    var showCreateCustomPreset by remember { mutableStateOf(false) }
    var showSinglePresetsFor by remember { mutableStateOf<InstalledSystemRow?>(null) }
    var showLocalHistory by remember { mutableStateOf(false) }
    var historyUndoBusy by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<String?>(null) }
    val fontScale = LocalDensity.current.fontScale
    val labeledActions = fontScale >= 1.3f

    val pkgToAppId = remember(dirApps) {
        buildMap<String, Int> {
            dirApps.forEach { entry -> entry.packages.forEach { put(it, entry.appId) } }
        }
    }
    val blockedHitsByAppId = remember(logSummaries) {
        logSummaries.associate { it.appId to (it.connectionsBlocked + it.dnsBlocked) }
    }

    val batchExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val targets = apps.filter { it.rowKey in selectedKeys }.map { it.pkg }.distinct()
        if (targets.isEmpty()) return@rememberLauncherForActivityResult
        batchBusy = true
        scope.launch {
            try {
                val count = withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        AppPowerTools.exportBatchApks(context, targets, out)
                    } ?: 0
                }
                outcome = if (count > 0) {
                    context.getString(I18nR.string.apps_export_done, count)
                } else {
                    context.getString(I18nR.string.apps_export_failed)
                }
                selectedKeys = emptySet()
            } finally {
                batchBusy = false
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
    LaunchedEffect(Unit) {
        descriptions.entries()
        if (settings.bloatAutoUpdate.first()) descriptions.refresh()
        runCatching { directory.refresh() }
    }
    LaunchedEffect(revision, uad, profiles, appRules, pkgToAppId, blockedHitsByAppId) {
        loading = true
        apps =
            withContext(de.mm20.launcher2.coroutines.TelosDispatchers.Disk) {
                freeze.refreshBackendState()
                val pm = context.packageManager
                val launcherApps = context.getSystemService<LauncherApps>()
                val runningPkgs = runningPackageNames(context)
                val lastUsedMap = runCatching { usageStats.lastTimeUsedByPackage() }.getOrDefault(emptyMap())
                val hasUsagePerm = usageStats.hasPermission()
                val nowMs = System.currentTimeMillis()
                val pkgInfoByName = runCatching {
                    pm.getInstalledPackages(PackageManager.MATCH_DISABLED_COMPONENTS)
                        .associateBy { it.packageName }
                }.getOrDefault(emptyMap())
                val listed = mutableListOf<InstalledSystemRow>()
                val seen = HashSet<String>()
                val profileRows = profiles.ifEmpty {
                    listOf(Profile.fromContext(context))
                }
                fun buildRow(
                    pkg: String,
                    label: String,
                    sourceDir: String?,
                    system: Boolean,
                    userId: Int,
                    profileType: Profile.Type,
                ): InstalledSystemRow {
                    val appId = pkgToAppId[pkg] ?: -1
                    val rule = if (appId >= 0) appRules[appId] else null
                    val fwBlocked = rule != null && (rule.blockAll || (rule.blockWifi && rule.blockMobile))
                    val fwLimited = rule != null && !fwBlocked && !rule.isEmpty
                    val uadInfo = uad[pkg]
                    val bytes = java.io.File(sourceDir ?: "").length()
                    val pkgInfo = pkgInfoByName[pkg]
                    val firstInstall = pkgInfo?.firstInstallTime ?: 0L
                    val lastUpdate = pkgInfo?.lastUpdateTime ?: 0L
                    val lastUsed = lastUsedMap[pkg] ?: 0L
                    val frozenNow = freeze.isFrozen(pkg, userId)
                    val isDormant = hasUsagePerm && !system && !frozenNow &&
                        AppUsageStatsProvider.isDormant(lastUsed, firstInstall, nowMs)
                    return InstalledSystemRow(
                        pkg = pkg,
                        label = label,
                        size = android.text.format.Formatter.formatFileSize(context, bytes),
                        frozen = frozenNow,
                        system = system,
                        running = userId == Process.myUid() / 100000 && pkg in runningPkgs,
                        bloat = uadInfo != null,
                        userId = userId,
                        profile = profileType,
                        firewallBlocked = fwBlocked,
                        firewallLimited = fwLimited,
                        uadTier = AppHardeningPresets.safetyTier(uadInfo?.recommendation),
                        appId = appId,
                        sizeBytes = bytes,
                        lastUpdateTimeMs = lastUpdate,
                        lastTimeUsedMs = lastUsed,
                        dormant = isDormant,
                        blockedHits = if (appId >= 0) blockedHitsByAppId[appId] ?: 0 else 0,
                    )
                }
                for (profile in profileRows) {
                    val userId = profile.userHandle.hashCode()
                    val activities = runCatching {
                        launcherApps?.getActivityList(null, profile.userHandle).orEmpty()
                    }.getOrDefault(emptyList())
                    for (info in activities) {
                        val pkg = info.applicationInfo.packageName
                        if (pkg == context.packageName) continue
                        val key = "$userId:$pkg"
                        if (!seen.add(key)) continue
                        listed += buildRow(
                            pkg = pkg,
                            label = runCatching { info.label.toString() }.getOrDefault(pkg),
                            sourceDir = info.applicationInfo.sourceDir,
                            system = info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                            userId = userId,
                            profileType = profile.type,
                        )
                    }
                    if (profile.type == Profile.Type.Personal) {
                        val allFlags = PackageManager.MATCH_DISABLED_COMPONENTS or
                            PackageManager.MATCH_DISABLED_UNTIL_USED_COMPONENTS or
                            PackageManager.MATCH_UNINSTALLED_PACKAGES
                        pm.getInstalledApplications(allFlags)
                            .filter { app ->
                                app.packageName != context.packageName &&
                                    (app.sourceDir != null && java.io.File(app.sourceDir).exists())
                            }
                            .forEach { app ->
                                val pkg = app.packageName
                                val key = "$userId:$pkg"
                                if (!seen.add(key)) return@forEach
                                listed += buildRow(
                                    pkg = pkg,
                                    label = runCatching { app.loadLabel(pm).toString() }.getOrDefault(pkg),
                                    sourceDir = app.sourceDir,
                                    system = app.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                                    userId = userId,
                                    profileType = Profile.Type.Personal,
                                )
                            }
                    }
                }
                listed.sortedBy { it.label.lowercase(java.util.Locale.ROOT) }
            }
        loading = false
    }

    val frozenCount = remember(apps) { apps.count { it.frozen } }
    val blockedCount = remember(apps) { apps.count { it.firewallBlocked || it.firewallLimited } }
    val dormantCount = remember(apps) { apps.count { it.dormant } }
    val safeBloatCount = remember(apps) { apps.count { it.uadTier == UadSafetyTier.Recommended } }
    val profileTypes = remember(apps) { apps.map { it.profile }.distinct() }
    val visible =
        remember(apps, query, filter, profileFilter, sort) {
            val term = query.trim()
            val selectedProf = Profile.Type.entries.getOrNull(profileFilter)
            val filtered = apps.filter { row ->
                val matchesProfile = selectedProf == null || row.profile == selectedProf
                val matchesFilter =
                    when (filter) {
                        FreezeDeskFilter.All -> true
                        FreezeDeskFilter.Frozen -> row.frozen
                        FreezeDeskFilter.NetBlocked -> row.firewallBlocked || row.firewallLimited
                        FreezeDeskFilter.Dormant -> row.dormant
                        FreezeDeskFilter.Running -> row.running
                        FreezeDeskFilter.SafeBloat -> row.uadTier == UadSafetyTier.Recommended
                        FreezeDeskFilter.Bloat -> row.bloat
                        FreezeDeskFilter.System -> row.system
                        FreezeDeskFilter.User -> !row.system
                    }
                matchesProfile &&
                    matchesFilter &&
                    (term.isBlank() ||
                        row.label.contains(term, ignoreCase = true) ||
                        row.pkg.contains(term, ignoreCase = true))
            }
            when (sort) {
                FreezeDeskSort.Name -> filtered.sortedBy { it.label.lowercase(java.util.Locale.ROOT) }
                FreezeDeskSort.Size -> filtered.sortedByDescending { it.sizeBytes }
                FreezeDeskSort.Recent -> filtered.sortedByDescending { it.lastUpdateTimeMs }
                FreezeDeskSort.Dormant -> filtered.sortedWith(
                    compareBy<InstalledSystemRow> { it.lastTimeUsedMs }
                        .thenBy { it.label.lowercase(java.util.Locale.ROOT) }
                )
                FreezeDeskSort.Blocked -> filtered.sortedWith(
                    compareByDescending<InstalledSystemRow> { it.blockedHits }
                        .thenBy { it.label.lowercase(java.util.Locale.ROOT) }
                )
            }
        }

    val selectedRows = remember(apps, selectedKeys) {
        if (selectedKeys.isEmpty()) emptyList() else apps.filter { it.rowKey in selectedKeys }
    }

    val statusLine = buildString {
        append((backend?.name ?: context.getString(I18nR.string.hf_freeze_disconnected)).uppercase())
        append(" · ")
        append(frozenCount)
        append(' ')
        append(context.getString(I18nR.string.hf_freeze_frozen).uppercase())
        if (blockedCount > 0) {
            append(" · ")
            append(blockedCount)
            append(' ')
            append(context.getString(I18nR.string.apps_status_net_blocked).uppercase())
        }
    }

    fun toggleQuickFreeze(app: InstalledSystemRow) {
        if (busyPkg != null || batchBusy) return
        busyPkg = app.pkg
        scope.launch {
            try {
                val targetFrozen = !app.frozen
                val ok = withContext(Dispatchers.IO) {
                    if (app.frozen) freeze.unfreeze(app.pkg, app.userId)
                    else freeze.freeze(app.pkg, app.userId)
                }
                val succeeded = app.pkg in ok
                if (succeeded) {
                    history.recordFreeze(app.pkg, app.label, app.userId, frozenNow = targetFrozen)
                }
                outcome = context.getString(I18nR.string.freeze_hub_result, if (succeeded) 1 else 0, 1)
                revision++
            } finally {
                busyPkg = null
            }
        }
    }

    fun runBatchOperation(op: BatchOperation, targets: List<InstalledSystemRow>) {
        if (batchBusy || targets.isEmpty()) return
        batchBusy = true
        scope.launch {
            try {
                var okCount = 0
                withContext(Dispatchers.IO) {
                    when (op) {
                        BatchOperation.Freeze -> {
                            targets.groupBy { it.userId }.forEach { (uid, rows) ->
                                val res = freeze.freeze(rows.map { it.pkg }, uid)
                                rows.filter { it.pkg in res }.forEach { row ->
                                    okCount++
                                    history.recordFreeze(row.pkg, row.label, row.userId, frozenNow = true)
                                }
                            }
                        }
                        BatchOperation.Unfreeze -> {
                            targets.groupBy { it.userId }.forEach { (uid, rows) ->
                                val res = freeze.unfreeze(rows.map { it.pkg }, uid)
                                rows.filter { it.pkg in res }.forEach { row ->
                                    okCount++
                                    history.recordFreeze(row.pkg, row.label, row.userId, frozenNow = false)
                                }
                            }
                        }
                        BatchOperation.BlockNet -> {
                            val currentRules = firewall.appRules.value
                            val nextRules = mutableListOf<AppRule>()
                            targets.forEach { row ->
                                val id = if (row.appId >= 0) row.appId else directory.byPackage(row.pkg)?.appId ?: -1
                                if (id >= 0) {
                                    val prev = currentRules[id] ?: AppRule(id)
                                    val next = prev.copy(blockWifi = true, blockMobile = true, blockBackground = true)
                                    nextRules += next
                                    history.recordFirewallRule(row.pkg, row.label, prev, "Wi-Fi + Mobile + BG blocked")
                                    okCount++
                                }
                            }
                            if (nextRules.isNotEmpty()) firewall.setAppRules(nextRules)
                        }
                        BatchOperation.Optimize -> {
                            targets.forEach { row ->
                                if (AppHardeningPresets.compileArtProfile(row.pkg, row.userId)) {
                                    okCount++
                                    history.recordArtOptimize(row.pkg, row.label, row.userId)
                                }
                            }
                        }
                    }
                }
                outcome = context.getString(I18nR.string.apps_batch_done, okCount, targets.size)
                selectedKeys = emptySet()
                revision++
            } finally {
                batchBusy = false
            }
        }
    }

    fun runPreset(preset: AppHardeningPreset, targets: List<InstalledSystemRow>) {
        if (batchBusy || targets.isEmpty()) return
        batchBusy = true
        scope.launch {
            try {
                var okCount = 0
                targets.forEach { row ->
                    val res = AppHardeningPresets.apply(
                        preset = preset,
                        packageName = row.pkg,
                        label = row.label,
                        userId = row.userId,
                        freezeManager = freeze,
                        firewall = firewall,
                        directory = directory,
                        history = history,
                    )
                    if (res.anyApplied) okCount++
                }
                outcome = context.getString(I18nR.string.apps_preset_applied, okCount)
                selectedKeys = emptySet()
                revision++
            } finally {
                batchBusy = false
            }
        }
    }

    fun runCustomPreset(preset: CustomHardeningPreset, targets: List<InstalledSystemRow>) {
        if (batchBusy || targets.isEmpty()) return
        batchBusy = true
        scope.launch {
            try {
                var okCount = 0
                targets.forEach { row ->
                    val res = customPresetsStore.apply(
                        preset = preset,
                        packageName = row.pkg,
                        label = row.label,
                        userId = row.userId,
                        freezeManager = freeze,
                        firewall = firewall,
                        directory = directory,
                        history = history,
                    )
                    if (res.anyApplied) okCount++
                }
                outcome = context.getString(I18nR.string.apps_preset_applied, okCount)
                selectedKeys = emptySet()
                revision++
            } finally {
                batchBusy = false
            }
        }
    }

    fun runBatchStandbyBucket(bucket: AppStandbyBucket, targets: List<InstalledSystemRow>) {
        if (batchBusy || targets.isEmpty()) return
        batchBusy = true
        scope.launch {
            try {
                var okCount = 0
                withContext(Dispatchers.IO) {
                    targets.forEach { row ->
                        val prev = AppPowerTools.getStandbyBucket(row.pkg, row.userId)
                        if (AppPowerTools.setStandbyBucket(row.pkg, bucket, row.userId)) {
                            okCount++
                            history.recordStandbyBucket(row.pkg, row.label, row.userId, prev, bucket)
                        }
                    }
                }
                outcome = context.getString(I18nR.string.apps_batch_done, okCount, targets.size)
                selectedKeys = emptySet()
                revision++
            } finally {
                batchBusy = false
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = loading,
            onRefresh = { revision++ },
            modifier = Modifier.fillMaxSize(),
        ) {
        FreezeDeskGrid(
            apps = visible,
            listView = listView,
            gridState = gridState,
            onSelect = { row ->
                if (highlightedPackage != null) {
                    onOpenDetails(row.pkg)
                } else {
                    selectedPackage = row.rowKey
                }
            },
            selectedKeys = selectedKeys,
            onToggleSelection = { row ->
                selectedKeys = if (row.rowKey in selectedKeys) selectedKeys - row.rowKey else selectedKeys + row.rowKey
            },
            onQuickFreeze = ::toggleQuickFreeze,
            busyPkg = busyPkg,
            highlightedRowKey = highlightedPackage?.let { pkg -> apps.firstOrNull { it.pkg == pkg }?.rowKey },
            header = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    TelosCommandHud(
                        searchQuery = query,
                        onSearchQueryChange = setQuery,
                        searchPlaceholder = stringResource(I18nR.string.hf_freeze_search_apps),
                        status = statusLine,
                        pinnedActionsKey = "telos_apps_desk",
                        actions = listOf(
                            TelosHudAction(
                                id = "all",
                                icon = BaseR.drawable.apps_24px,
                                label = stringResource(I18nR.string.filter_all),
                                selected = filter == FreezeDeskFilter.All,
                                badge = apps.size.takeIf { it > 0 }?.toString(),
                                accent = TelosCyber.NeonCyan,
                                onClick = { filterOrdinal = FreezeDeskFilter.All.ordinal },
                            ),
                            TelosHudAction(
                                id = "frozen",
                                icon = BaseR.drawable.ac_unit_24px,
                                label = stringResource(I18nR.string.hf_freeze_frozen),
                                selected = filter == FreezeDeskFilter.Frozen,
                                badge = frozenCount.takeIf { it > 0 }?.toString(),
                                accent = TelosCyber.NeonCyan,
                                onClick = { filterOrdinal = FreezeDeskFilter.Frozen.ordinal },
                            ),
                            TelosHudAction(
                                id = "net_blocked",
                                icon = BaseR.drawable.wifi_off_24px,
                                label = stringResource(I18nR.string.apps_filter_net_blocked),
                                selected = filter == FreezeDeskFilter.NetBlocked,
                                badge = blockedCount.takeIf { it > 0 }?.toString(),
                                accent = TelosCyber.NeonMagenta,
                                onClick = { filterOrdinal = FreezeDeskFilter.NetBlocked.ordinal },
                            ),
                            TelosHudAction(
                                id = "safe_bloat",
                                icon = BaseR.drawable.verified_20px,
                                label = stringResource(I18nR.string.apps_filter_safe_debloat),
                                selected = filter == FreezeDeskFilter.SafeBloat,
                                badge = safeBloatCount.takeIf { it > 0 }?.toString(),
                                accent = TelosCyber.NeonGreen,
                                onClick = { filterOrdinal = FreezeDeskFilter.SafeBloat.ordinal },
                            ),
                            TelosHudAction(
                                id = "running",
                                icon = BaseR.drawable.bolt_24px,
                                label = stringResource(I18nR.string.freeze_dashboard_running_now),
                                selected = filter == FreezeDeskFilter.Running,
                                accent = TelosCyber.NeonGreen,
                                onClick = { filterOrdinal = FreezeDeskFilter.Running.ordinal },
                            ),
                            TelosHudAction(
                                id = "select_all",
                                icon = BaseR.drawable.check_circle_24px,
                                label = stringResource(I18nR.string.apps_batch_select_all),
                                selected = selectedKeys.isNotEmpty() && selectedKeys.size == visible.size && visible.isNotEmpty(),
                                accent = TelosCyber.NeonGreen,
                                onClick = {
                                    selectedKeys = if (selectedKeys.size == visible.size) emptySet()
                                    else visible.map { it.rowKey }.toSet()
                                },
                            ),
                            TelosHudAction(
                                id = "layout",
                                icon = if (listView) BaseR.drawable.apps_24px else BaseR.drawable.filter_alt_24px,
                                label = stringResource(I18nR.string.preference_grid_list_style),
                                selected = listView,
                                accent = TelosCyber.NeonCyan,
                                onClick = { listView = !listView },
                            ),
                            TelosHudAction(
                                id = "freeze_stats",
                                icon = BaseR.drawable.schedule_24px,
                                label = stringResource(I18nR.string.preference_freeze_dashboard),
                                accent = TelosCyber.NeonOrange,
                                onClick = { backStack.add(FreezeDashboardRoute) },
                            ),
                            TelosHudAction(
                                id = "history",
                                icon = BaseR.drawable.settings_backup_restore_24px,
                                label = stringResource(I18nR.string.apps_history_title),
                                badge = historyEntries.size.takeIf { it > 0 }?.toString(),
                                accent = TelosCyber.NeonOrange,
                                onClick = {
                                    if (onOpenHistory != null) onOpenHistory() else showLocalHistory = true
                                },
                            ),
                        ),
                    )
                    // Secondary quick pills for User/System/Bloat + multi-profile selector
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (profileTypes.size > 1) {
                            TelosTechPill(
                                text = stringResource(I18nR.string.filter_all),
                                isSelected = profileFilter < 0,
                                onClick = { setProfileFilter(-1) },
                                accentColor = TelosCyber.NeonCyan,
                            )
                            profileTypes.forEach { type ->
                                TelosTechPill(
                                    text = stringResource(
                                        when (type) {
                                            Profile.Type.Personal -> I18nR.string.apps_profile_main
                                            Profile.Type.Work -> I18nR.string.apps_profile_work
                                            Profile.Type.Private -> I18nR.string.apps_profile_private
                                            Profile.Type.Clone -> I18nR.string.apps_profile_clone
                                        }
                                    ),
                                    isSelected = profileFilter == type.ordinal,
                                    onClick = { setProfileFilter(type.ordinal) },
                                    accentColor = when (type) {
                                        Profile.Type.Personal -> TelosCyber.NeonCyan
                                        Profile.Type.Work -> TelosCyber.NeonOrange
                                        Profile.Type.Private -> TelosCyber.NeonMagenta
                                        Profile.Type.Clone -> TelosCyber.NeonGreen
                                    },
                                )
                            }
                        }
                        // Sort selector pill + dropdown
                        Box {
                            val sortLabel = stringResource(
                                when (sort) {
                                    FreezeDeskSort.Name -> I18nR.string.apps_sort_name
                                    FreezeDeskSort.Size -> I18nR.string.apps_sort_size
                                    FreezeDeskSort.Recent -> I18nR.string.apps_sort_recent
                                    FreezeDeskSort.Dormant -> I18nR.string.apps_sort_dormant
                                    FreezeDeskSort.Blocked -> I18nR.string.apps_sort_blocked
                                }
                            )
                            TelosTechPill(
                                text = "${stringResource(I18nR.string.apps_sort_title)}: $sortLabel",
                                isSelected = sort != FreezeDeskSort.Name,
                                onClick = { showSortMenu = true },
                                accentColor = TelosCyber.NeonCyan,
                            )
                            TelosDropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                            ) {
                                listOf(
                                    FreezeDeskSort.Name to I18nR.string.apps_sort_name,
                                    FreezeDeskSort.Size to I18nR.string.apps_sort_size,
                                    FreezeDeskSort.Recent to I18nR.string.apps_sort_recent,
                                    FreezeDeskSort.Dormant to I18nR.string.apps_sort_dormant,
                                    FreezeDeskSort.Blocked to I18nR.string.apps_sort_blocked,
                                ).forEach { (candidate, resId) ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(resId)) },
                                        trailingIcon = {
                                            if (sort == candidate) {
                                                Icon(painterResource(BaseR.drawable.check_circle_24px), null)
                                            }
                                        },
                                        onClick = {
                                            sortOrdinal = candidate.ordinal
                                            showSortMenu = false
                                        },
                                    )
                                }
                            }
                        }
                        if (dormantCount > 0 || filter == FreezeDeskFilter.Dormant) {
                            TelosTechPill(
                                text = "${stringResource(I18nR.string.apps_filter_dormant)} ($dormantCount)",
                                isSelected = filter == FreezeDeskFilter.Dormant,
                                onClick = {
                                    filterOrdinal = if (filter == FreezeDeskFilter.Dormant) {
                                        FreezeDeskFilter.All.ordinal
                                    } else {
                                        FreezeDeskFilter.Dormant.ordinal
                                    }
                                },
                                accentColor = TelosCyber.NeonOrange,
                            )
                        }
                        listOf(
                            FreezeDeskFilter.User to (I18nR.string.netfw_filter_user to TelosCyber.NeonGreen),
                            FreezeDeskFilter.System to (I18nR.string.netfw_filter_system to TelosCyber.NeonOrange),
                            FreezeDeskFilter.Bloat to (I18nR.string.freeze_desk_filter_bloat to TelosCyber.NeonMagenta),
                        ).forEach { (pill, meta) ->
                            TelosTechPill(
                                text = stringResource(meta.first),
                                isSelected = filter == pill,
                                onClick = {
                                    filterOrdinal = if (filter == pill) FreezeDeskFilter.All.ordinal else pill.ordinal
                                },
                                accentColor = meta.second,
                                modifier = Modifier.semantics {
                                    selected = filter == pill
                                    role = Role.Tab
                                },
                            )
                        }
                        if (profileTypes.any { it != Profile.Type.Personal } &&
                            apps.any { it.profile == Profile.Type.Personal && it.frozen }
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    scope.launch {
                                        val personalFrozen = apps.filter {
                                            it.profile == Profile.Type.Personal && it.frozen
                                        }.map { it.pkg }.toSet()
                                        val dests = apps.filter { it.profile != Profile.Type.Personal }
                                            .groupBy { it.userId }
                                        var fc = 0
                                        var oc = 0
                                        var ac = 0
                                        withContext(Dispatchers.IO) {
                                            dests.forEach { (userId, rows) ->
                                                val installed = rows.map { it.pkg }.toSet()
                                                val copied = de.mm20.launcher2.freeze.ProfilePolicyCopy.copyToUser(
                                                    freeze, firewall, directory, userId, installed, personalFrozen,
                                                )
                                                fc += copied.freeze
                                                oc += copied.appOps
                                                ac += copied.art
                                            }
                                        }
                                        outcome = context.getString(I18nR.string.apps_copy_policies_result, fc, oc, ac)
                                        revision++
                                    }
                                },
                                enabled = busyPkg == null && !batchBusy,
                                modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                            ) {
                                Text(stringResource(I18nR.string.freeze_copy_list_to_profiles))
                            }
                        }
                    }

                    outcome?.let {
                        Text(
                            it,
                            modifier = Modifier.padding(horizontal = UiSpacing.Small, vertical = 2.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (loading || batchBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    if (!loading && visible.isEmpty()) {
                        EmptyMessage(
                            stringResource(I18nR.string.hf_store_no_apps_match),
                            stringResource(I18nR.string.hf_store_change_filter),
                        )
                    }
                }
            },
        )
        } // end PullToRefreshBox

        // Fast A-Z side scrubber when sorted alphabetically with 20+ items
        if (sort == FreezeDeskSort.Name && visible.size >= 20 && selectedRows.isEmpty()) {
            val sectionIndex = remember(visible) {
                val map = LinkedHashMap<Char, Int>()
                visible.forEachIndexed { idx, row ->
                    val ch = row.label.trim().firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() } ?: '#'
                    map.putIfAbsent(ch, idx + 1)
                }
                map
            }
            if (sectionIndex.size >= 5) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 2.dp, top = 72.dp, bottom = 72.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f),
                ) {
                    Column(
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 3.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        sectionIndex.forEach { (letter, targetIdx) ->
                            Text(
                                text = letter.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable {
                                        scope.launch { gridState.animateScrollToItem(targetIdx) }
                                    }
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }

        // Floating glass multi-select batch toolbar
        AnimatedVisibility(
            visible = selectedRows.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            TelosFloatingGlassToolbar {
                val toolbarBg = MaterialTheme.colorScheme.surfaceContainerHigh
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(I18nR.string.apps_batch_selected, selectedRows.size),
                        style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    IconButton(
                        onClick = { pendingBatch = BatchOperation.Freeze },
                        enabled = !batchBusy,
                    ) {
                        Icon(
                            painterResource(BaseR.drawable.ac_unit_24px),
                            contentDescription = stringResource(I18nR.string.apps_batch_freeze),
                            tint = readableTechTextColor(toolbarBg, TelosCyber.NeonCyan),
                        )
                    }
                    IconButton(
                        onClick = { pendingBatch = BatchOperation.Unfreeze },
                        enabled = !batchBusy,
                    ) {
                        Icon(
                            painterResource(BaseR.drawable.play_arrow_24px),
                            contentDescription = stringResource(I18nR.string.apps_batch_unfreeze),
                            tint = readableTechTextColor(toolbarBg, TelosCyber.NeonGreen),
                        )
                    }
                    IconButton(
                        onClick = { pendingBatch = BatchOperation.BlockNet },
                        enabled = !batchBusy,
                    ) {
                        Icon(
                            painterResource(BaseR.drawable.wifi_off_24px),
                            contentDescription = stringResource(I18nR.string.apps_batch_block_net),
                            tint = readableTechTextColor(toolbarBg, TelosCyber.NeonMagenta),
                        )
                    }
                    IconButton(
                        onClick = { showBatchPresets = true },
                        enabled = !batchBusy,
                    ) {
                        Icon(
                            painterResource(BaseR.drawable.tune_24px),
                            contentDescription = stringResource(I18nR.string.apps_preset_title),
                            tint = readableTechTextColor(toolbarBg, TelosCyber.NeonOrange),
                        )
                    }
                    IconButton(
                        onClick = { showBatchBucket = true },
                        enabled = !batchBusy,
                    ) {
                        Icon(
                            painterResource(BaseR.drawable.battery_3_bar_24px),
                            contentDescription = stringResource(I18nR.string.apps_bucket_title),
                            tint = readableTechTextColor(toolbarBg, TelosCyber.NeonCyan),
                        )
                    }
                    IconButton(
                        onClick = { pendingBatch = BatchOperation.Optimize },
                        enabled = !batchBusy,
                    ) {
                        Icon(
                            painterResource(BaseR.drawable.speed_24px),
                            contentDescription = stringResource(I18nR.string.apps_batch_optimize),
                            tint = readableTechTextColor(toolbarBg, TelosCyber.NeonCyan),
                        )
                    }
                    IconButton(
                        onClick = { batchExportLauncher.launch("telos_apps_export.zip") },
                        enabled = !batchBusy,
                    ) {
                        Icon(
                            painterResource(BaseR.drawable.archive_24px),
                            contentDescription = stringResource(I18nR.string.apps_batch_export_apk),
                            tint = readableTechTextColor(toolbarBg, TelosCyber.NeonGreen),
                        )
                    }
                    IconButton(onClick = { selectedKeys = emptySet() }) {
                        Icon(
                            painterResource(BaseR.drawable.close_24px),
                            contentDescription = stringResource(I18nR.string.hc_cancel),
                        )
                    }
                }
            }
        }
    }

    pendingBatch?.let { op ->
        val actionLabel = stringResource(
            when (op) {
                BatchOperation.Freeze -> I18nR.string.apps_batch_freeze
                BatchOperation.Unfreeze -> I18nR.string.apps_batch_unfreeze
                BatchOperation.BlockNet -> I18nR.string.apps_batch_block_net
                BatchOperation.Optimize -> I18nR.string.apps_batch_optimize
            }
        )
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { pendingBatch = null },
            title = { TelosCyberHeading { Text(actionLabel) } },
            text = { Text("$actionLabel · ${stringResource(I18nR.string.apps_batch_selected, selectedRows.size)}") },
            confirmButton = {
                TextButton(onClick = {
                    val targets = selectedRows
                    pendingBatch = null
                    runBatchOperation(op, targets)
                }) { Text(stringResource(I18nR.string.hc_apply)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingBatch = null }) { Text(stringResource(I18nR.string.hc_cancel)) }
            },
        )
    }

    if (showBatchBucket && selectedRows.isNotEmpty()) {
        StandbyBucketPickerSheet(
            targetCount = selectedRows.size,
            onSelect = { bucket ->
                val targets = selectedRows
                showBatchBucket = false
                runBatchStandbyBucket(bucket, targets)
            },
            onDismiss = { showBatchBucket = false },
        )
    }

    if (showBatchPresets && selectedRows.isNotEmpty()) {
        AppHardeningPresetSheet(
            targetCount = selectedRows.size,
            onSelect = { preset ->
                val targets = selectedRows
                showBatchPresets = false
                runPreset(preset, targets)
            },
            customPresets = customPresets,
            onSelectCustom = { custom ->
                val targets = selectedRows
                showBatchPresets = false
                runCustomPreset(custom, targets)
            },
            onCreateCustom = {
                showBatchPresets = false
                showCreateCustomPreset = true
            },
            onDeleteCustom = { customPresetsStore.delete(it) },
            onDismiss = { showBatchPresets = false },
        )
    }

    showSinglePresetsFor?.let { target ->
        AppHardeningPresetSheet(
            targetCount = 1,
            onSelect = { preset ->
                showSinglePresetsFor = null
                runPreset(preset, listOf(target))
            },
            customPresets = customPresets,
            onSelectCustom = { custom ->
                showSinglePresetsFor = null
                runCustomPreset(custom, listOf(target))
            },
            onCreateCustom = {
                showSinglePresetsFor = null
                showCreateCustomPreset = true
            },
            onDeleteCustom = { customPresetsStore.delete(it) },
            onDismiss = { showSinglePresetsFor = null },
        )
    }

    if (showCreateCustomPreset) {
        CustomPresetEditorSheet(
            onSave = { preset ->
                customPresetsStore.save(preset)
                showCreateCustomPreset = false
                outcome = context.getString(I18nR.string.apps_custom_preset_saved)
            },
            onDismiss = { showCreateCustomPreset = false },
        )
    }

    if (showLocalHistory) {
        AppControlHistorySheet(
            entries = historyEntries,
            busyId = historyUndoBusy,
            onUndo = { action ->
                historyUndoBusy = action.id
                scope.launch {
                    try {
                        val ok = history.undo(action, freeze, firewall)
                        outcome = if (ok) context.getString(I18nR.string.apps_history_undone)
                        else context.getString(I18nR.string.hc_failed_try_again)
                        revision++
                    } finally {
                        historyUndoBusy = null
                    }
                }
            },
            onClear = { history.clear() },
            onDismiss = { showLocalHistory = false },
        )
    }

    val selectedApp =
        remember(apps, selectedPackage) { apps.firstOrNull { it.rowKey == selectedPackage } }
    selectedApp?.let { app ->
        val appRule = if (app.appId >= 0) appRules[app.appId] ?: AppRule(app.appId) else null
        TelosBottomSheet(
            onDismissRequest = { selectedPackage = null },
            containerColor = virtualAppPopup(),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp)
            ) {
                Column(Modifier.padding(UiSpacing.Content), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth()
                            .sizeIn(minHeight = UiSpacing.TouchTarget)
                            .clickable {
                                selectedPackage = null
                                onOpenDetails(app.pkg)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(app.pkg, app.label, 48)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(
                                app.label,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${app.pkg} · ${app.size}",
                                style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (app.frozen) {
                            StatusTagChip(
                                text = stringResource(I18nR.string.hf_freeze_frozen),
                                accent = TelosCyber.NeonCyan,
                                iconRes = BaseR.drawable.ac_unit_24px,
                            )
                        }
                    }

                    // Inline quick Wi-Fi & Mobile toggles right inside the sheet (NetGuard style)
                    if (appRule != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(I18nR.string.apps_control_firewall_inline),
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.weight(1f),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val editable = !appRule.blockAll && !appRule.bypassFirewall && !appRule.excludeFromVpn
                                    NetworkRuleToggle(
                                        label = I18nR.string.netfw_t_wifi,
                                        allowed = !appRule.blockWifi,
                                        enabled = editable,
                                        icon = BaseR.drawable.wifi_24px,
                                        blockedIcon = BaseR.drawable.wifi_off_24px,
                                    ) { allowed ->
                                        scope.launch {
                                            val next = appRule.copy(blockWifi = !allowed)
                                            firewall.setAppRule(next)
                                            history.recordFirewallRule(
                                                app.pkg,
                                                app.label,
                                                appRule,
                                                if (allowed) "Wi-Fi allowed" else "Wi-Fi blocked",
                                            )
                                        }
                                    }
                                    NetworkRuleToggle(
                                        label = I18nR.string.netfw_t_mobile,
                                        allowed = !appRule.blockMobile,
                                        enabled = editable,
                                        icon = BaseR.drawable.signal_cellular_alt_24px,
                                        blockedIcon = BaseR.drawable.signal_cellular_off_24px,
                                    ) { allowed ->
                                        scope.launch {
                                            val next = appRule.copy(blockMobile = !allowed)
                                            firewall.setAppRule(next)
                                            history.recordFirewallRule(
                                                app.pkg,
                                                app.label,
                                                appRule,
                                                if (allowed) "Mobile allowed" else "Mobile blocked",
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    uad[app.pkg]?.let { info ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    UadSafetyBadge(app.uadTier)
                                    Text(
                                        stringResource(I18nR.string.freeze_hub_uad_help),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    info.description,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }

                    FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { toggleQuickFreeze(app) },
                            enabled = busyPkg == null && !batchBusy,
                            modifier = Modifier.sizeIn(minWidth = UiSpacing.TouchTarget, minHeight = UiSpacing.TouchTarget),
                        ) {
                            Icon(
                                painterResource(
                                    if (app.frozen) BaseR.drawable.play_arrow_24px else BaseR.drawable.ac_unit_24px
                                ),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                stringResource(
                                    if (app.frozen) I18nR.string.freeze_hub_unfreeze
                                    else I18nR.string.freeze_widget_freeze_now
                                )
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                selectedPackage = null
                                showSinglePresetsFor = app
                            },
                            enabled = busyPkg == null && !batchBusy,
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Icon(painterResource(BaseR.drawable.tune_24px), null, Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(I18nR.string.apps_preset_title))
                        }
                        OutlinedButton(
                            onClick = {
                                selectedPackage = null
                                onOpenDetails(app.pkg)
                            },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(stringResource(I18nR.string.apps_control_quick_actions))
                        }
                        OutlinedButton(
                            onClick = {
                                selectedPackage = null
                                backStack.add(SystemAppOpsRoute(app.pkg))
                            },
                            enabled = android.os.Build.VERSION.SDK_INT >= 35,
                            modifier = Modifier.sizeIn(minWidth = UiSpacing.TouchTarget, minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(
                                if (labeledActions) {
                                    stringResource(I18nR.string.system_appopsnext_name)
                                } else {
                                    stringResource(I18nR.string.system_appopsnext_name).substringBefore('·').trim()
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                selectedPackage = null
                                backStack.add(NetworkPackageFirewallRoute(app.pkg))
                            },
                            modifier = Modifier.sizeIn(minWidth = UiSpacing.TouchTarget, minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(stringResource(I18nR.string.netfw_title))
                        }
                        profiles.filter { profile ->
                            profile.type == Profile.Type.Work && profile.userHandle.hashCode() != app.userId &&
                                apps.none { it.pkg == app.pkg && it.userId == profile.userHandle.hashCode() }
                        }.forEach { profile ->
                            OutlinedButton(
                                onClick = {
                                    busyPkg = app.pkg
                                    scope.launch {
                                        try {
                                            val ok = installExistingInWorkProfile(context, profileManager, profile, app.pkg)
                                            outcome = if (ok) context.getString(I18nR.string.work_install_success)
                                            else context.getString(I18nR.string.work_install_failed, context.getString(I18nR.string.work_install_existing_error))
                                            if (selectedPackage == app.rowKey) selectedPackage = null
                                            revision++
                                        } finally { busyPkg = null }
                                    }
                                },
                                enabled = busyPkg == null,
                                modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                            ) {
                                Text(
                                    if (profiles.count { it.type == Profile.Type.Work } == 1)
                                        stringResource(I18nR.string.work_install_action)
                                    else stringResource(I18nR.string.work_install_profile, profile.userHandle.hashCode())
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun runningPackageNames(context: android.content.Context): Set<String> {
    val am = context.getSystemService<ActivityManager>() ?: return emptySet()
    return runCatching { am.runningAppProcesses }
        .getOrNull()
        .orEmpty()
        .flatMap { process ->
            val pkgs = process.pkgList?.toList().orEmpty()
            if (pkgs.isNotEmpty()) pkgs else listOfNotNull(process.processName.substringBefore(':'))
        }
        .toSet()
}
