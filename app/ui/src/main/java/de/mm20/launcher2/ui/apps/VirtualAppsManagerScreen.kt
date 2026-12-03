package de.mm20.launcher2.ui.apps

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.appmanagement.cloner.CloneInstance
import de.mm20.launcher2.appmanagement.cloner.MultiInstanceManager
import de.mm20.launcher2.ui.component.telosTechCard
import de.mm20.launcher2.ui.component.TelosCyber
import kotlinx.coroutines.launch

@Composable
fun VirtualAppsManagerScreen() {
    val context = LocalContext.current
    val manager = remember { MultiInstanceManager(context) }
    val scope = rememberCoroutineScope()

    var instances by remember { mutableStateOf<List<CloneInstance>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        instances = manager.getClonedInstances()
        isLoading = false
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Virtual Apps (Cloned)", style = MaterialTheme.typography.headlineMedium)

        Spacer(modifier = Modifier.height(16.dp))

        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        } else if (instances.isEmpty()) {
            Text("No cloned apps found.")
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(instances) { instance ->
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).telosTechCard(borderColor = TelosCyber.NeonCyan)) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(instance.label.toString(), style = MaterialTheme.typography.bodyLarge)
                                Text("Engine: ${instance.engineName}", style = MaterialTheme.typography.bodySmall)
                            }
                            Button(onClick = {
                                manager.launchClone(instance)
                            }) {
                                Text("Launch")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(onClick = {
                                scope.launch {
                                    if (manager.removeClone(instance)) {
                                        instances = manager.getClonedInstances()
                                    }
                                }
                            }) {
                                Text("Remove")
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                scope.launch {
                    manager.createClone("com.android.settings")
                    instances = manager.getClonedInstances()
                }
            },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("Create Clone (Test)")
        }
    }
}
