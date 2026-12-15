package de.mm20.launcher2.ui.comms

import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.produceState
import android.content.Intent
import android.net.Uri
import android.telephony.PhoneNumberUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.comms.PhoneNumbers
import de.mm20.launcher2.comms.intent.MessengerIntentUtils
import de.mm20.launcher2.comms.model.CallLogEntry
import de.mm20.launcher2.comms.model.DialerContact
import de.mm20.launcher2.comms.repository.CallLogRepository
import de.mm20.launcher2.comms.repository.ContactDirectoryRepository
import de.mm20.launcher2.comms.repository.SpamRepository
import de.mm20.launcher2.ktx.tryStartActivity
import de.mm20.launcher2.preferences.comms.CommsSettings
import de.mm20.launcher2.ui.R
import de.mm20.launcher2.ui.locals.LocalBackStack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

@Serializable
data class ContactDetailsRoute(
    val contactId: Long = -1L,
    val phoneNumber: String = "",
) : NavKey

internal data class ContactDetailsUi(
    val contact: DialerContact?,
    val recents: List<CallLogEntry>,
    val blockStatus: ContactBlockStatus,
)

class ContactDetailsViewModel : ViewModel(), KoinComponent {
    private val contactDir: ContactDirectoryRepository by inject()
    private val callLog: CallLogRepository by inject()
    private val spam: SpamRepository by inject()
    private val commsSettings: CommsSettings by inject()

    val sim1Color = commsSettings.sim1Color.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "green")
    val sim2Color = commsSettings.sim2Color.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "blue")

    fun setSpeedDial(digit: Int, number: String) {
        commsSettings.setSpeedDial(digit, number)
    }

    val clirPrefix = commsSettings.clirPrefix.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        "",
    )
    val clirEnabled = commsSettings.clirEnabled.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        false,
    )
    val callerNotes = commsSettings.callerNotes.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyMap(),
    )
    val numberDefaultSim = commsSettings.numberDefaultSim.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyMap(),
    )
    val contactDefaultNumbers = commsSettings.contactDefaultNumbers.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyMap(),
    )
    val contactDefaultCallApp = commsSettings.contactDefaultCallApp.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap(),
    )
    val contactDefaultMessageApp = commsSettings.contactDefaultMessageApp.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap(),
    )

    fun setDefaultCallApp(number: String, appId: String?) {
        commsSettings.setContactDefaultCallApp(number, appId)
    }

    fun setDefaultMessageApp(number: String, appId: String?) {
        commsSettings.setContactDefaultMessageApp(number, appId)
    }
    val hiddenNumbers = commsSettings.hiddenNumbers.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyMap(),
    )
    val protectedCallNumbers = commsSettings.protectedCallNumbers.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        emptyMap(),
    )

    /** Bumped after the block list changed so that the blocked state is read again */
    private val blockedTick = MutableStateFlow(0)

    private var cachedKey: Pair<Long, String>? = null
    private var cachedUi: StateFlow<ContactDetailsUi>? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun observeDetails(contactId: Long, phoneNumber: String): StateFlow<ContactDetailsUi> {
        val key = contactId to phoneNumber
        cachedUi?.let { if (cachedKey == key) return it }
        cachedKey = key
        val contactFlow = contactDir.observeContacts().map { list ->
            list.find { it.id == contactId }
                ?: list.find { c ->
                    phoneNumber.isNotEmpty() && c.phoneNumbers.any { PhoneNumbers.match(it, phoneNumber) }
                }
                ?: phoneNumber.takeIf { it.isNotEmpty() }?.let {
                    DialerContact(id = -1L, displayName = it, phoneNumbers = listOf(it))
                }
        }.distinctUntilChanged()

        val recentsFlow = contactFlow.flatMapLatest { contact ->
            val numbers = contact?.phoneNumbers.orEmpty()
            if (numbers.isEmpty()) flowOf(emptyList()) else callLog.observeForNumbers(numbers)
        }
        val blockedFlow = combine(contactFlow, blockedTick) { contact, _ -> contact }.flatMapLatest { contact ->
            val number = contact?.phoneNumbers?.firstOrNull().orEmpty()
            if (number.isEmpty()) flowOf(ContactBlockStatus.Unavailable) else flow {
                emit(ContactBlockStatus.Loading)
                emit(readContactBlockStatus({ spam.isNumberBlocked(number) }) {
                    android.util.Log.e("ContactDetails", "Could not read encrypted block status", it)
                })
            }
        }

        val ui = combine(contactFlow, recentsFlow, blockedFlow) { contact, recents, blocked ->
            ContactDetailsUi(contact, recents, blocked)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            ContactDetailsUi(null, emptyList(), ContactBlockStatus.Loading),
        )
        cachedUi = ui
        return ui
    }

    fun retryBlockStatus() { blockedTick.value += 1 }

    fun dial(context: Context, number: String) {
        if (number.isEmpty()) return
        viewModelScope.launch {
            val simLabel = numberDefaultSim.value[number]
            val handle = de.mm20.launcher2.comms.telephony.TelosDialer.callCapableSims(context)
                .find { it.label == simLabel }?.handle
            de.mm20.launcher2.comms.privacy.CallGuard.place(context, number, handle)
        }
    }

    fun dialSip(context: Context, number: String) {
        if (number.isEmpty()) return
        viewModelScope.launch {
            val ok = de.mm20.launcher2.comms.privacy.CallGuard.placeSip(context, number)
            if (!ok) {
                android.widget.Toast.makeText(
                    context,
                    de.mm20.launcher2.comms.sip.SipDialer.lastFailure
                        .ifBlank { context.getString(I18nR.string.au_phoneb_sip_err_not_connected) },
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    /** [onFailed] runs on the main thread when the contact could not be changed */
    fun setStarred(context: Context, contactId: Long, starred: Boolean, onFailed: () -> Unit) {
        if (contactId < 0) {
            onFailed()
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val values = android.content.ContentValues().apply {
                        put(android.provider.ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
                    }
                    context.contentResolver.update(
                        android.content.ContentUris.withAppendedId(
                            android.provider.ContactsContract.Contacts.CONTENT_URI,
                            contactId,
                        ),
                        values,
                        null,
                        null,
                    ) > 0
                }.getOrDefault(false)
            }
            if (!ok) onFailed()
        }
    }

    fun setHidden(numbers: List<String>, hidden: Boolean) {
        commsSettings.setHiddenNumbers(numbers, hidden)
        if (hidden) de.mm20.launcher2.comms.privacy.PrivacySession.lockHider()
    }

    fun setCallProtected(number: String, protected: Boolean) {
        commsSettings.setProtectedCallNumber(number, protected)
    }

    fun setDefaultNumber(contactId: Long, number: String?) {
        commsSettings.setContactDefaultNumber(contactId.toString(), number)
    }

    fun share(context: Context, contact: DialerContact) {
        de.mm20.launcher2.ui.common.share.ShareActions.shareContactVcard(context, contact.displayName, contact.phoneNumbers, contact.emails)
    }

    fun setNote(number: String, note: String?) {
        commsSettings.setCallerNote(number, note)
    }

    fun setDefaultSim(number: String, sim: String?) {
        commsSettings.setNumberDefaultSim(number, sim)
    }

    fun deleteHistory(numbers: List<String>) {
        viewModelScope.launch { callLog.deleteForNumbers(numbers) }
    }

    fun setBlocked(context: Context, number: String, blocked: Boolean) {
        viewModelScope.launch {
            updateBlockedWithFeedback(context, spam, number, blocked)
            blockedTick.value += 1
        }
    }

    fun moveContactToAccount(contactId: Long, accountName: String?, accountType: String?, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = contactDir.moveContactToAccount(contactId, accountName, accountType)
            onResult(ok)
        }
    }
}

internal fun ChannelChips(
    selected: String,
    options: List<Pair<String, String>>,
    onSelect: (String) -> Unit,
) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        options.forEach { (id, label) ->
            FilterChip(
                selected = selected == id,
                onClick = { onSelect(id) },
                label = { Text(label, maxLines = 1) },
            )
        }
    }
}

