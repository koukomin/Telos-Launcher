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
