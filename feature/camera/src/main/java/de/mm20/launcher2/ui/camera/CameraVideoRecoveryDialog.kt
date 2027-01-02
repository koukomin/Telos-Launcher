package de.mm20.launcher2.ui.camera

import de.mm20.launcher2.services.camera.CameraVideoRecoveryStore

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.virtualAppPopup
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

@Composable
internal fun CameraVideoRecoveryDialog(store: CameraVideoRecoveryStore, onCountChanged: (Int) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf(emptyList<File>()) }
    var selectedPath by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    suspend fun reload() {
        files = withContext(Dispatchers.IO) { store.entries() }
        onCountChanged(files.size)
    }

    val destination = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri ->
        val path = selectedPath
        selectedPath = null
        if (uri != null && path != null) scope.launch {
            saving = true
            failed = false
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    store.save(File(path)) {
                        context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Unable to open destination")
                    }
                }
            }
            failed = result.isFailure
            reload()
            saving = false
        }
    }
    LaunchedEffect(store) { reload() }

    TelosDialog(
        scrollableBody = false,
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = virtualAppPopup(),
        title = { Text(stringResource(I18nR.string.hc_export_failed) + " · " + stringResource(I18nR.string.camera_mode_video)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (failed) item { Text(stringResource(I18nR.string.hc_failed_try_again), color = MaterialTheme.colorScheme.error) }
                items(files, key = { it.absolutePath }) { file ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(DateFormat.getDateTimeInstance().format(Date(file.lastModified())), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = {
                            selectedPath = file.absolutePath
                            runCatching { destination.launch(file.name) }.onFailure { selectedPath = null; failed = true }
                        }, enabled = !saving) { Text(stringResource(I18nR.string.hc_save)) }
                        TextButton(onClick = {
                            scope.launch {
                                saving = true
                                failed = !withContext(Dispatchers.IO) { store.delete(file) }
                                reload()
                                saving = false
                            }
                        }, enabled = !saving) { Text(stringResource(I18nR.string.hc_delete)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(I18nR.string.hc_close)) } },
    )
}