@Composable
internal fun MessengerRow(
    label: String,
    icon: Int,
    onChat: () -> Unit,
    onCall: (() -> Unit)?,
    onVideo: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(28.dp),
            tint = Color.Unspecified,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        if (onVideo != null) MessengerButton(BaseR.drawable.videocam_24px, stringResource(I18nR.string.au_phonea_video_call), onVideo)
        if (onCall != null) MessengerButton(BaseR.drawable.call_24px, stringResource(I18nR.string.search_action_call), onCall)
        MessengerButton(BaseR.drawable.rd_ic_messages, stringResource(I18nR.string.search_action_message), onChat)
    }
}

@Composable
internal fun MessengerButton(icon: Int, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(start = 8.dp)
            .size(40.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = description,
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}


/** A visible opt-in and source link instead of a silent, unexplained missing caller result. */
@Composable
internal fun CallerLookupCard(number: String, hidden: Map<String, String>) {
    val settings: CommsSettings = org.koin.compose.koinInject()
    val lookup: de.mm20.launcher2.comms.callerid.CallerLookup = org.koin.compose.koinInject()
    val enabled by settings.onlineCallerLookup.collectAsStateWithLifecycle(false)
    val results by lookup.results.collectAsStateWithLifecycle()
    val key = remember(number) { de.mm20.launcher2.comms.callerid.CallerLookupParser.greekNumber(number) }
    val isHidden = remember(number, hidden) { de.mm20.launcher2.comms.privacy.HiddenContacts.matches(number, hidden) }
    var loading by remember(number) { mutableStateOf(false) }
    val context = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(number, enabled, isHidden) {
        if (enabled && !isHidden && key != null) {
            loading = true
            try {
                // Initial UI defaults are not proof that the number is public or unknown.
                val privacy = settings.snapshot.first()
                val canRead = androidx.core.content.ContextCompat.checkSelfPermission(context,
                    android.Manifest.permission.READ_CONTACTS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                val directory: ContactDirectoryRepository =
                    org.koin.mp.KoinPlatform.getKoin().get()
                val saved = !canRead || try { directory.containsNumber(number) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { true }
                if (canRead && !saved && privacy.onlineCallerLookup &&
                    !de.mm20.launcher2.comms.privacy.HiddenContacts.matches(number, privacy.hiddenNumbers)) lookup.lookup(number)
            } finally { loading = false }
        }
    }
    if (key == null || isHidden) return
    CommsDetailCard {
        de.mm20.launcher2.ui.component.preferences.SwitchPreference(
            title = stringResource(I18nR.string.caller_online_lookup),
            summary = stringResource(I18nR.string.caller_online_disclosure),
            value = enabled, onValueChanged = settings::setOnlineCallerLookup,
        )
        val result = results[key].takeIf { enabled }
        if (loading) androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp))
        else if (result != null) {
            result.suggestedName?.let { Text(stringResource(I18nR.string.caller_suggested_name, it)) }
            if (result.likelySpam) Text(stringResource(I18nR.string.caller_likely_spam), color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { context.tryStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse(result.sourceUrl))) }) {
                Text("white-pages.gr")
            }
        } else if (enabled) Text(stringResource(I18nR.string.shortcut_label_unavailable), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
