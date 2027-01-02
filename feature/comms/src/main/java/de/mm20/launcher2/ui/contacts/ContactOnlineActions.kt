package de.mm20.launcher2.ui.contacts

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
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
import de.mm20.launcher2.ui.component.dialogs.TelosDialog

enum class ContactSearchSource(val site: String? = null) {
    Web, Images, LinkedIn("linkedin.com"), Facebook("facebook.com"), Instagram("instagram.com"),
}

fun contactSearchUri(query: String, source: ContactSearchSource): Uri = Uri.Builder()
    .scheme("https").authority("www.google.com").appendPath("search")
    .appendQueryParameter("q", query.trim() + source.site?.let { " site:$it" }.orEmpty())
    .apply { if (source == ContactSearchSource.Images) appendQueryParameter("tbm", "isch") }
    .build()

@Composable
fun ContactLookupDialog(contact: DialerContact, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Keep it editable and transient. Only a provider button sends the visible query to the browser.
    var query by remember(contact.id) { mutableStateOf(contact.displayName.take(200)) }
    var pendingPhoto by remember(contact.id) { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var matched by remember(contact.id) { mutableStateOf<ContactProfileResult?>(null) }
    var avatar by remember(contact.id) { mutableStateOf<ByteArray?>(null) }
    var profileWrite by remember(contact.id) { mutableStateOf<(() -> Unit)?>(null) }
    val emails = remember(contact.emails) {
        contact.emails.mapNotNull { email -> GravatarContactProfiles.emailHash(email)?.let { it to email } }
            .distinctBy { it.first }
    }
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
        val write = profileWrite
        profileWrite = null
        if (granted) {
            if (write != null) write() else pendingPhoto?.let(::setPhoto)
        }
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        pendingPhoto = it
    }

    fun saveProfile(profile: GravatarContactProfile, photo: Boolean) {
        val lookup = contactLookup ?: return
        val bytes = if (photo) avatar ?: return else null
        val write = {
            busy = true
            scope.launch {
                val saved = attemptContactIo {
                    withContext(Dispatchers.IO) {
                        saveMatchedProfile(context, contact.id, lookup, profile, bytes)
                    }
                } == true
                busy = false
                if (saved && photo) avatar = null
                Toast.makeText(context, if (saved) I18nR.string.hc_done else I18nR.string.au_phonea_action_failed, Toast.LENGTH_SHORT).show()
            }
            Unit
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED) write()
        else {
            busy = true
            profileWrite = write
            permission.launch(Manifest.permission.WRITE_CONTACTS)
        }
    }

    TelosDialog(
        scrollableBody = false,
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
                for ((_, email) in emails) {
                    TextButton(enabled = !busy, onClick = {
                        busy = true
                        matched = null
                        avatar = null
                        scope.launch {
                            val (result, image) = withContext(Dispatchers.IO) {
                                val found = GravatarContactProfiles.lookup(email)
                                val profile = (found as? ContactProfileResult.Matched)?.profile
                                found to profile?.takeIf { contact.photoUri.isNullOrBlank() }
                                    ?.let(GravatarContactProfiles::avatar)
                            }
                            matched = result
                            avatar = image
                            busy = false
                        }
                    }) {
                        Text("${stringResource(I18nR.string.hc_search_online)} · Gravatar\n$email")
                    }
                }
                when (val result = matched) {
                    is ContactProfileResult.Matched -> {
                        val profile = result.profile
                        profile.name?.let { Text(it) }
                        if (contact.company.isNullOrBlank() && contact.jobTitle.isNullOrBlank()) {
                            listOfNotNull(profile.company, profile.role).forEach { Text(it) }
                        }
                        profile.profileUrl?.let { Text(it) }
                        if (profile.profileUrl != null || ((profile.company != null || profile.role != null) &&
                                contact.company.isNullOrBlank() && contact.jobTitle.isNullOrBlank())) {
                            TextButton(enabled = !busy && contactLookup != null, onClick = { saveProfile(profile, false) }) {
                                Text(stringResource(I18nR.string.hc_save))
                            }
                        }
                        val preview by produceState<android.graphics.Bitmap?>(null, avatar) {
                            value = null
                            value = withContext(Dispatchers.IO) {
                                avatar?.takeIf { safePhotoBounds(it, maxPixels = 1_048_576L) }
                                    ?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                            }
                        }
                        val bitmap = preview
                        if (bitmap != null && avatar != null && contact.photoUri.isNullOrBlank()) {
                            Image(bitmap.asImageBitmap(), stringResource(I18nR.string.file_type_image),
                                Modifier.fillMaxWidth().heightIn(max = 144.dp))
                            TextButton(enabled = !busy && contactLookup != null, onClick = { saveProfile(profile, true) }) {
                                Text("${stringResource(I18nR.string.hc_save)} · ${stringResource(I18nR.string.file_type_image)}")
                            }
                        }
                    }
                    ContactProfileResult.Missing -> Text(stringResource(I18nR.string.od_no_results))
                    ContactProfileResult.Unavailable -> Text(stringResource(I18nR.string.shortcut_label_unavailable))
                    null -> Unit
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
