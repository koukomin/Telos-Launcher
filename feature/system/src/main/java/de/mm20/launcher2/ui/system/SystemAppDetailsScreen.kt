package de.mm20.launcher2.ui.system

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.data.store.security.AppInureInspector
import de.mm20.launcher2.data.store.security.InureInspectionResult
import de.mm20.launcher2.freeze.AppControlHistory
import de.mm20.launcher2.freeze.AppHardeningPreset
import de.mm20.launcher2.freeze.AppHardeningPresets
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.freeze.KeyAppOpState
import de.mm20.launcher2.freeze.UadSafetyTier
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.network.api.AppDirectory
import de.mm20.launcher2.network.api.AppRule
import de.mm20.launcher2.network.api.FirewallController
import de.mm20.launcher2.ui.common.share.ShareActions
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.component.readableTechTextColor
import de.mm20.launcher2.ui.component.tabularNumbers
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.layout.UiSpacing
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.network.firewall.NetworkPackageFirewallRoute
import de.mm20.launcher2.ui.settings.freeze.FreezePackagePolicyDialog
import de.mm20.launcher2.ui.settings.freeze.FreezeSettingsRoute
import de.mm20.launcher2.ui.settings.freeze.FreezeSettingsScreenVM
import de.mm20.launcher2.ui.store.AppIcon
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import de.mm20.launcher2.freeze.AppPowerTools
import de.mm20.launcher2.freeze.AppStandbyBucket
import de.mm20.launcher2.freeze.ComponentKind
import de.mm20.launcher2.freeze.CustomHardeningPresetsStore
import de.mm20.launcher2.freeze.InstallerProvenance
import de.mm20.launcher2.ui.network.logs.NetworkPackageLogsRoute
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data class SystemAppDetailsRoute(val packageName: String) : NavKey

private data class ComponentRow(
    val name: ComponentName,
    val state: Int,
    val manifestEnabled: Boolean,
    val kind: ComponentKind,
    val isTracker: Boolean,
    val isAutostart: Boolean,
) {
    val isCurrentlyEnabled: Boolean
        get() = when (state) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> manifestEnabled
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> false
        }
}

private data class PackageDetails(
    val label: String,
    val version: String,
    val sdk: Int,
    val size: String,
    val installed: String,
    val updated: String,
    val frozen: Boolean,
    val launch: Intent?,
    val inspection: InureInspectionResult?,
    val components: List<ComponentRow>,
    val audioModes: Map<String, String?>,
    val keyAppOps: List<KeyAppOpState>?,
    val rootAvailable: Boolean,
    val standbyBucket: AppStandbyBucket?,
    val provenance: InstallerProvenance,
    val abiLabel: String,
    val hasSplits: Boolean,
)

