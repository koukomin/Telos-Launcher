package de.mm20.launcher2.ui.system

import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlin.onSuccess
import kotlin.onFailure

import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.Manifest
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.mm20.launcher2.appmanagement.ShizukuManager
import de.mm20.launcher2.appmanagement.shizuku.TelosAdbPairingAccessibilityService
import de.mm20.launcher2.appmanagement.shizuku.TelosAdbPairingService
import de.mm20.launcher2.appmanagement.shizuku.TelosShizukuDiagnostics
import de.mm20.launcher2.appmanagement.shizuku.TelosShizukuHost
import de.mm20.launcher2.appmanagement.shizuku.TelosShizukuWatchdog
import de.mm20.launcher2.ktx.PrivilegedShell
import de.mm20.launcher2.ktx.ShizukuProcesses
import de.mm20.launcher2.ktx.TelosShellEngine
import de.mm20.launcher2.preferences.ui.UiSettings
import de.mm20.launcher2.ui.component.Banner
import de.mm20.launcher2.ui.component.preferences.Preference
import de.mm20.launcher2.ui.component.preferences.PreferenceCategory
import de.mm20.launcher2.ui.component.preferences.SwitchPreference
import de.mm20.launcher2.ui.layout.UiRadius
import de.mm20.launcher2.ui.layout.UiSpacing
import de.mm20.launcher2.ui.settings.security.TelosShizukuAppsPanel
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject

