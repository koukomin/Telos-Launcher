package de.mm20.launcher2.ui.component

import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import de.mm20.launcher2.compat.ShizukuBridge

/** Refresh surfaces after late binder delivery, authorization changes or server death. */
@Composable
fun PrivilegedConnectionEffect(onChanged: () -> Unit) {
    val current by rememberUpdatedState(onChanged)
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) {
        val unregister = ShizukuBridge.registerConnectionListeners { scope.launch { current() } }
        onDispose { unregister() }
    }
}
