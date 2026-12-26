package de.mm20.launcher2.ui.apps

import android.os.Process
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.freeze.AppControlHistory
import de.mm20.launcher2.freeze.AppHardeningPresets
import de.mm20.launcher2.freeze.AppPowerTools
import de.mm20.launcher2.freeze.PrivacyAuditEntry
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.tabularNumbers
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.layout.UiSpacing
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.store.AppIcon
import de.mm20.launcher2.ui.system.StatusTagChip
import de.mm20.launcher2.ui.system.SystemAppDetailsRoute
import de.mm20.launcher2.ui.system.SystemDashboardRoute
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * Privacy Audit Matrix ("By Permission / AppOp" view): pick a sensitive AppOp and see every
 * installed package currently granted `allow` or `foreground`, with 1-tap revoke and bulk
 * non-system revoke (all recorded in [AppControlHistory] for 1-tap Undo).
 */
@Composable
fun PrivacyAuditTab() {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val scope = rememberCoroutineScope()
    val history: AppControlHistory = koinInject()

    var selectedOpIndex by rememberSaveable { mutableIntStateOf(0) }
    val selectedOp = AppHardeningPresets.AUDIT_APP_OPS.getOrElse(selectedOpIndex) {
        AppHardeningPresets.AUDIT_APP_OPS.first()
    }
    var entries by remember { mutableStateOf<List<PrivacyAuditEntry>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var confirmRevokeAll by remember { mutableStateOf(false) }
    var showSystem by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(selectedOp, revision) {
        loading = true
        entries = AppPowerTools.queryAllowedPackagesForOp(context, selectedOp)
        loading = false
    }

    val visibleEntries = remember(entries, showSystem) {
        entries.orEmpty().filter { showSystem || !it.isSystem }
    }
    val userAllowedCount = remember(entries) {
        entries.orEmpty().count { !it.isSystem }
    }

    Column(Modifier.fillMaxSize()) {
        // Horizontal op picker strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppHardeningPresets.AUDIT_APP_OPS.forEachIndexed { idx, op ->
                FilterChip(
                    selected = idx == selectedOpIndex,
                    onClick = { selectedOpIndex = idx },
                    label = { Text(op.lowercase().replace('_', ' ')) },
                )
            }
        }

        // Summary + User/System toggle + Bulk Revoke bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(I18nR.string.apps_audit_allowed_count, visibleEntries.size),
                style = MaterialTheme.typography.titleSmall.tabularNumbers(),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            FilterChip(
                selected = showSystem,
                onClick = { showSystem = !showSystem },
                label = { Text(stringResource(I18nR.string.netfw_filter_system)) },
            )
            if (userAllowedCount > 0) {
                FilledTonalButton(
                    enabled = !busy && !loading,
                    onClick = { confirmRevokeAll = true },
                    modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                ) {
                    Text(stringResource(I18nR.string.apps_audit_revoke_all))
                }
            }
        }

        if (loading || busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                !loading && entries == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = stringResource(I18nR.string.apps_audit_need_shell),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = {
                                backStack.add(SystemDashboardRoute(tab = "shizuku", requestId = System.currentTimeMillis()))
                            },
                            modifier = Modifier.padding(top = 12.dp).sizeIn(minHeight = UiSpacing.TouchTarget),
                        ) {
                            Text(stringResource(I18nR.string.telos_shizuku_title))
                        }
                    }
                }
                !loading && visibleEntries.isEmpty() -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(I18nR.string.apps_audit_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(visibleEntries, key = { it.packageName }) { item ->
                            val shape = RoundedCornerShape(20.dp)
                            Surface(
                                onClick = { backStack.add(SystemAppDetailsRoute(item.packageName)) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .telosTechCard(
                                        borderColor = TelosCyber.NeonOrange,
                                        shape = shape,
                                        alpha = 0.35f,
                                        backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    ),
                                shape = shape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    AppIcon(item.packageName, item.label, 42)
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = item.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = item.packageName,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            StatusTagChip(
                                                text = item.mode,
                                                accent = TelosCyber.NeonOrange,
                                            )
                                            if (item.isSystem) {
                                                StatusTagChip(
                                                    text = stringResource(I18nR.string.netfw_filter_system),
                                                    accent = TelosCyber.NeonCyan,
                                                )
                                            }
                                        }
                                    }
                                    FilledTonalButton(
                                        enabled = !busy,
                                        onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    val ok = AppHardeningPresets.setAppOp(
                                                        packageName = item.packageName,
                                                        op = selectedOp,
                                                        mode = "ignore",
                                                    )
                                                    if (ok) {
                                                        history.recordAppOp(
                                                            packageName = item.packageName,
                                                            appLabel = item.label,
                                                            userId = Process.myUid() / 100000,
                                                            opName = selectedOp,
                                                            previousMode = item.mode,
                                                            newMode = "ignore",
                                                        )
                                                        entries = entries?.filterNot { it.packageName == item.packageName }
                                                    }
                                                } finally {
                                                    busy = false
                                                }
                                            }
                                        },
                                        modifier = Modifier.sizeIn(minHeight = UiSpacing.TouchTarget),
                                    ) {
                                        Text(stringResource(I18nR.string.apps_audit_revoke))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmRevokeAll) {
        val targets = entries.orEmpty().filter { !it.isSystem }
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { confirmRevokeAll = false },
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.apps_audit_revoke_all)) } },
            text = { Text("${selectedOp.lowercase().replace('_', ' ')} · ${stringResource(I18nR.string.apps_audit_allowed_count, targets.size)}") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRevokeAll = false
                        busy = true
                        scope.launch {
                            try {
                                val uid = Process.myUid() / 100000
                                val revoked = HashSet<String>()
                                for (entry in targets) {
                                    if (AppHardeningPresets.setAppOp(entry.packageName, selectedOp, "ignore", uid)) {
                                        revoked += entry.packageName
                                        history.recordAppOp(
                                            packageName = entry.packageName,
                                            appLabel = entry.label,
                                            userId = uid,
                                            opName = selectedOp,
                                            previousMode = entry.mode,
                                            newMode = "ignore",
                                        )
                                    }
                                }
                                entries = entries?.filterNot { it.packageName in revoked }
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text(stringResource(I18nR.string.apps_audit_revoke)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRevokeAll = false }) {
                    Text(stringResource(I18nR.string.hc_cancel))
                }
            },
        )
    }
}
