package de.mm20.launcher2.ui.comms
import de.mm20.launcher2.i18n.R as I18nR

import android.provider.ContactsContract
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.comms.search.TelosSearch
import de.mm20.launcher2.ui.component.SearchEmptyState
import de.mm20.launcher2.ui.component.TelosSearchBar
import de.mm20.launcher2.ui.component.preferences.PreferenceScreen
import de.mm20.launcher2.ui.locals.LocalBackStack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data object ContactGroupsRoute : NavKey

data class ContactGroup(val id: Long, val title: String, val count: Int)

private data class GroupMember(val contactId: Long, val name: String)

@Composable
fun ContactGroupsScreen() {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val contactsTask = backStack.firstOrNull() == de.mm20.launcher2.ui.contacts.TelosContactsRoute
    val visibleIds = if (contactsTask) {
        val contactsVm: ContactsViewModel = viewModel()
        val contacts by contactsVm.contacts.collectAsStateWithLifecycle()
        remember(contacts) { contacts.mapTo(mutableSetOf()) { it.id } }
    } else emptySet()
    val groups = produceState(emptyList<ContactGroup>()) {
        value = withContext(Dispatchers.IO) {
            val out = mutableListOf<ContactGroup>()
            runCatching {
                // SUMMARY_COUNT only exists in the summary view of the groups table
                context.contentResolver.query(
                    ContactsContract.Groups.CONTENT_SUMMARY_URI,
                    arrayOf(
                        ContactsContract.Groups._ID,
                        ContactsContract.Groups.TITLE,
                        ContactsContract.Groups.SUMMARY_COUNT,
                    ),
                    "${ContactsContract.Groups.DELETED}=0 AND ${ContactsContract.Groups.GROUP_VISIBLE}=1",
                    null,
                    "${ContactsContract.Groups.TITLE} ASC",
                )?.use { c ->
                    val idCol = c.getColumnIndex(ContactsContract.Groups._ID)
                    val titleCol = c.getColumnIndex(ContactsContract.Groups.TITLE)
                    val countCol = c.getColumnIndex(ContactsContract.Groups.SUMMARY_COUNT)
                    while (c.moveToNext()) {
                        out += ContactGroup(
                            c.getLong(idCol),
                            c.getString(titleCol).orEmpty(),
                            if (countCol >= 0) c.getInt(countCol) else 0,
                        )
                    }
                }
            }
            out
        }
    }
    var groupQuery by rememberSaveable { mutableStateOf("") }
    var expandedGroup by rememberSaveable { mutableStateOf(-1L) }
    val members = key(expandedGroup) {
        produceState(emptyList<GroupMember>()) {
            value = if (expandedGroup < 0) emptyList() else withContext(Dispatchers.IO) {
                val out = linkedMapOf<Long, GroupMember>()
                runCatching {
                    context.contentResolver.query(
                        ContactsContract.Data.CONTENT_URI,
                        arrayOf(
                            ContactsContract.Data.CONTACT_ID,
                            ContactsContract.Data.DISPLAY_NAME,
                        ),
                        "${ContactsContract.Data.MIMETYPE}=? AND " +
                            "${ContactsContract.CommonDataKinds.GroupMembership.GROUP_ROW_ID}=?",
                        arrayOf(
                            ContactsContract.CommonDataKinds.GroupMembership.CONTENT_ITEM_TYPE,
                            expandedGroup.toString(),
                        ),
                        "${ContactsContract.Data.DISPLAY_NAME} COLLATE LOCALIZED ASC",
                    )?.use { c ->
                        while (c.moveToNext()) {
                            val id = c.getLong(0)
                            if (id !in out) out[id] = GroupMember(id, c.getString(1).orEmpty())
                        }
                    }
                }
                out.values.toList()
            }
        }
    }
    val shownMembers = if (contactsTask) members.value.filter { it.contactId in visibleIds } else members.value
    val shownGroups = TelosSearch.filter(groups.value, groupQuery) { listOf(it.title) }
    PreferenceScreen(title = { Text(stringResource(I18nR.string.hc_groups)) }) {
        if (groups.value.isNotEmpty()) {
            item { TelosSearchBar(groupQuery, { groupQuery = it }, stringResource(I18nR.string.tsp_search_groups)) }
            if (shownGroups.isEmpty() && groupQuery.isNotBlank()) item { SearchEmptyState(groupQuery) }
        }
        if (groups.value.isEmpty()) {
            item { Text(stringResource(I18nR.string.hc_no_contact_groups_on_this_device), modifier = Modifier.padding(16.dp)) }
        }
        shownGroups.forEach { group ->
            item(key = "group-${group.id}") {
                ListItem(
                    headlineContent = {
                        Text(group.title.ifBlank { stringResource(I18nR.string.au_phonea_untitled_group) })
                    },
                    supportingContent = if (!contactsTask) {
                        { Text(pluralStringResource(I18nR.plurals.au_phonea_group_contacts, group.count, group.count)) }
                    } else null,
                    modifier = Modifier.clickable {
                        expandedGroup = if (expandedGroup == group.id) -1L else group.id
                    },
                )
            }
            if (expandedGroup == group.id) {
                if (shownMembers.isEmpty()) {
                    item(key = "group-${group.id}-empty") {
                        Text(
                            stringResource(I18nR.string.au_phonea_group_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 32.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                        )
                    }
                }
                shownMembers.forEach { member ->
                    item(key = "group-${group.id}-member-${member.contactId}") {
                        ListItem(
                            headlineContent = { Text(member.name) },
                            modifier = Modifier
                                .padding(start = 16.dp)
                                .clickable { backStack.add(ContactDetailsRoute(contactId = member.contactId)) },
                        )
                    }
                }
            }
        }
    }
}
