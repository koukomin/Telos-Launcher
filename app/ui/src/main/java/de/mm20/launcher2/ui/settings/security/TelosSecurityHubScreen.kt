package de.mm20.launcher2.ui.settings.security

import de.mm20.launcher2.ui.component.rememberVirtualTabHistory
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.compose.material3.Checkbox
import de.mm20.launcher2.appmanagement.clipboard.ClipboardScrubMode
import de.mm20.launcher2.appmanagement.clipboard.TelosClipboardShield
import de.mm20.launcher2.appmanagement.hardware.TelosContextHardwareEngine
import de.mm20.launcher2.appmanagement.shizuku.TelosShizukuManager
import de.mm20.launcher2.appmanagement.stealth.TelosDevOptsCloak
import de.mm20.launcher2.appmanagement.stealth.TelosStealthBlacklist
import de.mm20.launcher2.packages.TelosIconCache
import de.mm20.launcher2.ui.component.preferences.ListPreference
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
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

@Composable
fun TelosSecurityHubBody(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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

    LaunchedEffect(Unit) {
        TelosShizukuManager.refreshStatus(context)
        TelosDevOptsCloak.refreshStatus(context)
        TelosStealthBlacklist.refresh(context)
        TelosShizukuManager.scanClientApps(context)
        TelosContextHardwareEngine.start(context)
        TelosContextHardwareEngine.refreshRows(context)
    }

    androidx.compose.foundation.lazy.LazyColumn(
        modifier = modifier,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
    ) {
        item(key = "hub-status-card") {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                scope.launch {
                                    if (hide) TelosShizukuManager.freezeExternalShizuku(context)
                                    else TelosShizukuManager.setExternalShizukuEnabled(context, true)
                                }
                            },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            scope.launch {
                                TelosShizukuManager.grantPrivilegedPerms(context, context.packageName, true)
                            }
                        }) {
                            Text(stringResource(I18nR.string.security_hub_grant_self))
                        }
                        if (vault != null) {
                            FilledTonalButton(onClick = { TelosClipboardShield.restoreVault(context) }) {
                                Text(stringResource(I18nR.string.security_hub_restore_clip))
                            }
                        }
                    }
                }
            }
        }

        item(key = "hub-tabs") {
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
                    OutlinedTextField(
                        value = shizukuQuery,
                        onValueChange = { shizukuQuery = it },
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        singleLine = true,
                        label = { Text(stringResource(I18nR.string.security_hub_search_clients)) },
                    )
                }
                if (shizukuVisible.isEmpty()) {
                    item(key = "shizuku-empty") {
                        Text(
                            stringResource(I18nR.string.security_hub_no_clients),
                            modifier = Modifier.padding(horizontal = 16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else {
                    items(shizukuVisible.size, key = { "shizuku_${shizukuVisible[it].packageName}" }) { idx ->
                        val row = shizukuVisible[idx]
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                HubIcon(row.packageName)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(row.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        stringResource(
                                            I18nR.string.security_hub_client_meta,
                                            row.packageName,
                                            if (row.granted) stringResource(I18nR.string.security_hub_allow) else stringResource(I18nR.string.security_hub_deny),
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Switch(
                                    checked = row.granted,
                                    onCheckedChange = { on ->
                                        scope.launch {
                                            val ok = TelosShizukuManager.setClientAccess(context, row.packageName, on)
                                            if (!ok) {
                                                android.widget.Toast.makeText(
                                                    context,
                                                    context.getString(I18nR.string.telos_shizuku_grant_failed),
                                                    android.widget.Toast.LENGTH_LONG,
                                                ).show()
                                            }
                                        }
                                    },
                                )
                            }
                            Row(
                                Modifier
                                    .padding(start = 68.dp, bottom = 8.dp)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TextButton(onClick = {
                                    val launch = context.packageManager.getLaunchIntentForPackage(row.packageName)
                                    if (launch != null) {
                                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        runCatching { context.startActivity(launch) }
                                    }
                                }) { Text(stringResource(I18nR.string.menu_launch)) }
                                TextButton(onClick = { scope.launch { TelosShizukuManager.forceStop(row.packageName) } }) {
                                    Text(stringResource(I18nR.string.security_hub_force_stop))
                                }
                                TextButton(onClick = { scope.launch { TelosShizukuManager.grantPrivilegedPerms(context, row.packageName, true) } }) {
                                    Text(stringResource(I18nR.string.security_hub_grant_privs))
                                }
                                TextButton(onClick = { scope.launch { TelosShizukuManager.grantPrivilegedPerms(context, row.packageName, false) } }) {
                                    Text(stringResource(I18nR.string.security_hub_revoke_privs))
                                }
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
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        OutlinedTextField(
                            value = cloakQuery,
                            onValueChange = { cloakQuery = it },
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            singleLine = true,
                            label = { Text(stringResource(I18nR.string.stealth_cloak_search)) },
                        )
                    }
                }
                if (cloakVisible.isEmpty()) {
                    item(key = "cloak-empty") {
                        Text(
                            stringResource(I18nR.string.od_no_results),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(cloakVisible.size, key = { "cloak_${cloakVisible[it].packageName}" }) { idx ->
                        val row = cloakVisible[idx]
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HubIcon(row.packageName)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(row.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                                Text(row.packageName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(
                                checked = row.protected,
                                onCheckedChange = { TelosStealthBlacklist.setProtected(context, row.packageName, it) },
                            )
                        }
                    }
                }
            }
            2 -> {
                item(key = "clip-controls") {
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
                        SwitchPreference(
                            title = stringResource(I18nR.string.security_hub_auto_clear),
                            summary = stringResource(I18nR.string.security_hub_auto_clear_summary),
                            value = clipAutoClear,
                            onValueChanged = { TelosClipboardShield.setAutoClear(context, it) },
                        )
                        SwitchPreference(
                            title = stringResource(I18nR.string.security_hub_auto_restore),
                            summary = stringResource(I18nR.string.security_hub_auto_restore_summary),
                            value = clipAutoRestore,
                            onValueChanged = { TelosClipboardShield.setAutoRestore(context, it) },
                        )
                        SwitchPreference(
                            title = stringResource(I18nR.string.security_hub_appops),
                            summary = stringResource(I18nR.string.security_hub_appops_summary),
                            value = clipAppOps,
                            onValueChanged = { TelosClipboardShield.setAppOpsLockdown(context, it) },
                        )
                        OutlinedTextField(
                            value = clipQuery,
                            onValueChange = { clipQuery = it },
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            singleLine = true,
                            label = { Text(stringResource(I18nR.string.security_hub_search_blocked)) },
                        )
                    }
                }
                if (clipVisible.isEmpty()) {
                    item(key = "clip-empty") {
                        Text(
                            stringResource(I18nR.string.od_no_results),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(clipVisible.size, key = { "clip_${clipVisible[it].packageName}" }) { idx ->
                        val row = clipVisible[idx]
                        val on = row.packageName in clipBlocked
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HubIcon(row.packageName)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(row.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(I18nR.string.security_hub_read_clipboard_rule), style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(
                                checked = on,
                                onCheckedChange = { TelosClipboardShield.setBlocked(context, row.packageName, it) },
                            )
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
                            onValueChanged = { TelosContextHardwareEngine.setForceMicOnCalls(context, it) },
                        )
                        OutlinedTextField(
                            value = hwQuery,
                            onValueChange = { hwQuery = it },
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            singleLine = true,
                            label = { Text(stringResource(I18nR.string.hardware_search)) },
                        )
                    }
                }
                if (hwVisible.isEmpty()) {
                    item(key = "hw-empty") {
                        Text(
                            stringResource(I18nR.string.od_no_results),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(hwVisible.size, key = { "hw_${hwVisible[it].packageName}" }) { idx ->
                        val row = hwVisible[idx]
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                HubIcon(row.packageName)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(row.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                                    Text(row.packageName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            Row(
                                Modifier.horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = row.profile.camera,
                                    onCheckedChange = {
                                        TelosContextHardwareEngine.setProfile(context, row.packageName, row.profile.copy(camera = it))
                                        scope.launch { TelosContextHardwareEngine.refreshRows(context) }
                                    },
                                )
                                Text(stringResource(I18nR.string.hardware_cam), style = MaterialTheme.typography.bodySmall)
                                Checkbox(
                                    checked = row.profile.microphone,
                                    onCheckedChange = {
                                        TelosContextHardwareEngine.setProfile(context, row.packageName, row.profile.copy(microphone = it))
                                        scope.launch { TelosContextHardwareEngine.refreshRows(context) }
                                    },
                                )
                                Text(stringResource(I18nR.string.hardware_mic), style = MaterialTheme.typography.bodySmall)
                                Checkbox(
                                    checked = row.profile.location,
                                    onCheckedChange = {
                                        TelosContextHardwareEngine.setProfile(context, row.packageName, row.profile.copy(location = it))
                                        scope.launch { TelosContextHardwareEngine.refreshRows(context) }
                                    },
                                )
                                Text(stringResource(I18nR.string.hardware_gps), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TelosShizukuAppsPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clients by TelosShizukuManager.clients.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val visible = remember(clients, query) {
        val t = query.trim()
        if (t.isEmpty()) clients
        else clients.filter { it.label.contains(t, true) || it.packageName.contains(t, true) }
    }
    LaunchedEffect(Unit) {
        TelosShizukuManager.scanClientApps(context)
    }
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            singleLine = true,
            label = { Text(stringResource(I18nR.string.security_hub_search_clients)) },
        )
        if (visible.isEmpty()) {
            Text(
                stringResource(I18nR.string.security_hub_no_clients),
                modifier = Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        visible.forEach { row ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HubIcon(row.packageName)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(row.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(
                            I18nR.string.security_hub_client_meta,
                            row.packageName,
                            if (row.granted) stringResource(I18nR.string.security_hub_allow) else stringResource(I18nR.string.security_hub_deny),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(
                    checked = row.granted,
                    onCheckedChange = { on ->
                        scope.launch {
                            val ok = TelosShizukuManager.setClientAccess(context, row.packageName, on)
                            if (!ok) {
                                android.widget.Toast.makeText(
                                    context,
                                    context.getString(I18nR.string.telos_shizuku_grant_failed),
                                    android.widget.Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                    },
                )
            }
            Row(
                Modifier
                    .padding(start = 68.dp, bottom = 8.dp)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(onClick = {
                    val launch = context.packageManager.getLaunchIntentForPackage(row.packageName)
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(launch) }
                    }
                }) { Text(stringResource(I18nR.string.menu_launch)) }
                TextButton(onClick = {
                    scope.launch { TelosShizukuManager.forceStop(row.packageName) }
                }) { Text(stringResource(I18nR.string.security_hub_force_stop)) }
                TextButton(onClick = {
                    scope.launch { TelosShizukuManager.grantPrivilegedPerms(context, row.packageName, true) }
                }) { Text(stringResource(I18nR.string.security_hub_grant_privs)) }
                TextButton(onClick = {
                    scope.launch { TelosShizukuManager.grantPrivilegedPerms(context, row.packageName, false) }
                }) { Text(stringResource(I18nR.string.security_hub_revoke_privs)) }
            }
        }
    }
}

@Composable
private fun HubIcon(packageName: String) {
    val context = LocalContext.current
    var bitmap by remember(packageName) { mutableStateOf(TelosIconCache.getCached(packageName)) }
    LaunchedEffect(packageName) {
        if (bitmap == null) bitmap = TelosIconCache.getOrLoad(context, packageName)
    }
    val bmp = bitmap
    if (bmp != null) {
        Image(bitmap = bmp, contentDescription = null, modifier = Modifier.size(40.dp))
    }
}
