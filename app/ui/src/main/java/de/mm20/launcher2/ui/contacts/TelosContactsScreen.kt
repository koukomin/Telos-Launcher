package de.mm20.launcher2.ui.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.comms.repository.ContactDirectoryRepository
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.store.catalog.RecommendedCategory
import de.mm20.launcher2.ui.common.microg.MicroGCheckHelper
import de.mm20.launcher2.ui.store.StoreDashboardRoute
import de.mm20.launcher2.ui.comms.ContactGroupsRoute
import de.mm20.launcher2.ui.comms.ContactsScreen
import de.mm20.launcher2.ui.comms.ContactsViewModel
import de.mm20.launcher2.ui.comms.DuplicateContactsRoute
import de.mm20.launcher2.ui.component.AuthGate
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.VirtualAppWindow
import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.locals.LocalBackStack
import de.mm20.launcher2.ui.settings.applock.AppLockSettingsScreenVM
import de.mm20.launcher2.ui.settings.contacts.ContactsSettingsRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
data object TelosContactsRoute : NavKey

/** Scope the existing Contacts lock to the whole standalone navigation stack. */
@Composable
internal fun ContactsTaskGate(content: @Composable () -> Unit) {
    val backStack = LocalBackStack.current
    if (backStack.firstOrNull() != TelosContactsRoute) {
        content()
        return
    }
    val lockVm: AppLockSettingsScreenVM = viewModel()
    val locked by lockVm.lockedVirtualApps.collectAsStateWithLifecycle()
    if (locked == null) return
    val isLocked = locked?.contains("contacts") == true
    var unlocked by de.mm20.launcher2.ui.component.rememberVirtualAppUnlocked(isLocked)
    AuthGate(
        enabled = isLocked,
        title = stringResource(I18nR.string.preference_search_contacts),
        unlocked = unlocked,
        onUnlocked = { unlocked = true },
        onCancelled = { backStack.clear() },
        content = content,
    )
}

@Composable
internal fun TelosContactsScreen() {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val contactsVm: ContactsViewModel = viewModel()
    val visibleContacts by contactsVm.contacts.collectAsStateWithLifecycle()
    val repository: ContactDirectoryRepository = koinInject()
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    var waitingForPermission by remember { mutableStateOf(false) }

    fun importSelected(uri: Uri) {
        pendingImport = null
        scope.launch {
            val count = attemptContactIo {
                val text = withContext(Dispatchers.IO) { readContactImport(context, uri) }
                repository.importVcf(text)
            }
            val message = if (count != null && count > 0) context.getString(I18nR.string.hc_imported_contacts, count)
            else context.getString(I18nR.string.au_phonea_action_failed)
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    val importPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        waitingForPermission = false
        if (granted) pendingImport?.let(::importSelected) else pendingImport = null
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingImport = uri
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-vcard")) { uri ->
        if (uri != null && visibleContacts.isNotEmpty()) {
            val snapshot = visibleContacts.toList()
            scope.launch {
                val success = attemptContactIo {
                    withContext(Dispatchers.IO) {
                        check(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                            PackageManager.PERMISSION_GRANTED)
                        exportContactCards(context, uri, snapshot.map { it.id })
                    }
                } != null
                Toast.makeText(context, if (success) I18nR.string.hc_done else I18nR.string.hc_export_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    VirtualAppWindow {
        Column(Modifier.fillMaxSize()) {
            androidx.compose.material3.ListItem(
                colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = virtualAppPopup()),
                headlineContent = { TelosCyberHeading { Text(stringResource(I18nR.string.preference_search_contacts)) } },
                leadingContent = {
                    IconButton(onClick = { backStack.removeLastOrNull() }) {
                        Icon(painterResource(BaseR.drawable.arrow_back_24px), stringResource(I18nR.string.hc_back))
                    }
                },
                trailingContent = {
                    IconButton(onClick = { menu = true }) {
                        Icon(painterResource(BaseR.drawable.more_vert_24px), stringResource(I18nR.string.hc_more))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = virtualAppPopup()) {
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.ermis_google_sign_in)) },
                            onClick = {
                                menu = false
                                if (!MicroGCheckHelper.addGoogleAccount(context)) {
                                    backStack.add(StoreDashboardRoute(recommendedCategory = RecommendedCategory.Tools))
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.hc_groups)) },
                            onClick = { menu = false; backStack.add(ContactGroupsRoute) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.hc_duplicate_contacts)) },
                            onClick = { menu = false; backStack.add(DuplicateContactsRoute) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.hc_import_vcard)) },
                            onClick = {
                                menu = false
                                importPicker.launch(arrayOf("text/x-vcard", "text/vcard", "text/plain"))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.hc_export)) },
                            enabled = visibleContacts.isNotEmpty(),
                            onClick = { menu = false; exportPicker.launch("contacts.vcf") },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.telos_trash_title)) },
                            onClick = { menu = false; backStack.add(ContactTrashRoute) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.hc_settings)) },
                            onClick = { menu = false; backStack.add(ContactsSettingsRoute) },
                        )
                    }
                },
            )
            androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                ContactsScreen(standalone = true)
            }
        }
    }

    pendingImport?.let { uri ->
        AlertDialog(
            containerColor = virtualAppPopup(),
            onDismissRequest = { if (!waitingForPermission) pendingImport = null },
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.hc_import_vcard)) } },
            text = { Text(stringResource(I18nR.string.hc_add_contacts_from_a_vcf_file)) },
            confirmButton = {
                TextButton(enabled = !waitingForPermission, onClick = {
                    if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
                        PackageManager.PERMISSION_GRANTED) importSelected(uri)
                    else {
                        waitingForPermission = true
                        importPermission.launch(Manifest.permission.WRITE_CONTACTS)
                    }
                }) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(enabled = !waitingForPermission, onClick = { pendingImport = null }) {
                    Text(stringResource(I18nR.string.hc_cancel))
                }
            },
        )
    }
}

private fun readContactImport(context: Context, uri: Uri): String {
    val maxChars = MAX_CONTACT_TRANSFER
    return requireNotNull(context.contentResolver.openInputStream(uri)).bufferedReader().use { reader ->
        val chars = CharArray(8192)
        buildString {
            while (true) {
                val count = reader.read(chars)
                if (count < 0) break
                require(length + count <= maxChars)
                append(chars, 0, count)
            }
        }
    }
}

internal suspend fun <T> attemptContactIo(action: suspend () -> T): T? = try {
    action()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}
