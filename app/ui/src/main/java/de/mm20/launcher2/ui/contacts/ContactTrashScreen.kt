package de.mm20.launcher2.ui.contacts

import android.Manifest
import android.content.pm.PackageManager
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.comms.privacy.HiddenContacts
import de.mm20.launcher2.comms.privacy.PrivacySession
import de.mm20.launcher2.comms.repository.ContactDirectoryRepository
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.preferences.comms.CommsSettings
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data object ContactTrashRoute : NavKey

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ContactTrashScreen() {
    val googleContacts = "Google Contacts"
    val context = LocalContext.current
    val browser = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val importer: ContactDirectoryRepository = koinInject()
    val settings: CommsSettings = koinInject()
    val unlocked by PrivacySession.hiderUnlocked.collectAsStateWithLifecycle()
    val hidden by settings.hiddenNumbers.collectAsStateWithLifecycle(initialValue = null)
    val hide by settings.hideFromContacts.collectAsStateWithLifecycle(initialValue = null)
    var refresh by remember { mutableStateOf(0) }
    var request by remember { mutableStateOf<Pair<TrashContact, Boolean>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { refresh++ }
    val canRead = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
        PackageManager.PERMISSION_GRANTED
    val trash by produceState<List<TrashContact>?>(null, refresh, canRead) {
        value = if (canRead) attemptContactIo { ContactTrash.list(context) } else emptyList()
    }
    val shown = if (hidden == null || hide == null || !canRead) emptyList() else trash.orEmpty().filter { item ->
        hide == false || unlocked || item.phones.none { HiddenContacts.matches(it, hidden.orEmpty()) }
    }

    fun execute() {
        val (item, restore) = request ?: return
        if (shown.none { it.token == item.token }) { busy = false; request = null; return }
        scope.launch {
            val ok = attemptContactIo {
                if (restore) ContactTrash.restore(context, item.token, importer)
                else ContactTrash.discard(context, item.token)
            } == true
            busy = false
            failed = !ok
            request = null
            refresh++
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) execute() else { busy = false; failed = true; request = null }
    }
    PreferenceScreen(title = { Text(stringResource(I18nR.string.telos_trash_title)) }) {
        item {
            TextButton(onClick = {
                failed = runCatching { browser.openUri("https://contacts.google.com/trash") }.isFailure
            }) {
                Text(googleContacts)
            }
        }
        if (failed) item {
            Text(stringResource(I18nR.string.au_phonea_action_failed), modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (shown.isEmpty() && trash != null) item {
            Text(stringResource(I18nR.string.telos_trash_empty), modifier = Modifier.padding(16.dp))
        }
        items(shown, key = { it.token }) { entry ->
            ListItem(
                headlineContent = { Text(entry.displayName) },
                supportingContent = {
                    Column {
                        Text(stringResource(
                            I18nR.string.telos_trash_expires,
                            DateUtils.formatDateTime(context, entry.expiresAt, DateUtils.FORMAT_SHOW_DATE),
                        ))
                        FlowRow {
                            TextButton(enabled = !busy, onClick = { request = entry to true }) {
                                Text(stringResource(I18nR.string.hc_restore))
                            }
                            TextButton(enabled = !busy, onClick = { request = entry to false }) {
                                Text(stringResource(I18nR.string.hc_delete))
                            }
                        }
                    }
                },
            )
        }
    }

    val pending = request?.takeIf { (item, _) -> shown.any { it.token == item.token } }
    pending?.let { (entry, restore) ->
        val action = if (restore) I18nR.string.hc_restore else I18nR.string.telos_trash_permanent
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { if (!busy) request = null },
            title = { TelosCyberHeading { Text(stringResource(action)) } },
            text = {
                Text(if (restore) entry.displayName else entry.displayName + "\n" +
                    stringResource(I18nR.string.telos_trash_permanent_warning))
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    failed = false
                    if (restore && ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) !=
                        PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.WRITE_CONTACTS)
                    else execute()
                }) { Text(stringResource(action)) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { request = null }) {
                    Text(stringResource(I18nR.string.hc_cancel))
                }
            },
        )
    }
}