/**
 * Unified Per-App Control Center (inspired by App Manager, Thor, RethinkDNS, and Rikka App Ops).
 * Brings Freeze, Standby Bucket (soft freeze), Auto-Freeze policy, inline Firewall & live logs,
 * key Privacy AppOps, 1-tap Hardening Presets (built-in + custom), Split-APK export, ART
 * optimization, Inure security inspection, and structured Tracker/Autostart Component Blocker.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun SystemAppDetailsScreen(packageName: String) {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val freeze: FreezeManager = koinInject()
    val firewall: FirewallController = koinInject()
    val directory: AppDirectory = koinInject()
    val netEngine: de.mm20.launcher2.network.NetworkEngine = koinInject()
    val history: AppControlHistory = koinInject()
    val customPresetsStore: CustomHardeningPresetsStore = koinInject()
    val policy: FreezeSettingsScreenVM = viewModel()
    val descriptions: de.mm20.launcher2.freeze.BloatDescriptions = koinInject()
    val uad by descriptions.data.collectAsStateWithLifecycle()
    val appRules by firewall.appRules.collectAsStateWithLifecycle()
    val dirApps by directory.apps.collectAsStateWithLifecycle()
    val customPresets by customPresetsStore.presets.collectAsStateWithLifecycle()

    var revision by remember { mutableIntStateOf(0) }
    var details by remember(packageName) { mutableStateOf<PackageDetails?>(null) }
    var loading by remember(packageName) { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var outcome by remember { mutableStateOf<String?>(null) }
    var showPolicy by remember { mutableStateOf(false) }
    var showCreateCustomPreset by remember { mutableStateOf(false) }
    var showSecurity by rememberSaveable(packageName) { mutableStateOf(false) }
    var showComponents by rememberSaveable(packageName) { mutableStateOf(false) }
    var componentQuery by rememberSaveable(packageName) { mutableStateOf("") }
    var componentKindFilter by rememberSaveable(packageName) { mutableIntStateOf(-1) }
    var pending by remember { mutableStateOf<Pair<ComponentName, Int>?>(null) }

    val exportApkLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                val res = withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        AppPowerTools.exportAppApks(context, packageName, out)
                    }
                }
                outcome = if (res != null && res.ok) {
                    context.getString(I18nR.string.apps_export_done, res.fileCount)
                } else {
                    context.getString(I18nR.string.apps_export_failed)
                }
            } finally {
                busy = false
            }
        }
    }

    val appEntry = remember(dirApps, packageName) { dirApps.firstOrNull { packageName in it.packages } }
    val fwRule = remember(appEntry, appRules) { appEntry?.let { appRules[it.appId] ?: AppRule(it.appId) } }
    val uadInfo = uad[packageName]
    val uadTier = remember(uadInfo) { AppHardeningPresets.safetyTier(uadInfo?.recommendation) }

    LaunchedEffect(packageName) {
        policy.enterFreezeManagement()
        runCatching { directory.refresh() }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
    de.mm20.launcher2.ui.component.PrivilegedConnectionEffect { revision++ }

    LaunchedEffect(packageName, revision) {
        loading = true
        try {
            freeze.refreshBackendState()
            details = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                val info = pm.getPackageInfo(
                    packageName,
                    PackageManager.MATCH_DISABLED_COMPONENTS or
                        PackageManager.GET_ACTIVITIES or
                        PackageManager.GET_RECEIVERS or
                        PackageManager.GET_SERVICES or
                        PackageManager.GET_PROVIDERS,
                )
                val app = requireNotNull(info.applicationInfo)
                val inspection = AppInureInspector.inspectPackage(context, packageName)
                val detectedTrackers = inspection?.detectedTrackers.orEmpty()
                val autostartReceivers = AppPowerTools.findAutostartReceivers(context, packageName)
                val rawComponents = buildList {
                    info.activities.orEmpty().forEach { add(Triple(it.name, it.enabled, ComponentKind.Activity)) }
                    info.services.orEmpty().forEach { add(Triple(it.name, it.enabled, ComponentKind.Service)) }
                    info.receivers.orEmpty().forEach { add(Triple(it.name, it.enabled, ComponentKind.Receiver)) }
                    info.providers.orEmpty().forEach { add(Triple(it.name, it.enabled, ComponentKind.Provider)) }
                }
                val components = rawComponents
                    .distinctBy { it.first }
                    .sortedBy { it.first }
                    .map { (name, enabled, kind) ->
                        val component = ComponentName(packageName, name)
                        ComponentRow(
                            name = component,
                            state = pm.getComponentEnabledSetting(component),
                            manifestEnabled = enabled,
                            kind = kind,
                            isTracker = AppPowerTools.isTrackerComponent(name, detectedTrackers),
                            isAutostart = kind == ComponentKind.Receiver && name in autostartReceivers,
                        )
                    }
                val date = java.text.DateFormat.getDateTimeInstance()
                val apkSize = android.text.format.Formatter.formatFileSize(
                    context,
                    java.io.File(app.sourceDir ?: "").length(),
                )
                val isSystem = (app.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                PackageDetails(
                    label = app.loadLabel(pm).toString(),
                    version = "${info.versionName.orEmpty()} (${androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info)})",
                    sdk = app.targetSdkVersion,
                    size = apkSize,
                    installed = date.format(java.util.Date(info.firstInstallTime)),
                    updated = date.format(java.util.Date(info.lastUpdateTime)),
                    frozen = freeze.isFrozen(packageName),
                    launch = pm.getLaunchIntentForPackage(packageName),
                    inspection = inspection,
                    components = components,
                    audioModes = freeze.audioModes(packageName),
                    keyAppOps = AppHardeningPresets.readKeyAppOps(packageName),
                    rootAvailable = freeze.canEditComponents(),
                    standbyBucket = AppPowerTools.getStandbyBucket(packageName),
                    provenance = AppPowerTools.detectInstallerProvenance(context, packageName, isSystem),
                    abiLabel = AppPowerTools.detectAbiLabel(app),
                    hasSplits = !app.splitSourceDirs.isNullOrEmpty(),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            details = null
            outcome = context.getString(I18nR.string.hc_failed_try_again)
        } finally {
            loading = false
        }
    }

    fun runAction(block: suspend () -> Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val ok = withContext(Dispatchers.IO) { block() }
                outcome = context.getString(I18nR.string.freeze_hub_result, if (ok) 1 else 0, 1)
                revision++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                outcome = context.getString(I18nR.string.hc_failed_try_again)
            } finally {
                busy = false
            }
        }
    }

    fun updateFirewallRule(next: AppRule, detailLabel: String) {
        val prev = fwRule ?: return
        scope.launch {
            firewall.setAppRule(next)
            history.recordFirewallRule(packageName, details?.label ?: packageName, prev, detailLabel)
            runCatching { netEngine.closeAllConnections() }
        }
    }

    val selectedKind = ComponentKind.entries.getOrNull(componentKindFilter)
    val shownComponents = remember(details, componentQuery, selectedKind) {
        details?.components.orEmpty().filter { row ->
            (selectedKind == null || row.kind == selectedKind) &&
                row.name.className.contains(componentQuery, true)
        }
    }
    val enabledTrackersAndAutostart = remember(details) {
        details?.components.orEmpty().filter { (it.isTracker || it.isAutostart) && it.isCurrentlyEnabled }
    }

    PreferenceScreen(title = details?.label ?: packageName) {
        if (loading || busy) {
            item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        }
        outcome?.let { msg ->
            item {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }

        details?.let { data ->
            val restrictedOpsCount = data.keyAppOps?.count { it.isRestricted } ?: 0
            val fwBlocked = fwRule != null && (fwRule.blockAll || (fwRule.blockWifi && fwRule.blockMobile))
            val fwLimited = fwRule != null && !fwBlocked && !fwRule.isEmpty

            // 1. Hero Header Card (tap icon to launch/auto-thaw, long-press for Android App Info)
            item {
                val shape = RoundedCornerShape(20.dp)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .telosTechCard(
                            borderColor = if (data.frozen) TelosCyber.NeonCyan else TelosCyber.NeonGreen,
                            shape = shape,
                            alpha = 0.45f,
                            backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .combinedClickable(
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            scope.launch {
                                                if (data.frozen) {
                                                    withContext(Dispatchers.IO) { freeze.unfreeze(packageName) }
                                                    revision++
                                                }
                                                val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: data.launch
                                                if (intent != null) {
                                                    runCatching { context.startActivity(intent) }
                                                }
                                            }
                                        },
                                        onLongClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            runCatching {
                                                context.startActivity(
                                                    Intent(
                                                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                        Uri.parse("package:$packageName"),
                                                    )
                                                )
                                            }
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                AppIcon(packageName, data.label, 64)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = data.label,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${stringResource(I18nR.string.file_meta_app_version, data.version)} · ${stringResource(I18nR.string.apps_control_sdk_label, data.sdk)} · ${data.size}",
                                    style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (data.frozen) {
                                StatusTagChip(
                                    text = stringResource(I18nR.string.hf_freeze_frozen),
                                    accent = TelosCyber.NeonCyan,
                                    iconRes = BaseR.drawable.ac_unit_24px,
                                )
                            }
                            if (fwBlocked) {
                                StatusTagChip(
                                    text = stringResource(I18nR.string.apps_status_net_blocked),
                                    accent = TelosCyber.NeonMagenta,
                                    iconRes = BaseR.drawable.wifi_off_24px,
                                )
                            } else if (fwLimited) {
                                StatusTagChip(
                                    text = stringResource(I18nR.string.apps_status_net_partial),
                                    accent = TelosCyber.NeonOrange,
                                    iconRes = BaseR.drawable.rule_settings_24px,
                                )
                            }
                            if (restrictedOpsCount > 0) {
                                StatusTagChip(
                                    text = "${stringResource(I18nR.string.telos_apps_tab_appops)}: $restrictedOpsCount",
                                    accent = TelosCyber.NeonOrange,
                                    iconRes = BaseR.drawable.lock_24px,
                                )
                            }
                            StatusTagChip(
                                text = provenanceLabel(data.provenance),
                                accent = TelosCyber.NeonGreen,
                            )
                            StatusTagChip(
                                text = data.abiLabel,
                                accent = TelosCyber.NeonCyan,
                            )
                            UadSafetyBadge(uadTier)
                        }

                        if (uadInfo != null) {
                            Text(
                                text = uadInfo.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Text(
                            text = "${stringResource(I18nR.string.hf_store_installed)}: ${data.installed} · ${stringResource(I18nR.string.hf_files_prop_modified)}: ${data.updated}",
                            style = MaterialTheme.typography.labelSmall.tabularNumbers(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 2. Quick Actions Card
            item {
                PreferenceCategory(title = stringResource(I18nR.string.apps_control_quick_actions)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            enabled = !busy,
                            onClick = {
                                val targetFrozen = !data.frozen
                                runAction {
                                    val res = if (data.frozen) freeze.unfreeze(packageName) else freeze.freeze(packageName)
                                    val ok = packageName in res
                                    if (ok) history.recordFreeze(packageName, data.label, Process.myUid() / 100000, targetFrozen)
                                    ok
                                }
                            },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Icon(
                                painterResource(if (data.frozen) BaseR.drawable.play_arrow_24px else BaseR.drawable.ac_unit_24px),
                                null,
                                Modifier.size(18.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(if (data.frozen) I18nR.string.freeze_hub_unfreeze else I18nR.string.freeze_widget_freeze_now))
                        }
                        FilledTonalButton(
                            enabled = !busy,
                            onClick = { runAction { freeze.forceStop(packageName) } },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Icon(painterResource(BaseR.drawable.power_settings_new_24px), null, Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(I18nR.string.apps_control_force_stop))
                        }
                        FilledTonalButton(
                            enabled = !busy,
                            onClick = {
                                runAction {
                                    val ok = AppHardeningPresets.compileArtProfile(packageName)
                                    if (ok) history.recordArtOptimize(packageName, data.label, Process.myUid() / 100000)
                                    ok
                                }
                            },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Icon(painterResource(BaseR.drawable.speed_24px), null, Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(I18nR.string.apps_control_optimize_art))
                        }
                        OutlinedButton(
                            enabled = !busy,
                            onClick = { runAction { freeze.clearCache(packageName) } },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(stringResource(I18nR.string.apps_control_clear_cache))
                        }
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                exportApkLauncher.launch(
                                    AppPowerTools.suggestedApkFileName(data.label, packageName, data.hasSplits)
                                )
                            },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(stringResource(I18nR.string.apps_control_export_apk))
                        }
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                runAction {
                                    val ok = AppPowerTools.uninstallPackage(context, packageName)
                                    if (ok) {
                                        backStack.removeLastOrNull()
                                    }
                                    ok
                                }
                            },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(
                                text = stringResource(I18nR.string.menu_uninstall),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        OutlinedButton(
                            onClick = { showPolicy = true },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(stringResource(I18nR.string.preference_freeze_auto_category))
                        }
                        OutlinedButton(
                            enabled = data.launch != null && !data.frozen,
                            onClick = {
                                runCatching { context.startActivity(requireNotNull(data.launch)) }
                                    .onFailure { outcome = context.getString(I18nR.string.hc_failed_try_again) }
                            },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(stringResource(I18nR.string.gesture_action_launch_app))
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:$packageName"),
                                        )
                                    )
                                }.onFailure { outcome = context.getString(I18nR.string.hc_failed_try_again) }
                            },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(stringResource(I18nR.string.au_video_open_settings))
                        }
                        OutlinedButton(
                            enabled = !busy,
                            onClick = { runAction { ShareActions.shareApk(context, packageName) } },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text("APK · ${stringResource(I18nR.string.hc_share)}")
                        }
                        OutlinedButton(
                            onClick = { ShareActions.shareText(context, "https://play.google.com/store/apps/details?id=$packageName") },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(stringResource(I18nR.string.hc_share_link))
                        }
                        OutlinedButton(
                            onClick = { backStack.add(FreezeSettingsRoute) },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(stringResource(I18nR.string.preference_screen_freeze))
                        }
                    }
                }
            }

            // 2b. App Standby Bucket (Soft Freeze) Card
            item {
                PreferenceCategory(title = stringResource(I18nR.string.apps_bucket_title)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        AppStandbyBucket.entries.forEach { bucket ->
                            val isSelected = data.standbyBucket == bucket
                            val label = standbyBucketLabel(bucket)
                            FilterChip(
                                selected = isSelected,
                                enabled = !busy,
                                onClick = {
                                    val prev = data.standbyBucket
                                    busy = true
                                    scope.launch {
                                        try {
                                            val ok = AppPowerTools.setStandbyBucket(packageName, bucket)
                                            if (ok) {
                                                history.recordStandbyBucket(
                                                    packageName = packageName,
                                                    appLabel = data.label,
                                                    userId = Process.myUid() / 100000,
                                                    previousBucket = prev,
                                                    newBucket = bucket,
                                                )
                                                outcome = context.getString(I18nR.string.apps_bucket_updated, label)
                                                revision++
                                            } else {
                                                outcome = context.getString(I18nR.string.hc_failed_try_again)
                                            }
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }

            // 3. 1-Tap Cross-Subsystem Hardening Presets Card (Built-in + Custom)
            item {
                PreferenceCategory(title = stringResource(I18nR.string.apps_preset_title)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppHardeningPreset.entries.forEach { preset ->
                            TelosTechPill(
                                text = presetTitle(preset),
                                isSelected = false,
                                accentColor = presetAccent(preset),
                                onClick = {
                                    if (!busy) {
                                        runAction {
                                            AppHardeningPresets.apply(
                                                preset = preset,
                                                packageName = packageName,
                                                label = data.label,
                                                freezeManager = freeze,
                                                firewall = firewall,
                                                directory = directory,
                                                history = history,
                                            ).anyApplied
                                        }
                                    }
                                },
                            )
                        }
                        customPresets.forEach { custom ->
                            TelosTechPill(
                                text = custom.name,
                                isSelected = false,
                                accentColor = TelosCyber.NeonGreen,
                                onClick = {
                                    if (!busy) {
                                        runAction {
                                            customPresetsStore.apply(
                                                preset = custom,
                                                packageName = packageName,
                                                label = data.label,
                                                freezeManager = freeze,
                                                firewall = firewall,
                                                directory = directory,
                                                history = history,
                                            ).anyApplied
                                        }
                                    }
                                },
                            )
                        }
                        OutlinedButton(
                            onClick = { showCreateCustomPreset = true },
                            modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(stringResource(I18nR.string.apps_custom_preset_create))
                        }
                    }
                }
            }

            // 4. Inline Network & Firewall Card
            item {
                PreferenceCategory(title = stringResource(I18nR.string.apps_control_firewall_inline)) {
                    if (fwRule != null) {
                        val editable = !fwRule.blockAll && !fwRule.bypassFirewall && !fwRule.excludeFromVpn
                        SwitchPreference(
                            title = stringResource(I18nR.string.netfw_blocked),
                            value = fwRule.blockAll,
                            onValueChanged = { updateFirewallRule(fwRule.copy(blockAll = it), if (it) "Block all" else "Allow") },
                        )
                        SwitchPreference(
                            title = stringResource(I18nR.string.netfw_t_wifi),
                            value = !fwRule.blockWifi,
                            enabled = editable,
                            icon = BaseR.drawable.wifi_24px,
                            onValueChanged = { updateFirewallRule(fwRule.copy(blockWifi = !it), if (it) "Wi-Fi allowed" else "Wi-Fi blocked") },
                        )
                        SwitchPreference(
                            title = stringResource(I18nR.string.netfw_t_mobile),
                            value = !fwRule.blockMobile,
                            enabled = editable,
                            icon = BaseR.drawable.signal_cellular_alt_24px,
                            onValueChanged = { updateFirewallRule(fwRule.copy(blockMobile = !it), if (it) "Mobile allowed" else "Mobile blocked") },
                        )
                        SwitchPreference(
                            title = stringResource(I18nR.string.netfw_block_background),
                            value = fwRule.blockBackground,
                            enabled = editable,
                            icon = BaseR.drawable.pause_24px,
                            onValueChanged = { updateFirewallRule(fwRule.copy(blockBackground = it), if (it) "BG blocked" else "BG allowed") },
                        )
                        SwitchPreference(
                            title = stringResource(I18nR.string.netfw_block_screen_off),
                            value = fwRule.blockScreenOff,
                            enabled = editable,
                            icon = BaseR.drawable.schedule_24px,
                            onValueChanged = { updateFirewallRule(fwRule.copy(blockScreenOff = it), if (it) "Screen-off blocked" else "Screen-off allowed") },
                        )
                    }
                    if (appEntry != null) {
                        Preference(
                            title = stringResource(I18nR.string.apps_control_live_logs),
                            summary = stringResource(I18nR.string.net_hub_logs),
                            icon = BaseR.drawable.manage_search_24px,
                            onClick = { backStack.add(NetworkPackageLogsRoute(appEntry.appId)) },
                        )
                    }
                    Preference(
                        title = stringResource(I18nR.string.netfw_title),
                        summary = stringResource(I18nR.string.netfw_custom_rules_summary),
                        icon = BaseR.drawable.rule_settings_24px,
                        onClick = { backStack.add(NetworkPackageFirewallRoute(packageName)) },
                    )
                }
            }

            // 5. Inline Key Privacy AppOps Card
            item {
                PreferenceCategory(title = stringResource(I18nR.string.apps_control_appops_inline)) {
                    val ops = data.keyAppOps
                    if (ops != null) {
                        ops.forEach { opState ->
                            val allowed = !opState.isRestricted
                            SwitchPreference(
                                title = opState.op.replace('_', ' ').lowercase(java.util.Locale.ROOT)
                                    .replaceFirstChar { it.uppercase() },
                                summary = opState.mode,
                                value = allowed,
                                enabled = !busy,
                                onValueChanged = { allow ->
                                    val nextMode = if (allow) "allow" else "ignore"
                                    runAction {
                                        val ok = AppHardeningPresets.setAppOp(packageName, opState.op, nextMode)
                                        if (ok) {
                                            history.recordAppOp(
                                                packageName = packageName,
                                                appLabel = data.label,
                                                userId = Process.myUid() / 100000,
                                                opName = opState.op,
                                                previousMode = opState.mode,
                                                newMode = nextMode,
                                            )
                                        }
                                        ok
                                    }
                                },
                            )
                        }
                    } else {
                        Preference(
                            title = stringResource(I18nR.string.hf_freeze_disconnected),
                            icon = BaseR.drawable.lock_24px,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppOpsNextButton(packageName)
                    }
                }
            }

            // 6. Audio Focus / Playback Modes Card
            item {
                PreferenceCategory(title = stringResource(I18nR.string.system_audio_title)) {
                    for (op in listOf("TAKE_AUDIO_FOCUS", "PLAY_AUDIO")) {
                        val mode = data.audioModes[op]
                        ListPreference(
                            title = stringResource(if (op == "TAKE_AUDIO_FOCUS") I18nR.string.system_audio_title else I18nR.string.system_audio_playback),
                            summary = stringResource(I18nR.string.system_audio_help),
                            value = mode,
                            enabled = !busy && mode != null,
                            items = listOf(
                                stringResource(I18nR.string.icon_picker_default_icon) to "default",
                                stringResource(I18nR.string.preference_category_enabled_plugins) to "allow",
                                stringResource(I18nR.string.preference_value_disabled) to "ignore",
                            ) + if (mode != null && mode !in listOf("default", "allow", "ignore")) listOf(mode to mode) else emptyList(),
                            onValueChanged = { value ->
                                if (value != null && value != mode) {
                                    runAction { freeze.setAudioMode(packageName, op, value) }
                                }
                            },
                        )
                    }
                }
            }

            // 7. Collapsible Certificates, Trackers & Permissions Card (Inure)
            data.inspection?.let { inspector ->
                item {
                    PreferenceCategory(title = stringResource(I18nR.string.apps_control_inure_security)) {
                        val trackerCount = inspector.detectedTrackers.size
                        val dangerousCount = inspector.dangerousPermissions.size
                        Preference(
                            title = stringResource(I18nR.string.dl_t_tab_trackers),
                            summary = "${stringResource(I18nR.string.dl_t_tab_trackers)}: $trackerCount · ${stringResource(I18nR.string.hf_appinfo_permissions)}: $dangerousCount",
                            icon = BaseR.drawable.info_24px,
                            onClick = { showSecurity = !showSecurity },
                        )
                        if (showSecurity) {
                            Column(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                inspector.certIssuer?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                }
                                Text("SHA-256: ${inspector.sha256Fingerprint}", style = MaterialTheme.typography.labelSmall)
                                Text("SHA-1: ${inspector.sha1Fingerprint}", style = MaterialTheme.typography.labelSmall)
                                Text(
                                    inspector.detectedTrackers.joinToString("\n").ifBlank { stringResource(I18nR.string.freeze_hub_unknown) },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (trackerCount > 0) {
                                        readableTechTextColor(MaterialTheme.colorScheme.surfaceContainerLow, TelosCyber.NeonOrange)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                }
                if (showSecurity) {
                    items(inspector.dangerousPermissions + inspector.normalPermissions, key = { "permission:$it" }) { permission ->
                        val isDangerous = permission in inspector.dangerousPermissions
                        Text(
                            text = if (isDangerous) "⚠ $permission" else permission,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isDangerous) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            // 8. Structured Collapsible Component Blocker Card
            item {
                PreferenceCategory(title = stringResource(I18nR.string.store_component_blocker)) {
                    Preference(
                        title = stringResource(I18nR.string.store_component_blocker),
                        summary = "${data.components.size} · ${stringResource(I18nR.string.store_component_blocker_root_required)}",
                        icon = BaseR.drawable.tune_24px,
                        onClick = { showComponents = !showComponents },
                    )
                    if (enabledTrackersAndAutostart.isNotEmpty() && data.rootAvailable) {
                        Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                            FilledTonalButton(
                                enabled = !busy,
                                onClick = {
                                    val targets = enabledTrackersAndAutostart
                                    busy = true
                                    scope.launch {
                                        var disabledCount = 0
                                        try {
                                            withContext(Dispatchers.IO) {
                                                val uid = Process.myUid() / 100000
                                                for (comp in targets) {
                                                    val ok = freeze.setComponentState(
                                                        comp.name,
                                                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                                                    )
                                                    if (ok) {
                                                        disabledCount++
                                                        history.recordComponentToggle(
                                                            packageName = packageName,
                                                            appLabel = data.label,
                                                            userId = uid,
                                                            componentFlatName = comp.name.flattenToShortString(),
                                                            previouslyEnabled = true,
                                                        )
                                                    }
                                                }
                                            }
                                            outcome = context.getString(I18nR.string.apps_components_disabled_count, disabledCount)
                                            revision++
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().sizeIn(minHeight = UiSpacing.TouchTarget),
                            ) {
                                Text(stringResource(I18nR.string.apps_components_disable_trackers, enabledTrackersAndAutostart.size))
                            }
                        }
                    }
                    if (showComponents) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = componentKindFilter < 0,
                                onClick = { componentKindFilter = -1 },
                                label = { Text("${stringResource(I18nR.string.apps_components_all)} (${data.components.size})") },
                            )
                            listOf(
                                ComponentKind.Activity to I18nR.string.apps_components_activities,
                                ComponentKind.Service to I18nR.string.apps_components_services,
                                ComponentKind.Receiver to I18nR.string.apps_components_receivers,
                                ComponentKind.Provider to I18nR.string.apps_components_providers,
                            ).forEach { (kind, labelRes) ->
                                val count = data.components.count { it.kind == kind }
                                if (count > 0) {
                                    FilterChip(
                                        selected = componentKindFilter == kind.ordinal,
                                        onClick = { componentKindFilter = kind.ordinal },
                                        label = { Text("${stringResource(labelRes)} ($count)") },
                                    )
                                }
                            }
                        }
                        Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                            de.mm20.launcher2.ui.component.TelosSearchBar(
                                componentQuery,
                                { componentQuery = it },
                                stringResource(I18nR.string.hc_search),
                            )
                        }
                    }
                }
            }
            if (showComponents) {
                items(shownComponents, key = { it.name.flattenToString() }) { component ->
                    val enabled = component.isCurrentlyEnabled
                    Column {
                        SwitchPreference(
                            title = component.name.className,
                            value = enabled,
                            enabled = !busy && data.rootAvailable,
                            onValueChanged = { value ->
                                pending = component.name to if (value) {
                                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                                } else {
                                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                                }
                            },
                        )
                        if (component.isTracker || component.isAutostart || component.state != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
                            FlowRow(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (component.isTracker) {
                                    StatusTagChip(
                                        text = stringResource(I18nR.string.apps_components_tracker_tag),
                                        accent = TelosCyber.NeonOrange,
                                    )
                                }
                                if (component.isAutostart) {
                                    StatusTagChip(
                                        text = stringResource(I18nR.string.apps_components_autostart_tag),
                                        accent = TelosCyber.NeonMagenta,
                                    )
                                }
                                if (component.state != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
                                    TextButton(
                                        enabled = !busy && data.rootAvailable,
                                        onClick = { pending = component.name to PackageManager.COMPONENT_ENABLED_STATE_DEFAULT },
                                    ) {
                                        Text(stringResource(I18nR.string.icon_picker_default_icon))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPolicy) {
        FreezePackagePolicyDialog(packageName, details?.label ?: packageName, Process.myUserHandle(), policy) {
            showPolicy = false
        }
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
    pending?.let { change ->
        val priorEnabled = details?.components?.firstOrNull { it.name == change.first }?.isCurrentlyEnabled ?: true
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { pending = null },
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.store_component_blocker)) } },
            text = { Text(change.first.flattenToString()) },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    runAction {
                        val ok = freeze.setComponentState(change.first, change.second)
                        if (ok) {
                            history.recordComponentToggle(
                                packageName = packageName,
                                appLabel = details?.label ?: packageName,
                                userId = Process.myUid() / 100000,
                                componentFlatName = change.first.flattenToShortString(),
                                previouslyEnabled = priorEnabled,
                            )
                        }
                        ok
                    }
                }) { Text(stringResource(I18nR.string.hc_apply)) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}
