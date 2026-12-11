package de.mm20.launcher2.ui.contacts

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import de.mm20.launcher2.comms.model.DialerContact
import de.mm20.launcher2.comms.search.TelosSearch
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface ContactLabelEdit {
    data object Create : ContactLabelEdit
    data class Rename(val label: ContactLabel, val name: String) : ContactLabelEdit
    data class Delete(val label: ContactLabel, val name: String) : ContactLabelEdit
    data class AddMember(val label: ContactLabel, val members: Set<Long>) : ContactLabelEdit
    data class RemoveMember(val label: ContactLabel, val id: Long, val name: String) : ContactLabelEdit
}

@Composable
internal fun ContactLabelDialog(
    action: ContactLabelEdit,
    contacts: List<DialerContact>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val labels = remember(context) { ContactLabels(context.contentResolver) }
    val accounts by produceState(emptyList<LabelAccount>(), action) {
        if (action == ContactLabelEdit.Create) value = attemptContactIo { withContext(Dispatchers.IO) { labels.accounts() } }.orEmpty()
    }
    val eligible by produceState(emptySet<Long>(), action) {
        if (action is ContactLabelEdit.AddMember) {
            value = attemptContactIo { withContext(Dispatchers.IO) { labels.eligibleContacts(action.label) } }.orEmpty()
        }
    }
    var account by remember { mutableStateOf(LabelAccount(null, null, null)) }
    var title by remember { mutableStateOf((action as? ContactLabelEdit.Rename)?.name.orEmpty()) }
    var query by remember { mutableStateOf("") }
    var memberId by remember { mutableStateOf<Long?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val canSave = when (action) {
        ContactLabelEdit.Create -> title.isNotBlank() && account in accounts
        is ContactLabelEdit.Rename -> title.isNotBlank()
        is ContactLabelEdit.AddMember -> memberId != null && contacts.any { it.id == memberId }
        is ContactLabelEdit.RemoveMember -> contacts.any { it.id == action.id }
        is ContactLabelEdit.Delete -> true
    }

    fun save() {
        if (!canSave) { busy = false; return }
        scope.launch {
            val ok = attemptContactIo {
                withContext(Dispatchers.IO) {
                    when (action) {
                        ContactLabelEdit.Create -> labels.create(account, title)
                        is ContactLabelEdit.Delete -> labels.update(action.label, null)
                        is ContactLabelEdit.Rename -> labels.update(action.label, title)
                        is ContactLabelEdit.AddMember -> memberId?.let { labels.setMember(action.label, it, true) } == true
                        is ContactLabelEdit.RemoveMember -> labels.setMember(action.label, action.id, false)
                    }
                }
            } == true
            busy = false
            failed = !ok
            if (ok) onSaved()
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) save() else { failed = true; busy = false }
    }
    val heading = when (action) {
        ContactLabelEdit.Create, is ContactLabelEdit.AddMember -> I18nR.string.hc_add
        is ContactLabelEdit.Rename -> I18nR.string.hc_rename
        is ContactLabelEdit.Delete -> I18nR.string.hc_delete
        is ContactLabelEdit.RemoveMember -> I18nR.string.hc_remove
    }
    AlertDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = { if (!busy) onDismiss() },
        title = { TelosCyberHeading { Text(stringResource(heading)) } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (action) {
                    ContactLabelEdit.Create, is ContactLabelEdit.Rename -> OutlinedTextField(
                        title, { title = it.take(120) }, enabled = !busy, singleLine = true,
                        label = { Text(stringResource(I18nR.string.hc_groups)) }, modifier = Modifier.fillMaxWidth(),
                    )
                    is ContactLabelEdit.Delete -> Text(action.name)
                    is ContactLabelEdit.RemoveMember -> Text(action.name)
                    is ContactLabelEdit.AddMember -> {
                        OutlinedTextField(query, { query = it.take(120) }, enabled = !busy, singleLine = true,
                            label = { Text(stringResource(I18nR.string.hc_search)) })
                        val candidates = TelosSearch.filter(
                            contacts.filter { it.id in eligible && it.id !in action.members }, query,
                        ) { listOf(it.displayName) + it.phoneNumbers + it.emails }
                        if (candidates.isEmpty()) Text(stringResource(I18nR.string.au_phonea_group_empty))
                        LazyColumn(Modifier.heightIn(max = 220.dp)) {
                            items(candidates, key = { it.id }) { contact ->
                                TextButton(enabled = !busy, onClick = { memberId = contact.id }) {
                                    RadioButton(selected = memberId == contact.id, onClick = null)
                                    Text(contact.displayName)
                                }
                            }
                        }
                    }
                }
                if (action == ContactLabelEdit.Create) {
                    LazyColumn(Modifier.heightIn(max = 180.dp)) {
                        items(accounts) { option ->
                            TextButton(enabled = !busy, onClick = { account = option }) {
                                RadioButton(selected = option == account, onClick = null)
                                Text(option.name ?: stringResource(I18nR.string.contacts_account_device))
                            }
                        }
                    }
                }
                if (failed) Text(stringResource(I18nR.string.au_phonea_action_failed))
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && canSave, onClick = {
                failed = false
                busy = true
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
                    PackageManager.PERMISSION_GRANTED) save() else permission.launch(Manifest.permission.WRITE_CONTACTS)
            }) { Text(stringResource(if (action is ContactLabelEdit.Delete || action is ContactLabelEdit.RemoveMember) heading else I18nR.string.hc_save)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) }
        },
    )
}
