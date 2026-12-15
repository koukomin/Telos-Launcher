package de.mm20.launcher2.ui.comms

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.comms.PhoneNumbers
import de.mm20.launcher2.comms.model.CallLogEntry
import de.mm20.launcher2.comms.model.DialerContact
import de.mm20.launcher2.comms.repository.CallLogRepository
import de.mm20.launcher2.comms.repository.ContactDirectoryRepository
import de.mm20.launcher2.comms.repository.SpamRepository
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.preferences.comms.CommsSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import kotlinx.coroutines.withContext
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