@Composable
fun SystemShizukuTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ui: UiSettings = koinInject()
    val shizuku: ShizukuManager = koinInject()
    val host by TelosShizukuHost.status.collectAsStateWithLifecycle()
    val diagnostics by TelosShizukuDiagnostics.report.collectAsStateWithLifecycle()
    val auto by ui.shizukuAutoStart.collectAsStateWithLifecycle(false)
    val disableWireless by ui.shizukuDisableWirelessAfterStart.collectAsStateWithLifecycle(true)
    var log by remember { mutableStateOf("") }
    var shellCmd by remember { mutableStateOf("id") }
    var shellOut by remember { mutableStateOf("") }
    var automaticPairing by rememberSaveable { mutableStateOf(true) }
    var requestingAccess by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    // Tri-state: null = still checking, so the setup checklist does not flash on rooted devices.
    var rootAvailable by remember { mutableStateOf<Boolean?>(null) }
    var shellRunning by remember { mutableStateOf(false) }
    var shellExitCode by remember { mutableStateOf<Int?>(null) }
    var shellTruncated by remember { mutableStateOf(false) }
    var shellTimedOut by remember { mutableStateOf(false) }
    var showShellConfirm by rememberSaveable { mutableStateOf(false) }
    var showStopConfirm by rememberSaveable { mutableStateOf(false) }
    var devOptionsEnabled by remember { mutableStateOf(isDeveloperOptionsEnabled(context)) }
    var pairingA11yEnabled by remember { mutableStateOf(isPairingAccessibilityEnabled(context)) }
    var showDevOptsDialog by rememberSaveable { mutableStateOf(false) }
    var showUsbSection by rememberSaveable { mutableStateOf(false) }
    var showSetupDiagnostics by rememberSaveable { mutableStateOf(false) }
    var pendingRestartWatchdog by rememberSaveable { mutableStateOf(false) }

    // The pairing code is entered through this channel. Do not start an invisible session.
    fun startVisiblePairing(automatic: Boolean) {
        val appNotificationsEnabled = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val channelBlocked = context.getSystemService(NotificationManager::class.java)
            ?.getNotificationChannel(TelosAdbPairingService.CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        val settings = when {
            !appNotificationsEnabled -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            channelBlocked -> Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_CHANNEL_ID, TelosAdbPairingService.CHANNEL)
            else -> null
        }
        if (settings != null) {
            context.startActivity(settings.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        } else {
            TelosAdbPairingService.start(context, automatic)
        }
    }

    val pairingPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        if (results.isNotEmpty() && results.values.all { it }) startVisiblePairing(automaticPairing)
        else Toast.makeText(context, I18nR.string.au3_launcher3_permission_denied, Toast.LENGTH_LONG).show()
    }

    fun beginPairing(automatic: Boolean) {
        automaticPairing = automatic
        val missing = buildList {
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= 37 && ContextCompat.checkSelfPermission(context, "android.permission.ACCESS_LOCAL_NETWORK") != PackageManager.PERMISSION_GRANTED) add("android.permission.ACCESS_LOCAL_NETWORK")
        }
        if (missing.isNotEmpty()) pairingPermissions.launch(missing.toTypedArray())
        else startVisiblePairing(automatic)
    }

    suspend fun handleStartAction() {
        starting = true
        try {
            val hasRoot = withContext(Dispatchers.IO) { PrivilegedShell.rootAvailable() }
            rootAvailable = hasRoot
            if (hasRoot) {
                TelosShizukuHost.start(context, TelosShizukuHost.StartMethod.Root)
                    .onSuccess {
                        log = ""
                        Toast.makeText(context, context.getString(I18nR.string.telos_shizuku_running), Toast.LENGTH_SHORT).show()
                        pendingRestartWatchdog = false
                        if (auto) TelosShizukuWatchdog.start(context)
                    }
                    .onFailure {
                        // Friendly message in the banner only; no raw exception, no duplicate Toast.
                        log = context.getString(I18nR.string.sysui_a_shizuku_start_failed)
                    }
                return
            }

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                val quick = TelosShizukuHost.start(context, TelosShizukuHost.StartMethod.Wireless)
                if (quick.isSuccess) {
                    log = ""
                    Toast.makeText(context, context.getString(I18nR.string.telos_shizuku_running), Toast.LENGTH_SHORT).show()
                    pendingRestartWatchdog = false
                    if (auto) TelosShizukuWatchdog.start(context)
                } else {
                    log = context.getString(I18nR.string.sysui_a_shizuku_start_failed)
                    showUsbSection = true
                }
                return
            }

            val devOn = isDeveloperOptionsEnabled(context)
            devOptionsEnabled = devOn
            if (!devOn) {
                showDevOptsDialog = true
                return
            }

            // Open Wireless debugging when the connect service is down so the user can enable it.
            if (!TelosShizukuHost.wirelessConnectReady(context)) {
                TelosAdbPairingService.openWirelessDebugging(context)
            }
            var quick = TelosShizukuHost.start(context, TelosShizukuHost.StartMethod.Wireless)
            if (!quick.isSuccess) {
                for (ignored in 0 until 4) {
                    delay(1_200)
                    if (TelosShizukuHost.status.value.running) {
                        quick = Result.success("")
                        break
                    }
                    if (!TelosShizukuHost.wirelessConnectReady(context)) continue
                    quick = TelosShizukuHost.start(context, TelosShizukuHost.StartMethod.Wireless)
                    if (quick.isSuccess) break
                }
            }
            if (quick.isSuccess) {
                log = ""
                Toast.makeText(context, context.getString(I18nR.string.telos_shizuku_running), Toast.LENGTH_SHORT).show()
                pendingRestartWatchdog = false
                if (auto) TelosShizukuWatchdog.start(context)
                return
            }

            val a11yOn = isPairingAccessibilityEnabled(context)
            pairingA11yEnabled = a11yOn
            beginPairing(automatic = a11yOn)
        } finally {
            starting = false
        }
    }

    LaunchedEffect(Unit) {
        rootAvailable = withContext(Dispatchers.IO) { PrivilegedShell.rootAvailable() }
        TelosShizukuHost.reconnect(context)
        TelosShizukuDiagnostics.refresh(context)
    }

    LaunchedEffect(host.running) {
        if (host.running && pendingRestartWatchdog) {
            pendingRestartWatchdog = false
            if (auto) TelosShizukuWatchdog.start(context)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        devOptionsEnabled = isDeveloperOptionsEnabled(context)
        pairingA11yEnabled = isPairingAccessibilityEnabled(context)
        TelosShizukuHost.refresh(context)
    }

    if (showSetupDiagnostics) {
        ShizukuSetupDiagnosticsDialog(onDismiss = { showSetupDiagnostics = false })
    }

    if (showDevOptsDialog) {
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { showDevOptsDialog = false },
            title = { Text(stringResource(I18nR.string.telos_shizuku_devopts_dialog_title)) },
            text = { Text(stringResource(devOptionsStepsRes())) },
            confirmButton = {
                Button(
                    onClick = {
                        showDevOptsDialog = false
                        openDeveloperOptionsActivationSettings(context)
                    },
                ) {
                    Text(stringResource(I18nR.string.telos_shizuku_devopts_open_about))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDevOptsDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (showStopConfirm) {
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { showStopConfirm = false },
            title = { Text(stringResource(I18nR.string.sysui_a_shizuku_stop_confirm_title)) },
            text = { Text(stringResource(I18nR.string.sysui_a_shizuku_stop_confirm_body)) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    onClick = {
                        showStopConfirm = false
                        scope.launch {
                            pendingRestartWatchdog = false
                            TelosShizukuWatchdog.stop(context)
                            TelosShizukuHost.stop(context)
                            TelosShizukuHost.refresh(context)
                            Toast.makeText(context, context.getString(I18nR.string.telos_shizuku_stop), Toast.LENGTH_SHORT).show()
                        }
                    },
                ) {
                    Text(stringResource(I18nR.string.sysui_a_shizuku_stop_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirm = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (showShellConfirm) {
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { showShellConfirm = false },
            title = { Text(stringResource(I18nR.string.sysui_a_shell_confirm_title)) },
            text = {
                SelectionContainer {
                    Text(stringResource(I18nR.string.sysui_a_shell_confirm_body, shellCmd))
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showShellConfirm = false
                        shellRunning = true
                        shellExitCode = null
                        shellTruncated = false
                        shellTimedOut = false
                        scope.launch {
                            try {
                                ShizukuProcesses.init(context)
                                val r = TelosShellEngine.execResult(shellCmd, timeoutMs = 15_000L)
                                val combined = r.stdout + r.stderr
                                shellTruncated = combined.length > 4000
                                shellOut = combined.take(4000)
                                    .ifBlank { context.getString(I18nR.string.sysui_a_shell_empty_output) }
                                shellExitCode = r.exitCode
                                shellTimedOut = r.timedOut
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                shellOut = context.getString(I18nR.string.sysui_a_shell_failed)
                            } finally {
                                shellRunning = false
                            }
                        }
                    },
                ) {
                    Text(stringResource(I18nR.string.telos_shizuku_run))
                }
            },
            dismissButton = {
                TextButton(onClick = { showShellConfirm = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    val running = host.running
    val phase = host.pairing.phase
    val pairingActive = phase == TelosShizukuHost.PairingPhase.Searching ||
        phase == TelosShizukuHost.PairingPhase.WaitingForCode ||
        phase == TelosShizukuHost.PairingPhase.Working
    val showSetupSection = rootAvailable == false && (!devOptionsEnabled || !pairingA11yEnabled)

    LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(UiSpacing.Medium)) {
        // 1. Hero Status Card with Single Primary Start/Stop Control
        item {
            Card(
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(UiRadius.Large),
                colors = CardDefaults.cardColors(
                    containerColor = if (running) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
            ) {
                Column(
                    Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (running) stringResource(I18nR.string.telos_shizuku_running)
                                else stringResource(I18nR.string.telos_shizuku_stopped),
                                style = MaterialTheme.typography.headlineSmall,
                                color = if (running) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(
                                    I18nR.string.telos_shizuku_status,
                                    if (running) stringResource(I18nR.string.security_hub_active)
                                    else stringResource(I18nR.string.security_hub_inactive),
                                    host.uid,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (running) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            painter = painterResource(
                                if (running) BaseR.drawable.task_alt_24px else BaseR.drawable.warning_24px
                            ),
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            tint = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        )
                    }

                    ShizukuAuthorizationButton(running, host.authorized, requestingAccess) {
                        requestingAccess = true
                        scope.launch {
                            try {
                                if (!shizuku.requestPermission()) {
                                    Toast.makeText(context, I18nR.string.telos_files_shizuku_denied, Toast.LENGTH_LONG).show()
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                Toast.makeText(context, I18nR.string.telos_files_shizuku_denied, Toast.LENGTH_LONG).show()
                            } finally {
                                requestingAccess = false
                                TelosShizukuHost.refresh(context)
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (running) {
                            FilledTonalButton(
                                onClick = { showStopConfirm = true },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(I18nR.string.telos_shizuku_card_stop))
                            }
                            OutlinedButton(
                                enabled = !starting,
                                onClick = {
                                    scope.launch {
                                        pendingRestartWatchdog = true
                                        TelosShizukuWatchdog.stop(context)
                                        TelosShizukuHost.stop(context)
                                        handleStartAction()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(I18nR.string.telos_shizuku_card_restart))
                            }
                        } else {
                            Button(
                                enabled = !starting,
                                onClick = { scope.launch { handleStartAction() } },
                                modifier = Modifier.weight(1f),
                            ) {
                                if (starting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier
                                            .padding(end = UiSpacing.Small)
                                            .size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Text(stringResource(I18nR.string.sysui_a_shizuku_starting))
                                } else {
                                    Text(stringResource(I18nR.string.telos_shizuku_card_start))
                                }
                            }
                        }
                    }

                    if (!running && rootAvailable == null && !starting) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = UiSpacing.Small)
                                    .size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = stringResource(I18nR.string.sysui_a_checking),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (pairingActive) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = UiSpacing.Small)
                                    .size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = when (phase) {
                                    TelosShizukuHost.PairingPhase.Searching -> stringResource(I18nR.string.telos_shizuku_pair_searching)
                                    TelosShizukuHost.PairingPhase.Working -> stringResource(I18nR.string.telos_shizuku_pair_working)
                                    else -> stringResource(I18nR.string.telos_shizuku_pair_waiting)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (automaticPairing) {
                                OutlinedButton(
                                    onClick = { beginPairing(automatic = false) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(stringResource(I18nR.string.telos_shizuku_pair_notif_enter))
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    pendingRestartWatchdog = false
                                    context.startService(TelosAdbPairingService.stopIntent(context))
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(stringResource(I18nR.string.telos_shizuku_pair_stop))
                            }
                        }
                    } else if (phase == TelosShizukuHost.PairingPhase.Done) {
                        Text(
                            text = stringResource(I18nR.string.telos_shizuku_pair_ok),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    } else if (phase == TelosShizukuHost.PairingPhase.Failed) {
                        Text(
                            text = stringResource(I18nR.string.telos_shizuku_pair_fail),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }

                    if (log.isNotBlank()) {
                        Banner(
                            text = log,
                            icon = BaseR.drawable.warning_24px,
                            modifier = Modifier
                                .padding(top = UiSpacing.XSmall)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }
        }

        // 2. Auto-hiding setup checklist (only shows items currently disabled on the device)
        if (showSetupSection) {
            item {
                PreferenceCategory(title = stringResource(I18nR.string.telos_shizuku_setup_title)) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!devOptionsEnabled) {
                            FilledTonalButton(
                                onClick = { showDevOptsDialog = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(I18nR.string.telos_shizuku_open_devopts))
                            }
                        }
                        if (!pairingA11yEnabled) {
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(I18nR.string.telos_shizuku_enable_a11y_optional))
                            }
                        }
                    }
                }
            }
        }

        // 3. Info Banner Explaining Shizuku Capabilities
        item {
            Banner(
                text = stringResource(I18nR.string.telos_shizuku_autostart_summary),
                icon = BaseR.drawable.info_24px,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
            )
        }

        // 4. Collapsible USB / PC ADB fallback
        item {
            PreferenceCategory(title = stringResource(I18nR.string.telos_shizuku_usb)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showUsbSection = !showUsbSection }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(I18nR.string.telos_shizuku_usb_show_cmd),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            painter = painterResource(
                                if (showUsbSection) BaseR.drawable.keyboard_arrow_up_24px
                                else BaseR.drawable.keyboard_arrow_down_24px
                            ),
                            contentDescription = null,
                        )
                    }
                    if (showUsbSection) {
                        OutlinedButton(
                            onClick = {
                                val cmd = host.pcAdbCommand.ifBlank { TelosShizukuHost.pcAdbCommand(context) }
                                context.getSystemService(ClipboardManager::class.java)
                                    ?.setPrimaryClip(ClipData.newPlainText("adb", cmd))
                                Toast.makeText(context, context.getString(I18nR.string.telos_shizuku_copied), Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(I18nR.string.telos_shizuku_copy_adb))
                        }
                    }
                }
            }
        }

        // 5. Server Preferences & Watchdog Configuration
        item {
            PreferenceCategory(title = stringResource(I18nR.string.telos_shizuku_settings)) {
                SwitchPreference(
                    title = stringResource(I18nR.string.settings_shizuku_autostart),
                    summary = stringResource(I18nR.string.startup_shizuku_help),
                    value = auto,
                    onValueChanged = { enabled ->
                        scope.launch {
                            ui.setShizukuAutoStartAndWait(enabled)
                            if (enabled) TelosShizukuWatchdog.start(context) else TelosShizukuWatchdog.stop(context)
                        }
                    },
                )
                SwitchPreference(
                    title = stringResource(I18nR.string.startup_wireless_off),
                    summary = stringResource(I18nR.string.startup_wireless_off_summary),
                    value = disableWireless,
                    onValueChanged = ui::setShizukuDisableWirelessAfterStart,
                )
            }
        }

        // 6. Startup Scripts
        item { StartupScriptsPreference() }

        // 7. Authorized Applications Panel
        item {
            PreferenceCategory(title = stringResource(I18nR.string.security_hub_tab_shizuku)) {
                TelosShizukuAppsPanel()
            }
        }

        item {
            PreferenceCategory(title = stringResource(I18nR.string.settings_shizuku_diagnostics)) {
                Preference(
                    title = stringResource(I18nR.string.settings_shizuku_checklist),
                    summary = stringResource(I18nR.string.settings_shizuku_diagnostics_summary),
                    onClick = { showSetupDiagnostics = true },
                )
                if (diagnostics.isNotBlank()) {
                    SelectionContainer {
                        Text(
                            text = diagnostics,
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }

        // 8. Developer Shell & Diagnostics (Labs)
        item {
            PreferenceCategory(title = stringResource(I18nR.string.telos_shizuku_labs)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = shellCmd,
                        onValueChange = { if (it.length < 512) shellCmd = it },
                        label = { Text(stringResource(I18nR.string.telos_shizuku_shell)) },
                        enabled = !shellRunning,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FilledTonalButton(
                        enabled = !shellRunning && shellCmd.isNotBlank(),
                        onClick = { showShellConfirm = true },
                    ) {
                        if (shellRunning) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = UiSpacing.Small)
                                    .size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(stringResource(I18nR.string.sysui_a_shell_running))
                        } else {
                            Text(stringResource(I18nR.string.telos_shizuku_run))
                        }
                    }
                    if (shellOut.isNotBlank()) {
                        SelectionContainer {
                            Text(
                                text = shellOut,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            )
                        }
                        shellExitCode?.let { code ->
                            Text(
                                text = stringResource(I18nR.string.sysui_a_shell_exit_code, code),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (code == 0) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.error
                                },
                            )
                        }
                        if (shellTimedOut) {
                            Text(
                                text = stringResource(I18nR.string.sysui_a_shell_timed_out),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (shellTruncated) {
                            Text(
                                text = stringResource(I18nR.string.sysui_a_shell_truncated, 4000),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}

fun isDeveloperOptionsEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
}.getOrDefault(false)

fun isPairingAccessibilityEnabled(context: Context): Boolean {
    val enabledServices = runCatching {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
    }.getOrNull().orEmpty()
    if (enabledServices.isBlank()) return false
    val target = ComponentName(context, TelosAdbPairingAccessibilityService::class.java)
    val flat = target.flattenToString()
    val shortFlat = target.flattenToShortString()
    return enabledServices.split(':').any { entry ->
        entry.equals(flat, ignoreCase = true) || entry.equals(shortFlat, ignoreCase = true)
    }
}

fun devOptionsStepsRes(manufacturer: String = Build.MANUFACTURER): Int {
    val brand = manufacturer.lowercase(Locale.ROOT)
    return when {
        "xiaomi" in brand || "redmi" in brand || "poco" in brand ->
            I18nR.string.telos_shizuku_devopts_steps_xiaomi
        "samsung" in brand ->
            I18nR.string.telos_shizuku_devopts_steps_samsung
        "oneplus" in brand || "oppo" in brand || "realme" in brand ->
            I18nR.string.telos_shizuku_devopts_steps_oplus
        else ->
            I18nR.string.telos_shizuku_devopts_steps_generic
    }
}

fun openDeveloperOptionsActivationSettings(context: Context) {
    val intents = listOf(
        Intent(Settings.ACTION_DEVICE_INFO_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    for (intent in intents) {
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
}

@Composable
fun ShizukuAuthorizationButton(
    running: Boolean,
    authorized: Boolean,
    requesting: Boolean,
    onRequest: () -> Unit,
) {
    if (running && !authorized) {
        FilledTonalButton(onClick = onRequest, enabled = !requesting, modifier = Modifier.fillMaxWidth()) {
            if (requesting) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(end = UiSpacing.Small)
                        .size(18.dp),
                    strokeWidth = 2.dp,
                )
            }
            Text(stringResource(I18nR.string.telos_system_wifi_grant_shizuku))
        }
    }
}
