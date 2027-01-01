package de.mm20.launcher2.ui.settings.security

import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.appmanagement.clipboard.ClipboardScrubMode
import de.mm20.launcher2.appmanagement.clipboard.TelosClipboardShield
import de.mm20.launcher2.appmanagement.hardware.TelosContextHardwareEngine
import de.mm20.launcher2.appmanagement.shizuku.TelosShizukuManager
import de.mm20.launcher2.appmanagement.stealth.TelosDevOptsCloak
import de.mm20.launcher2.appmanagement.stealth.TelosStealthBlacklist
import de.mm20.launcher2.ui.component.SearchEmptyState
import de.mm20.launcher2.ui.component.TelosInstalledAppIcon
import de.mm20.launcher2.ui.component.TelosSearchBar
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.layout.UiSpacing
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object TelosSecurityHubRoute : NavKey

@Composable
fun TelosSecurityHubScreen() {
    de.mm20.launcher2.ui.component.scaffold.TelosAppScaffold(
        title = stringResource(I18nR.string.security_hub_title),
    ) { innerPadding ->
        TelosSecurityHubBody(Modifier.fillMaxSize().padding(innerPadding))
    }
}

/** A privileged action waiting for explicit confirmation; [action] reports success when known. */
private class PendingHubAction(
    val title: String,
    val message: String,
    val resultLabel: String,
    val action: suspend () -> Boolean,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TelosSecurityHubBody(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val engine by TelosShizukuManager.status.collectAsStateWithLifecycle()
    val cloak by TelosDevOptsCloak.status.collectAsStateWithLifecycle()
    val vault by TelosClipboardShield.vaultEntry.collectAsStateWithLifecycle()
    val shizukuClients by TelosShizukuManager.clients.collectAsStateWithLifecycle()
    val stealthRows by TelosStealthBlacklist.rows.collectAsStateWithLifecycle()
    val newlyDetected by TelosStealthBlacklist.newlyDetected.collectAsStateWithLifecycle()
    val clipMode by TelosClipboardShield.mode.collectAsStateWithLifecycle()
    val clipAutoClear by TelosClipboardShield.autoClear.collectAsStateWithLifecycle()
    val clipAutoRestore by TelosClipboardShield.autoRestore.collectAsStateWithLifecycle()
    val clipAppOps by TelosClipboardShield.appOpsLockdown.collectAsStateWithLifecycle()
    val clipBlocked by TelosClipboardShield.blockedPackages.collectAsStateWithLifecycle()
    val hwMaster by TelosContextHardwareEngine.master.collectAsStateWithLifecycle()
    val hwForceMic by TelosContextHardwareEngine.forceMicOnCalls.collectAsStateWithLifecycle()
    val hwRows by TelosContextHardwareEngine.rows.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabHistory = rememberVirtualTabHistory(tab) { tab = it }
    var shizukuQuery by rememberSaveable { mutableStateOf("") }
    var cloakQuery by rememberSaveable { mutableStateOf("") }
    var clipQuery by rememberSaveable { mutableStateOf("") }
    var hwQuery by rememberSaveable { mutableStateOf("") }
    var loading by rememberSaveable { mutableStateOf(true) }
    var pending by remember { mutableStateOf<PendingHubAction?>(null) }

    // One scroll state per tab so switching tabs does not lose the reading position.
    val shizukuListState = rememberLazyListState()
    val cloakListState = rememberLazyListState()
    val clipListState = rememberLazyListState()
    val hwListState = rememberLazyListState()
    val listState = when (tab) {
        0 -> shizukuListState
        1 -> cloakListState
        2 -> clipListState
        else -> hwListState
    }

    val shizukuVisible = remember(shizukuClients, shizukuQuery) {
        val t = shizukuQuery.trim()
        if (t.isEmpty()) shizukuClients
        else shizukuClients.filter { it.label.contains(t, true) || it.packageName.contains(t, true) }
    }
    val cloakVisible = remember(stealthRows, cloakQuery) {
        val t = cloakQuery.trim()
        if (t.isEmpty()) stealthRows.filter { it.protected || it.seeded || it.heuristic }
        else stealthRows.filter { it.label.contains(t, true) || it.packageName.contains(t, true) }
    }
    val clipVisible = remember(stealthRows, clipQuery) {
        val t = clipQuery.trim()
        if (t.isEmpty()) stealthRows
        else stealthRows.filter { it.label.contains(t, true) || it.packageName.contains(t, true) }
    }
    val hwVisible = remember(hwRows, hwQuery) {
        val t = hwQuery.trim()
        if (t.isEmpty()) hwRows
        else hwRows.filter { it.label.contains(t, true) || it.packageName.contains(t, true) }
    }

    fun showSnack(message: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
    }

    fun report(label: String, ok: Boolean) {
        showSnack(
            context.getString(
                if (ok) I18nR.string.sysui_c_action_done else I18nR.string.sysui_c_action_failed,
                label,
            ),
        )
    }

    val refreshAll: suspend () -> Unit = {
        loading = true
        try {
            TelosShizukuManager.refreshStatus(context)
            TelosDevOptsCloak.refreshStatus(context)
            TelosStealthBlacklist.refresh(context)
            TelosShizukuManager.scanClientApps(context)
            TelosContextHardwareEngine.start(context)
            TelosContextHardwareEngine.refreshRows(context)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            showSnack(
                context.getString(
                    I18nR.string.sysui_c_action_failed,
                    context.getString(I18nR.string.sysui_c_retry),
                ),
            )
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) { refreshAll() }

    // Returning from system settings / the Shizuku app should not show stale state.
    var resumedOnce by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (resumedOnce) scope.launch { refreshAll() } else resumedOnce = true
    }

    pending?.let { action ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(action.title) },
            text = { Text(action.message) },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    scope.launch {
                        val ok = runCatching { action.action() }.getOrDefault(false)
                        report(action.resultLabel, ok)
                    }
                }) { Text(stringResource(I18nR.string.sysui_c_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) {
                    Text(stringResource(I18nR.string.sysui_c_cancel))
                }
            },
        )
    }

    Box(modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            item(key = "hub-status-card") {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(UiSpacing.Content),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                ) {
                    Column(Modifier.padding(UiSpacing.Content), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(I18nR.string.security_hub_title), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(
                                I18nR.string.security_hub_engine_status,
                                if (engine.binderAlive) stringResource(I18nR.string.security_hub_active) else stringResource(I18nR.string.security_hub_inactive),
                                engine.uid.takeIf { it >= 0 } ?: 0,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            stringResource(I18nR.string.security_hub_cloak_status),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            stringResource(I18nR.string.security_hub_selinux, engine.seLinuxContext.ifBlank { "—" }),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (engine.externalInstalled) {
                            SwitchPreference(
                                title = stringResource(I18nR.string.security_hub_freeze_shizuku),
                                summary = stringResource(I18nR.string.security_hub_freeze_shizuku_summary),
                                value = !engine.externalEnabled,
                                onValueChanged = { hide ->
                                    pending = PendingHubAction(
                                        title = context.getString(
                                            if (hide) I18nR.string.sysui_c_confirm_freeze_shizuku_title
                                            else I18nR.string.sysui_c_confirm_unfreeze_shizuku_title,
                                        ),
                                        message = context.getString(
                                            if (hide) I18nR.string.sysui_c_confirm_freeze_shizuku_message
                                            else I18nR.string.sysui_c_confirm_unfreeze_shizuku_message,
                                        ),
                                        resultLabel = context.getString(I18nR.string.security_hub_freeze_shizuku),
                                    ) {
                                        if (hide) TelosShizukuManager.freezeExternalShizuku(context)
                                        else TelosShizukuManager.setExternalShizukuEnabled(context, true)
                                    }
                                },
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small)) {
                            OutlinedButton(
                                enabled = engine.binderAlive,
                                onClick = {
                                    pending = PendingHubAction(
                                        title = context.getString(I18nR.string.sysui_c_confirm_grant_self_title),
                                        message = context.getString(I18nR.string.sysui_c_confirm_grant_self_message),
                                        resultLabel = context.getString(I18nR.string.security_hub_grant_self),
                                    ) {
                                        TelosShizukuManager.grantPrivilegedPerms(context, context.packageName, true)
                                    }
                                },
                            ) {
                                Text(stringResource(I18nR.string.security_hub_grant_self))
                            }
                            if (vault != null) {
                                FilledTonalButton(onClick = {
                                    val ok = runCatching { TelosClipboardShield.restoreVault(context) }.isSuccess
                                    showSnack(
                                        if (ok) context.getString(I18nR.string.sysui_c_clipboard_restored)
                                        else context.getString(
                                            I18nR.string.sysui_c_action_failed,
                                            context.getString(I18nR.string.security_hub_restore_clip),
                                        ),
                                    )
                                }) {
                                    Text(stringResource(I18nR.string.security_hub_restore_clip))
                                }
                            }
                        }
                    }
                }
            }

            stickyHeader(key = "hub-tabs") {
                PrimaryScrollableTabRow(
                    selectedTabIndex = tab,
                    edgePadding = 8.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Tab(selected = tab == 0, onClick = { tabHistory.select(0) }, text = { Text(stringResource(I18nR.string.security_hub_tab_shizuku)) })
                    Tab(selected = tab == 1, onClick = { tabHistory.select(1) }, text = { Text(stringResource(I18nR.string.security_hub_tab_cloak)) })
                    Tab(selected = tab == 2, onClick = { tabHistory.select(2) }, text = { Text(stringResource(I18nR.string.security_hub_tab_clipboard)) })
                    Tab(selected = tab == 3, onClick = { tabHistory.select(3) }, text = { Text(stringResource(I18nR.string.hardware_tab)) })
                }
            }

            when (tab) {
                0 -> {
                    item(key = "shizuku-search") {
                        Column(Modifier.fillMaxWidth()) {
                            TelosSearchBar(
                                value = shizukuQuery,
                                onValueChange = { shizukuQuery = it },
                                placeholder = stringResource(I18nR.string.security_hub_search_clients),
                            )
                            if (!engine.binderAlive) {
                                HubHint(stringResource(I18nR.string.sysui_c_engine_inactive_hint))
                            }
                        }
                    }
                    when {
                        loading && shizukuVisible.isEmpty() -> item(key = "shizuku-loading") { HubLoading() }
                        shizukuVisible.isEmpty() && shizukuQuery.isNotBlank() -> item(key = "shizuku-search-empty") {
                            SearchEmptyState(shizukuQuery.trim(), onClear = { shizukuQuery = "" })
                        }
                        shizukuVisible.isEmpty() -> item(key = "shizuku-empty") {
                            HubEmpty(stringResource(I18nR.string.sysui_c_empty_shizuku)) {
                                scope.launch { refreshAll() }
                            }
                        }
                        else -> items(shizukuVisible.size, key = { "shizuku_${shizukuVisible[it].packageName}" }) { idx ->
                            val row = shizukuVisible[idx]
                            Column(Modifier.fillMaxWidth()) {
                                HubToggleRow(
                                    packageName = row.packageName,
                                    label = row.label,
                                    subtitle = stringResource(
                                        I18nR.string.security_hub_client_meta,
                                        row.packageName,
                                        if (row.granted) stringResource(I18nR.string.security_hub_allow)
                                        else stringResource(I18nR.string.security_hub_deny),
                                    ),
                                    checked = row.granted,
                                    enabled = engine.binderAlive,
                                ) { on ->
                                    pending = PendingHubAction(
                                        title = context.getString(
                                            if (on) I18nR.string.sysui_c_confirm_grant_access_title
                                            else I18nR.string.sysui_c_confirm_revoke_access_title,
                                            row.label,
                                        ),
                                        message = context.getString(
                                            if (on) I18nR.string.sysui_c_confirm_grant_access_message
                                            else I18nR.string.sysui_c_confirm_revoke_access_message,
                                        ),
                                        resultLabel = row.label,
                                    ) {
                                        TelosShizukuManager.setClientAccess(context, row.packageName, on)
                                    }
                                }
                                Row(
                                    Modifier
                                        .padding(start = 68.dp, bottom = UiSpacing.Small)
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small),
                                ) {
                                    TextButton(onClick = {
                                        val launch = context.packageManager.getLaunchIntentForPackage(row.packageName)
                                        val ok = launch != null && runCatching {
                                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            context.startActivity(launch)
                                        }.isSuccess
                                        if (!ok) {
                                            showSnack(context.getString(I18nR.string.sysui_c_launch_failed, row.label))
                                        }
                                    }) { Text(stringResource(I18nR.string.menu_launch)) }
                                    TextButton(
                                        enabled = engine.binderAlive,
                                        onClick = {
                                            pending = PendingHubAction(
                                                title = context.getString(I18nR.string.sysui_c_confirm_force_stop_title, row.label),
                                                message = context.getString(I18nR.string.sysui_c_confirm_force_stop_message),
                                                resultLabel = context.getString(I18nR.string.security_hub_force_stop),
                                            ) { TelosShizukuManager.forceStop(row.packageName) }
                                        },
                                    ) { Text(stringResource(I18nR.string.security_hub_force_stop)) }
                                    TextButton(
                                        enabled = engine.binderAlive,
                                        onClick = {
                                            pending = PendingHubAction(
                                                title = context.getString(I18nR.string.sysui_c_confirm_grant_privs_title, row.label),
                                                message = context.getString(I18nR.string.sysui_c_confirm_grant_privs_message),
                                                resultLabel = context.getString(I18nR.string.security_hub_grant_privs),
                                            ) {
                                                TelosShizukuManager.grantPrivilegedPerms(context, row.packageName, true)
                                            }
                                        },
                                    ) { Text(stringResource(I18nR.string.security_hub_grant_privs)) }
                                    TextButton(
                                        enabled = engine.binderAlive,
                                        onClick = {
                                            pending = PendingHubAction(
                                                title = context.getString(I18nR.string.sysui_c_confirm_revoke_privs_title, row.label),
                                                message = context.getString(I18nR.string.sysui_c_confirm_revoke_privs_message),
                                                resultLabel = context.getString(I18nR.string.security_hub_revoke_privs),
                                            ) {
                                                TelosShizukuManager.grantPrivilegedPerms(context, row.packageName, false)
                                            }
                                        },
                                    ) { Text(stringResource(I18nR.string.security_hub_revoke_privs)) }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    item(key = "cloak-controls") {
                        Column(Modifier.fillMaxWidth()) {
                            SwitchPreference(
                                title = stringResource(I18nR.string.stealth_cloak_permanent),
                                summary = stringResource(I18nR.string.stealth_cloak_permanent_summary),
                                icon = BaseR.drawable.lock_24px,
                                value = cloak.permanent,
                                onValueChanged = { TelosDevOptsCloak.setPermanent(context, it) },
                            )
                            SwitchPreference(
                                title = stringResource(I18nR.string.stealth_cloak_hide_shizuku_auto),
                                summary = stringResource(I18nR.string.stealth_cloak_hide_shizuku_auto_summary),
                                value = cloak.hideShizuku,
                                onValueChanged = { TelosDevOptsCloak.setHideShizukuOnCloak(context, it) },
                            )
                            if (newlyDetected.isNotEmpty()) {
                                Text(
                                    stringResource(I18nR.string.stealth_cloak_new_detected, newlyDetected.size),
                                    modifier = Modifier.padding(horizontal = UiSpacing.Content, vertical = UiSpacing.Small),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            TelosSearchBar(
                                value = cloakQuery,
                                onValueChange = { cloakQuery = it },
                                placeholder = stringResource(I18nR.string.stealth_cloak_search),
                            )
                        }
                    }
                    when {
                        loading && cloakVisible.isEmpty() -> item(key = "cloak-loading") { HubLoading() }
                        cloakVisible.isEmpty() && cloakQuery.isNotBlank() -> item(key = "cloak-search-empty") {
                            SearchEmptyState(cloakQuery.trim(), onClear = { cloakQuery = "" })
                        }
                        cloakVisible.isEmpty() -> item(key = "cloak-empty") {
                            HubEmpty(stringResource(I18nR.string.sysui_c_empty_cloak)) {
                                scope.launch { refreshAll() }
                            }
                        }
                        else -> items(cloakVisible.size, key = { "cloak_${cloakVisible[it].packageName}" }) { idx ->
                            val row = cloakVisible[idx]
                            HubToggleRow(
                                packageName = row.packageName,
                                label = row.label,
                                subtitle = row.packageName,
                                checked = row.protected,
                            ) { on ->
                                val ok = runCatching {
                                    TelosStealthBlacklist.setProtected(context, row.packageName, on)
                                }.isSuccess
                                if (!ok) report(row.label, false)
                            }
                        }
                    }
                }
                2 -> {
                    item(key = "clip-controls") {
                        val clipEnabled = clipMode != ClipboardScrubMode.Off
                        Column(Modifier.fillMaxWidth()) {
                            de.mm20.launcher2.ui.appmanagement.LinkRouterPreferences()
                            ListPreference(
                                title = stringResource(I18nR.string.security_hub_scrub_mode),
                                items = listOf(
                                    stringResource(I18nR.string.security_hub_scrub_off) to ClipboardScrubMode.Off,
                                    stringResource(I18nR.string.security_hub_scrub_smart) to ClipboardScrubMode.Smart,
                                    stringResource(I18nR.string.security_hub_scrub_strict) to ClipboardScrubMode.Strict,
                                ),
                                value = clipMode,
                                onValueChanged = { TelosClipboardShield.setMode(context, it) },
                            )
                            if (!clipEnabled) {
                                HubHint(stringResource(I18nR.string.sysui_c_clip_mode_off_hint))
                            }
                            SwitchPreference(
                                title = stringResource(I18nR.string.security_hub_auto_clear),
                                summary = stringResource(I18nR.string.security_hub_auto_clear_summary),
                                value = clipAutoClear,
                                enabled = clipEnabled,
                                onValueChanged = { TelosClipboardShield.setAutoClear(context, it) },
                            )
                            SwitchPreference(
                                title = stringResource(I18nR.string.security_hub_auto_restore),
                                summary = stringResource(I18nR.string.security_hub_auto_restore_summary),
                                value = clipAutoRestore,
                                enabled = clipEnabled,
                                onValueChanged = { TelosClipboardShield.setAutoRestore(context, it) },
                            )
                            SwitchPreference(
                                title = stringResource(I18nR.string.security_hub_appops),
                                summary = stringResource(I18nR.string.security_hub_appops_summary),
                                value = clipAppOps,
                                enabled = clipEnabled,
                                onValueChanged = { TelosClipboardShield.setAppOpsLockdown(context, it) },
                            )
                            TelosSearchBar(
                                value = clipQuery,
                                onValueChange = { clipQuery = it },
                                placeholder = stringResource(I18nR.string.security_hub_search_blocked),
                            )
                        }
                    }
                    when {
                        loading && clipVisible.isEmpty() -> item(key = "clip-loading") { HubLoading() }
                        clipVisible.isEmpty() && clipQuery.isNotBlank() -> item(key = "clip-search-empty") {
                            SearchEmptyState(clipQuery.trim(), onClear = { clipQuery = "" })
                        }
                        clipVisible.isEmpty() -> item(key = "clip-empty") {
                            HubEmpty(stringResource(I18nR.string.sysui_c_empty_clipboard)) {
                                scope.launch { refreshAll() }
                            }
                        }
                        else -> items(clipVisible.size, key = { "clip_${clipVisible[it].packageName}" }) { idx ->
                            val row = clipVisible[idx]
                            HubToggleRow(
                                packageName = row.packageName,
                                label = row.label,
                                subtitle = stringResource(I18nR.string.security_hub_read_clipboard_rule),
                                checked = row.packageName in clipBlocked,
                                enabled = clipMode != ClipboardScrubMode.Off,
                            ) { on ->
                                val ok = runCatching {
                                    TelosClipboardShield.setBlocked(context, row.packageName, on)
                                }.isSuccess
                                if (!ok) report(row.label, false)
                            }
                        }
                    }
                }
                else -> {
                    item(key = "hw-controls") {
                        Column(Modifier.fillMaxWidth()) {
                            SwitchPreference(
                                title = stringResource(I18nR.string.hardware_master),
                                summary = stringResource(I18nR.string.hardware_master_summary),
                                value = hwMaster,
                                onValueChanged = { TelosContextHardwareEngine.setMaster(context, it) },
                            )
                            SwitchPreference(
                                title = stringResource(I18nR.string.hardware_force_mic),
                                summary = stringResource(I18nR.string.hardware_force_mic_summary),
                                value = hwForceMic,
                                enabled = hwMaster,
                                onValueChanged = { TelosContextHardwareEngine.setForceMicOnCalls(context, it) },
                            )
                            if (!hwMaster) {
                                HubHint(stringResource(I18nR.string.sysui_c_hw_master_off_hint))
                            }
                            TelosSearchBar(
                                value = hwQuery,
                                onValueChange = { hwQuery = it },
                                placeholder = stringResource(I18nR.string.hardware_search),
                            )
                        }
                    }
                    when {
                        loading && hwVisible.isEmpty() -> item(key = "hw-loading") { HubLoading() }
                        hwVisible.isEmpty() && hwQuery.isNotBlank() -> item(key = "hw-search-empty") {
                            SearchEmptyState(hwQuery.trim(), onClear = { hwQuery = "" })
                        }
                        hwVisible.isEmpty() -> item(key = "hw-empty") {
                            HubEmpty(stringResource(I18nR.string.sysui_c_empty_hardware)) {
                                scope.launch { refreshAll() }
                            }
                        }
                        else -> items(hwVisible.size, key = { "hw_${hwVisible[it].packageName}" }) { idx ->
                            val row = hwVisible[idx]
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = UiSpacing.Content, vertical = UiSpacing.Small),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TelosInstalledAppIcon(packageName = row.packageName)
                                    Column(Modifier.weight(1f).padding(horizontal = UiSpacing.Medium)) {
                                        Text(row.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                                        Text(row.packageName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(UiSpacing.Small),
                                ) {
                                    HubCheckOption(
                                        label = stringResource(I18nR.string.hardware_cam),
                                        appLabel = row.label,
                                        checked = row.profile.camera,
                                        enabled = hwMaster,
                                    ) {
                                        TelosContextHardwareEngine.setProfile(
                                            context, row.packageName, row.profile.copy(camera = it),
                                        )
                                        scope.launch { TelosContextHardwareEngine.refreshRows(context) }
                                    }
                                    HubCheckOption(
                                        label = stringResource(I18nR.string.hardware_mic),
                                        appLabel = row.label,
                                        checked = row.profile.microphone,
                                        enabled = hwMaster,
                                    ) {
                                        TelosContextHardwareEngine.setProfile(
                                            context, row.packageName, row.profile.copy(microphone = it),
                                        )
                                        scope.launch { TelosContextHardwareEngine.refreshRows(context) }
                                    }
                                    HubCheckOption(
                                        label = stringResource(I18nR.string.hardware_gps),
                                        appLabel = row.label,
                                        checked = row.profile.location,
                                        enabled = hwMaster,
                                    ) {
                                        TelosContextHardwareEngine.setProfile(
                                            context, row.packageName, row.profile.copy(location = it),
                                        )
                                        scope.launch { TelosContextHardwareEngine.refreshRows(context) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(UiSpacing.Content),
        )
    }
}

@Composable
private fun HubHint(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = UiSpacing.Content, vertical = UiSpacing.Small),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun HubLoading() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(UiSpacing.Large),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator()
        Text(
            text = stringResource(I18nR.string.sysui_c_loading),
            modifier = Modifier.padding(start = UiSpacing.Medium),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HubEmpty(text: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(UiSpacing.Large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(UiSpacing.Medium),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onRetry) {
            Text(stringResource(I18nR.string.sysui_c_retry))
        }
    }
}

/**
 * Whole-row switch: TalkBack gets one node with the app name and its on/off state
 * instead of an unlabelled switch next to loose text.
 */
@Composable
private fun HubToggleRow(
    packageName: String,
    label: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val description = stringResource(
        I18nR.string.sysui_c_row_state,
        "$label, $subtitle",
        stringResource(if (checked) I18nR.string.sysui_c_state_on else I18nR.string.sysui_c_state_off),
    )
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(horizontal = UiSpacing.Content, vertical = UiSpacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TelosInstalledAppIcon(packageName = packageName)
        Column(Modifier.weight(1f).padding(horizontal = UiSpacing.Medium)) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun HubCheckOption(
    label: String,
    appLabel: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val description = stringResource(
        I18nR.string.sysui_c_row_state,
        "$appLabel $label",
        stringResource(if (checked) I18nR.string.sysui_c_state_on else I18nR.string.sysui_c_state_off),
    )
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            )
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(end = UiSpacing.Small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

/** Registers the shell-owned dashboard tab bodies for :feature:system (see SystemDashboardHosts). */
fun registerSystemDashboardHosts() {
    de.mm20.launcher2.ui.common.SystemDashboardHosts.tweaks = {
        de.mm20.launcher2.ui.settings.tweaks.TweaksSettingsScreen()
    }
    de.mm20.launcher2.ui.common.SystemDashboardHosts.securityHub = { modifier ->
        TelosSecurityHubBody(modifier)
    }
}
