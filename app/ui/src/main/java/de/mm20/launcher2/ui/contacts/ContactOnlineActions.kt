package de.mm20.launcher2.ui.contacts

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import de.mm20.launcher2.comms.model.DialerContact
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ktx.tryStartActivity
import de.mm20.launcher2.ui.comms.ContactActions
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.virtualAppPopup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

internal enum class ContactSearchSource(val site: String? = null) {
    Web, Images, LinkedIn("linkedin.com"), Facebook("facebook.com"), Instagram("instagram.com"),
}

internal fun contactSearchUri(query: String, source: ContactSearchSource): Uri = Uri.Builder()
    .scheme("https").authority("www.google.com").appendPath("search")
    .appendQueryParameter("q", query.trim() + source.site?.let { " site:$it" }.orEmpty())
    .apply { if (source == ContactSearchSource.Images) appendQueryParameter("tbm", "isch") }
    .build()

@Composable
internal fun ContactLookupDialog(contact: DialerContact, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Keep it editable and transient. Only a provider button sends the visible query to the browser.
    var query by remember(contact.id) { mutableStateOf(contact.displayName.take(200)) }
    var pendingPhoto by remember(contact.id) { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    val contactLookup by produceState<Uri?>(null, contact.id) {
        value = attemptContactIo {
            withContext(Dispatchers.IO) {
                ContactsContract.Contacts.getLookupUri(context.contentResolver,
                    ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contact.id))
            }
        }
    }

    fun setPhoto(uri: Uri) {
        val lookup = contactLookup ?: return
        busy = true
        scope.launch {
            val success = attemptContactIo { withContext(Dispatchers.IO) { saveContactPhoto(context, contact.id, lookup, uri) } } == true
            busy = false
            if (success) pendingPhoto = null
            Toast.makeText(context, if (success) I18nR.string.hc_done else I18nR.string.au_phonea_action_failed, Toast.LENGTH_SHORT).show()
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        busy = false
        if (granted) pendingPhoto?.let(::setPhoto)
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        pendingPhoto = it
    }

    AlertDialog(
        containerColor = virtualAppPopup(),
        onDismissRequest = { if (!busy) onDismiss() },
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.hc_search_online)) } },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(200) },
                    label = { Text(stringResource(I18nR.string.hc_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                for (source in ContactSearchSource.entries) {
                    val label = when (source) {
                        ContactSearchSource.Web -> "Google"
                        ContactSearchSource.Images -> "Google · " + stringResource(I18nR.string.file_type_image)
                        else -> source.name
                    }
                    TextButton(
                        enabled = !busy && query.isNotBlank(),
                        onClick = {
                            if (!context.tryStartActivity(Intent(Intent.ACTION_VIEW, contactSearchUri(query, source)))) {
                                Toast.makeText(context, I18nR.string.au_phonea_action_failed, Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) { Text(label) }
                }
                TextButton(enabled = !busy, onClick = { ContactActions.edit(context, contact.id) }) {
                    Text(stringResource(I18nR.string.hc_edit))
                }
                TextButton(enabled = !busy, onClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text(stringResource(I18nR.string.pdft_choose_image)) }
                pendingPhoto?.let { uri ->
                    AsyncImage(
                        model = uri,
                        contentDescription = stringResource(I18nR.string.file_type_image),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 144.dp),
                    )
                    TextButton(enabled = !busy && contactLookup != null, onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
                            PackageManager.PERMISSION_GRANTED) setPhoto(uri)
                        else {
                            busy = true
                            permission.launch(Manifest.permission.WRITE_CONTACTS)
                        }
                    }) { Text(stringResource(I18nR.string.hc_save)) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(I18nR.string.hc_done)) }
        },
    )
}

private fun saveContactPhoto(context: Context, contactId: Long, lookup: Uri, photo: Uri): Boolean {
    if (photo.scheme != "content" || contactId <= 0) return false
    val resolver = context.contentResolver
    val maxBytes = 12 * 1024 * 1024
    val bytes = resolver.openInputStream(photo)?.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (out.size() + count > maxBytes) return false
            out.write(buffer, 0, count)
        }
        out.toByteArray()
    } ?: return false
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
        bounds.outWidth.toLong() * bounds.outHeight > 40_000_000L) return false

    val current = ContactsContract.Contacts.lookupContact(resolver, lookup) ?: return false
    if (ContentUris.parseId(current) != contactId) return false
    // Linked contacts have several raw/account rows. The system editor lets the user pick
    // the right account rather than guessing which row should receive the photo.
    val raw = resolver.query(
        ContactsContract.RawContacts.CONTENT_URI,
        arrayOf(ContactsContract.RawContacts._ID),
        "${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0",
        arrayOf(contactId.toString()),
        null,
    )?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val id = cursor.getLong(0)
        id.takeUnless { cursor.moveToNext() }
    } ?: return false
    val target = Uri.withAppendedPath(
        ContentUris.withAppendedId(ContactsContract.RawContacts.CONTENT_URI, raw),
        ContactsContract.RawContacts.DisplayPhoto.CONTENT_DIRECTORY,
    )
    val file = resolver.openAssetFileDescriptor(target, "rw") ?: return false
    file.use { descriptor -> descriptor.createOutputStream().use { it.write(bytes) } }
    return true
}
