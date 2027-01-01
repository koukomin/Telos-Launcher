package de.mm20.launcher2.ui.apps

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.appmanagement.cloner.CloneInstance
import de.mm20.launcher2.appmanagement.cloner.MultiInstanceManager
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.telosAccentFor
import de.mm20.launcher2.ui.component.scaffold.LocalTelosChromeOwner
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VirtualAppsManagerScreen() {
    val context = LocalContext.current
    val manager = remember { MultiInstanceManager(context) }
    val scope = rememberCoroutineScope()
    val hasParentChrome = LocalTelosChromeOwner.current

    var instances by remember { mutableStateOf<List<CloneInstance>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var showAppPicker by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        instances = manager.getClonedInstances()
        isLoading = false
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        if (!hasParentChrome) {
            Text(
                stringResource(I18nR.string.telos_apps_tab_virtual_apps),
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        } else if (instances.isEmpty()) {
            Text(
                stringResource(I18nR.string.telos_cloned_apps_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(instances, key = { "${it.packageName}_${it.userId}" }) { instance ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .telosTechCard(borderColor = telosAccentFor(0)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        instance.label.toString(),
                                        style = MaterialTheme.typography.bodyLarge,
                                    )
                                    Text(
                                        stringResource(
                                            I18nR.string.telos_cloned_apps_engine,
                                            instance.engineName,
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            FlowRow(
                                modifier = Modifier.align(Alignment.End),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Button(onClick = { manager.launchClone(instance) }) {
                                    Text(stringResource(I18nR.string.telos_cloned_apps_launch))
                                }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            if (manager.removeClone(instance)) {
                                                instances = manager.getClonedInstances()
                                            }
                                        }
                                    },
                                ) {
                                    Text(stringResource(I18nR.string.telos_cloned_apps_remove))
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = { showAppPicker = true },
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .heightIn(min = 48.dp),
        ) {
            Text(stringResource(I18nR.string.telos_cloned_apps_create))
        }
    }

    if (showAppPicker) {
        CloneAppPickerDialog(
            onDismiss = { showAppPicker = false },
            onSelect = { packageName ->
                showAppPicker = false
                scope.launch {
                    manager.createClone(packageName)
                    instances = manager.getClonedInstances()
                }
            },
        )
    }
}

@Composable
private fun CloneAppPickerDialog(
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            runCatching {
                val pm = context.packageManager
                pm.getInstalledApplications(PackageManager.GET_META_DATA)
                    .filter { (it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 && it.packageName != context.packageName }
                    .map { it.packageName to pm.getApplicationLabel(it).toString() }
                    .sortedBy { it.second.lowercase() }
            }.getOrDefault(emptyList())
        }
        loading = false
    }

    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter { (pkg, label) ->
            label.contains(query, ignoreCase = true) || pkg.contains(query, ignoreCase = true)
        }
    }

    AlertDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = onDismiss,
        title = { Text(stringResource(I18nR.string.telos_cloned_apps_create)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(stringResource(I18nR.string.hc_search)) },
                )
                if (loading) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        items(filtered, key = { it.first }) { (pkg, label) ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(pkg) }
                                    .padding(vertical = 10.dp, horizontal = 8.dp),
                            ) {
                                Text(label, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    pkg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(I18nR.string.hc_cancel))
            }
        },
    )
}
