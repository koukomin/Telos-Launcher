package de.mm20.launcher2.ui.comms

import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Scaffold
import de.mm20.launcher2.ui.component.virtualAppPopup
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import de.mm20.launcher2.comms.repository.SpamRepository
import de.mm20.launcher2.comms.sms.BlockedMessage
import de.mm20.launcher2.comms.sms.BlockedMessages
import de.mm20.launcher2.comms.sms.SmsSims
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.ui.res.painterResource
import de.mm20.launcher2.ui.component.TelosSearchBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import de.mm20.launcher2.comms.PhoneNumbers
import de.mm20.launcher2.comms.privacy.HiddenContacts
import de.mm20.launcher2.comms.privacy.PrivacySession
import de.mm20.launcher2.comms.sms.SmsConversation
import de.mm20.launcher2.comms.sms.SmsMessage
import de.mm20.launcher2.comms.sms.SmsRole
import de.mm20.launcher2.comms.sms.SmsStore
import de.mm20.launcher2.comms.sms.SmsThreads
import de.mm20.launcher2.preferences.comms.CommsSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import de.mm20.launcher2.comms.sms.ScheduledSmsStore
import de.mm20.launcher2.comms.sms.sendWithRequiredEncryption
import org.koin.compose.koinInject
import java.text.DateFormat
import java.util.Date

/** The kept messages of blocked numbers, and the blocked numbers with a way to unblock them */

@Composable
fun ThreadView(
    conversation: SmsConversation,
    isDefault: Boolean,
    draftSaveFailed: Boolean,
    body: String,
    onBody: (String) -> Unit,
    attachments: List<Uri>,
    onAttachments: (List<Uri>) -> Unit,
    onBack: () -> Unit,
    initialSearchQuery: String = "",
) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val listState = rememberLazyListState()
    var scrollAnchor by remember { mutableStateOf<Pair<Any, Int>?>(null) }
    var scrollAfterReload by remember { mutableStateOf(false) }
    var latestIncomingId by remember(conversation.address) { mutableStateOf<String?>(null) }
    val messageLifecycle = LocalLifecycleOwner.current
    LaunchedEffect(messageLifecycle, context, conversation.address) {
        messageLifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            version++
            de.mm20.launcher2.comms.sms.observeMessageChanges(context).collect { version++ }
        }
    }
    var messages by remember(conversation.address) { mutableStateOf(emptyList<SmsMessage>()) }
    var historyPages by androidx.compose.runtime.saveable.rememberSaveable(conversation.address) { mutableStateOf(1) }
    val smsLimit = historyPageLimit(500, historyPages)
    val mmsLimit = historyPageLimit(200, historyPages)
    var completedPages by remember(conversation.address) { mutableStateOf(0) }
    LaunchedEffect(conversation.threadId) {
        withContext(Dispatchers.IO) { SmsStore.markThreadRead(context, conversation.threadId) }
    }
    LaunchedEffect(version, conversation.threadId, historyPages) {
        val next = withContext(Dispatchers.IO) { SmsThreads.messages(context, conversation, smsLimit, mmsLimit) }
        val newestIncoming = next.lastOrNull { !it.outgoing }?.id
        if (newestIncoming != null && newestIncoming != latestIncomingId) {
            latestIncomingId = newestIncoming
            withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
                SmsStore.markThreadRead(context, conversation.threadId)
            }
        }
        val visibleLast = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        if (scrollAnchor == null && listState.layoutInfo.totalItemsCount > 0 &&
            visibleLast >= listState.layoutInfo.totalItemsCount - 2 && next.size > messages.size) {
            scrollAfterReload = true
        }
        messages = next
        completedPages = historyPages
    }
    var pendingDelete by remember(conversation.address) { mutableStateOf<SmsMessage?>(null) }
    var deleteBusy by remember(conversation.address) { mutableStateOf(false) }
    var deleteFailed by remember(conversation.address) { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val draftRevision = remember { MessageDraftRevision() }
    fun updateBody(value: String) { draftRevision.bodyChanged(); onBody(value) }
    fun updateAttachments(value: List<Uri>) { draftRevision.attachmentsChanged(); onAttachments(value) }
    val sendScope = androidx.compose.runtime.rememberCoroutineScope()
    var searching by remember(conversation.address) { mutableStateOf(initialSearchQuery.isNotBlank()) }
    var threadQuery by remember(conversation.address) { mutableStateOf(initialSearchQuery) }
    var searchingOlder by remember(conversation.address) { mutableStateOf(false) }
    fun closeSearch() {
        searching = false
        searchingOlder = false
        threadQuery = ""
    }
    BackHandler(enabled = searching, onBack = ::closeSearch)
    val shownMessages = messages.filter { !de.mm20.launcher2.comms.sms.EncryptedSms.isHandshake(it.body) }
    val matchingKeys = remember(shownMessages, threadQuery) {
        if (threadQuery.isBlank()) emptyList() else shownMessages.filter {
            de.mm20.launcher2.comms.search.TelosSearch.matches(threadQuery, it.body)
        }.map { it.id + it.date }
    }
    var selectedMatch by remember(conversation.address, threadQuery) { mutableStateOf<String?>(null) }
    var olderSearchKnown by remember(conversation.address) { mutableStateOf<Set<String>>(emptySet()) }
    val hasOlder = hasOlderMessages(
        messages.count { it.id.startsWith("s") }, messages.count { it.id.startsWith("m") }, completedPages,
    )
    var initialScroll by remember(conversation.address) { mutableStateOf(true) }
    fun jumpTo(key: String) {
        val index = shownMessages.indexOfFirst { it.id + it.date == key }
        if (index >= 0) {
            selectedMatch = key
            initialScroll = false
            scrollAfterReload = false
            scrollAnchor = null
            sendScope.launch { listState.scrollToItem(index + if (hasOlder) 1 else 0) }
        }
    }
    fun loadOlder() {
        if (completedPages != historyPages) return
        if (threadQuery.isNotBlank()) {
            olderSearchKnown = matchingKeys.toSet()
            searchingOlder = true
            scrollAnchor = null
        } else {
            val anchor = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key != "older-messages" }
            scrollAnchor = anchor?.let { it.key to -it.offset }
        }
        historyPages = nextHistoryPage(historyPages)
    }
    LaunchedEffect(searchingOlder, completedPages, historyPages, matchingKeys, hasOlder, threadQuery) {
        if (searchingOlder && completedPages == historyPages) {
            val olderMatch = matchingKeys.firstOrNull { it !in olderSearchKnown }
            when {
                threadQuery.isBlank() -> searchingOlder = false
                olderMatch != null -> { searchingOlder = false; jumpTo(olderMatch) }
                !hasOlder -> searchingOlder = false
                else -> historyPages = nextHistoryPage(historyPages)
            }
        }
    }
    LaunchedEffect(threadQuery, matchingKeys, searchingOlder) {
        if (threadQuery.isNotBlank() && !searchingOlder && matchingKeys.isNotEmpty() && selectedMatch !in matchingKeys) {
            jumpTo(matchingKeys.last())
        }
    }
    LaunchedEffect(shownMessages, hasOlder, completedPages) {
        val anchor = scrollAnchor
        if (anchor != null && completedPages == historyPages) {
            val index = shownMessages.indexOfFirst { it.id + it.date == anchor.first }
            if (index >= 0) listState.scrollToItem(index + if (hasOlder) 1 else 0, anchor.second)
            scrollAnchor = null
        } else if ((initialScroll || scrollAfterReload) && shownMessages.isNotEmpty() &&
            (threadQuery.isBlank() || matchingKeys.isEmpty())) {
            listState.scrollToItem(shownMessages.lastIndex + if (hasOlder) 1 else 0)
            initialScroll = false
            scrollAfterReload = false
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { picked ->
        if (picked.isNotEmpty()) updateAttachments(attachments + picked)
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) updateBody(if (body.isBlank()) spoken else "$body $spoken")
    }
    val settings: CommsSettings = koinInject()
    val messageApps by settings.contactDefaultMessageApp.collectAsStateWithLifecycle(emptyMap())
    var delaySend by remember { mutableStateOf(false) }
    val addresses = conversation.address.split(", ").filter { it.isNotBlank() }
    // the SIM that sends (only offered on a phone with two or more active SIMs)
    val sims = remember { SmsSims.active(context) }
    var simId by remember(conversation.address) { mutableStateOf(SmsSims.preselected(context, conversation.address, sims)?.subId ?: -1) }
    val spam: SpamRepository = koinInject()
    var blocked by remember(conversation.address) { mutableStateOf(false) }
    val single = addresses.size == 1
    LaunchedEffect(conversation.address) {
        blocked = single && runCatching { spam.isNumberBlocked(addresses[0]) }.getOrDefault(false)
    }

    pendingDelete?.let { message ->
        AlertDialog(
            onDismissRequest = { if (!deleteBusy) pendingDelete = null },
            containerColor = virtualAppPopup(),
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.comms_delete_message)) } },
            text = { if (deleteFailed) Text(stringResource(I18nR.string.messages_delete_failed), color = MaterialTheme.colorScheme.error) },
            confirmButton = {
                TextButton(enabled = !deleteBusy, onClick = {
                    deleteBusy = true
                    sendScope.launch {
                        val ok = withContext(Dispatchers.IO) { SmsStore.deleteMessage(context, message.id) }
                        version++
                        deleteBusy = false
                        if (ok) pendingDelete = null else deleteFailed = true
                    }
                }) { Text(stringResource(I18nR.string.hc_delete)) }
            },
            dismissButton = {
                TextButton(enabled = !deleteBusy, onClick = { pendingDelete = null }) { Text(stringResource(I18nR.string.hc_cancel)) }
            },
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
    val composerMaxHeight = maxHeight * 0.55f
    Column(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(end = 8.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(painterResource(BaseR.drawable.arrow_back_24px), contentDescription = stringResource(I18nR.string.hc_back))
            }
            val names by settings.conversationNames.collectAsStateWithLifecycle(emptyMap())
            val title = names[conversation.address.filter { it.isDigit() || it == ',' }] ?: conversation.name ?: conversation.address
            var rename by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).clickable { rename = true }.padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CommsAvatar(title, photoUri = conversation.photoUri, size = 36.dp)
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (rename) {
                var draft by remember { mutableStateOf(title) }
                AlertDialog(
                    onDismissRequest = { rename = false },
                    containerColor = virtualAppPopup(),
                    title = { TelosCyberHeading {  Text(stringResource(I18nR.string.comms_rename_conversation))  } },
                    text = { OutlinedTextField(draft, { draft = it }, singleLine = true) },
                    confirmButton = {
                        TextButton(onClick = { settings.setConversationName(conversation.address, draft); rename = false }) {
                            Text(stringResource(android.R.string.ok))
                        }
                    },
                    dismissButton = { TextButton(onClick = { rename = false }) { Text(stringResource(I18nR.string.hc_cancel)) } },
                )
            }
            IconButton(onClick = { if (searching) closeSearch() else searching = true }) {
                Icon(
                    painterResource(if (searching) BaseR.drawable.close_24px else BaseR.drawable.search_24px),
                    contentDescription = stringResource(if (searching) I18nR.string.hc_close else I18nR.string.ts_search),
                )
            }
            var actionsOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { actionsOpen = true }) {
                    Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.comms_menu))
                }
                DropdownMenu(
                    expanded = actionsOpen,
                    onDismissRequest = { actionsOpen = false },
                    containerColor = virtualAppPopup(),
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.comms_rename_conversation)) },
                        onClick = { actionsOpen = false; rename = true },
                    )
                    if (single) DropdownMenuItem(
                        text = { Text(stringResource(if (blocked) I18nR.string.au2_msg2_unblock_number else I18nR.string.au2_msg2_block_number)) },
                        onClick = {
                            actionsOpen = false
                            val number = addresses[0]
                            val block = !blocked
                            sendScope.launch {
                                withContext(Dispatchers.IO) {
                                    updateBlockedWithFeedback(context, spam, number, block)
                                    blocked = spam.isNumberBlocked(number)
                                    if (!block) BlockedMessages.restore(context, number)
                                }
                                if (!block) version++
                            }
                        },
                    )
                }
            }
        }
        if (searching) {
            TelosSearchBar(
                value = threadQuery,
                onValueChange = { searchingOlder = false; threadQuery = it },
                placeholder = stringResource(I18nR.string.tsp_search_in_conversation),
                autoFocus = true,
            )
            if (threadQuery.isNotBlank()) {
                val currentIndex = matchingKeys.indexOf(selectedMatch)
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (searchingOlder || completedPages == 0) stringResource(I18nR.string.messages_searching)
                        else if (matchingKeys.isEmpty()) stringResource(I18nR.string.messages_no_loaded_matches)
                        else "${(currentIndex + 1).coerceAtLeast(1)} / ${matchingKeys.size}",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(enabled = matchingKeys.isNotEmpty(), onClick = {
                        jumpTo(matchingKeys[nextMatchIndex(currentIndex, matchingKeys.size, -1)])
                    }) { Icon(painterResource(BaseR.drawable.keyboard_arrow_up_24px), contentDescription = stringResource(I18nR.string.au3_launcher2_previous)) }
                    IconButton(enabled = matchingKeys.isNotEmpty(), onClick = {
                        jumpTo(matchingKeys[nextMatchIndex(currentIndex, matchingKeys.size, 1)])
                    }) { Icon(painterResource(BaseR.drawable.keyboard_arrow_down_24px), contentDescription = stringResource(I18nR.string.action_next)) }
                }
                if (hasOlder) TextButton(enabled = completedPages == historyPages && !searchingOlder, onClick = ::loadOlder) {
                    if (searchingOlder) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text(stringResource(I18nR.string.comms_search_older_messages))
                }
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = listState,
            verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(12.dp),
        ) {
            if (completedPages == 0) item(key = "messages-loading") {
                MessageLoadingIndicator(stringResource(I18nR.string.messages_loading))
            }
            if (hasOlder) item(key = "older-messages") {
                TextButton(
                    enabled = completedPages == historyPages && !searchingOlder,
                    onClick = ::loadOlder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (searchingOlder) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Text(stringResource(if (threadQuery.isBlank()) I18nR.string.nd_more else I18nR.string.comms_search_older_messages))
                }
            }
            itemsIndexed(shownMessages, key = { _, message -> message.id + message.date }) { index, m ->
                if (index == 0 || !sameHistoryDay(shownMessages[index - 1].date, m.date)) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(m.date)),
                            modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                var messageMenuOpen by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxWidth(), contentAlignment = if (m.outgoing) Alignment.CenterEnd else Alignment.CenterStart) {
                    @OptIn(ExperimentalFoundationApi::class)
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = if (m.outgoing) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.widthIn(max = 300.dp).combinedClickable(
                            onClick = { messageMenuOpen = true },
                            onLongClick = {
                                messageMenuOpen = true
                            }
                        ),
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            m.attachments.forEach { a ->
                                if (a.mimeType.startsWith("image/") || a.mimeType.startsWith("video/")) {
                                    AsyncImage(
                                        model = a.uri, contentDescription = stringResource(I18nR.string.au_messages_attachment), contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp),
                                    )
                                } else Text(stringResource(I18nR.string.au_messages_attachment) + " (${a.mimeType})", style = MaterialTheme.typography.labelSmall)
                            }
                            if (m.body.isNotBlank()) Text(highlightedCommsText(m.body, threadQuery))
                            val statusLabel = when (m.status) {
                                de.mm20.launcher2.comms.sms.SmsMessageStatus.SENDING -> stringResource(I18nR.string.sms_status_sending)
                                de.mm20.launcher2.comms.sms.SmsMessageStatus.SENT -> stringResource(I18nR.string.sms_status_sent)
                                de.mm20.launcher2.comms.sms.SmsMessageStatus.DELIVERED -> stringResource(I18nR.string.sms_status_delivered)
                                de.mm20.launcher2.comms.sms.SmsMessageStatus.DELIVERY_FAILED -> stringResource(I18nR.string.sms_status_delivery_failed)
                                de.mm20.launcher2.comms.sms.SmsMessageStatus.FAILED -> stringResource(I18nR.string.au_messages_not_sent)
                                else -> if (m.failed) stringResource(I18nR.string.au_messages_not_sent) else ""
                            }
                            val failedStatus = m.failed || m.status == de.mm20.launcher2.comms.sms.SmsMessageStatus.DELIVERY_FAILED
                            val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(m.date))
                            if (failedStatus) {
                                Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer) {
                                    Text(time + " · " + statusLabel, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall)
                                }
                            } else {
                                Text(time + if (statusLabel.isNotEmpty()) " · $statusLabel" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (m.outgoing) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        androidx.compose.material3.DropdownMenu(
                            expanded = messageMenuOpen,
                            onDismissRequest = { messageMenuOpen = false },
                            containerColor = virtualAppPopup(),
                        ) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.hc_copy)) },
                                onClick = {
                                    messageMenuOpen = false
                                    if (m.body.isNotBlank()) {
                                        val clip = android.content.ClipData.newPlainText("message", m.body)
                                        (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager)?.setPrimaryClip(clip)
                                    }
                                },
                                leadingIcon = { Icon(painterResource(BaseR.drawable.content_copy_24px), contentDescription = null) }
                            )
                            if (m.body.isNotBlank()) DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.comms_speak)) },
                                onClick = { messageMenuOpen = false; de.mm20.launcher2.comms.sms.SmsTts.speak(context, m.body) },
                                leadingIcon = { Icon(painterResource(BaseR.drawable.volume_up_24px), contentDescription = null) },
                            )
                            if (isDefault) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(stringResource(I18nR.string.comms_delete_message), color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        messageMenuOpen = false
                                        deleteFailed = false
                                        pendingDelete = m
                                    },
                                    leadingIcon = { Icon(painterResource(BaseR.drawable.close_24px), contentDescription = null, tint = MaterialTheme.colorScheme.error) }
                                )
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().heightIn(max = composerMaxHeight).verticalScroll(rememberScrollState())) {
        if (draftSaveFailed) Text(stringResource(I18nR.string.sms_draft_save_failed), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
        if (failed) Text(stringResource(I18nR.string.hc_the_message_could_not_be_sent), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
        if (attachments.isNotEmpty()) {
            Text(stringResource(I18nR.string.au_messages_attached_count, attachments.size),
                modifier = Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelMedium)
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(attachments) { index, uri ->
                    Box(Modifier.size(84.dp), contentAlignment = Alignment.TopEnd) {
                        val preview by produceState<Triple<Boolean, Boolean, android.graphics.Bitmap?>>(Triple(false, false, null), uri) {
                            value = withContext(Dispatchers.IO) {
                                val mime = runCatching { context.contentResolver.getType(uri).orEmpty() }.getOrDefault("")
                                val image = mime.startsWith("image/")
                                val video = mime.startsWith("video/")
                                val thumbnail = if ((image || video) && android.os.Build.VERSION.SDK_INT >= 29) runCatching {
                                    context.contentResolver.loadThumbnail(uri, android.util.Size(168, 168), null)
                                }.getOrNull() else null
                                Triple(image, video, thumbnail)
                            }
                        }
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxSize()) {
                            if (preview.first || preview.third != null) AsyncImage(model = preview.third ?: uri,
                                contentDescription = stringResource(I18nR.string.au_messages_attachment),
                                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else Box(contentAlignment = Alignment.Center) {
                                Icon(painterResource(if (preview.second) BaseR.drawable.play_circle_24px else BaseR.drawable.mail_24px),
                                    contentDescription = stringResource(I18nR.string.au_messages_attachment))
                            }
                        }
                        IconButton(onClick = { updateAttachments(attachments.filterIndexed { i, _ -> i != index }) }) {
                            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                                Icon(painterResource(BaseR.drawable.close_24px),
                                    contentDescription = stringResource(I18nR.string.hc_remove) + " · " + stringResource(I18nR.string.au_messages_attachment) + " " + (index + 1),
                                    modifier = Modifier.padding(4.dp))
                            }
                        }
                    }
                }
                item { TextButton(onClick = { updateAttachments(emptyList()) }) { Text(stringResource(I18nR.string.hc_remove)) } }
            }
        }
        if (sims.size >= 2) SimChooser(sims, simId, { simId = it }, Modifier.padding(horizontal = 12.dp))
        if (single) {
            val ch = de.mm20.launcher2.comms.intent.MessengerApps.resolvePref(messageApps, addresses[0]).let {
                if (it == de.mm20.launcher2.comms.intent.MessengerChannel.Phone) de.mm20.launcher2.comms.intent.MessengerChannel.Sms else it
            }
            if (ch != de.mm20.launcher2.comms.intent.MessengerChannel.Sms) {
                Text(
                    stringResource(I18nR.string.comms_send_via) + " " + ch.id,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
        val e2eOn by settings.smsE2eEnabled.collectAsStateWithLifecycle(initialValue = null)
        val encryptedAtClick = single && e2eOn == true && de.mm20.launcher2.comms.sms.EncryptedSms.hasPeer(context, addresses[0])
        var sendVia by remember { mutableStateOf<String?>(null) }
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                body, ::updateBody,
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(I18nR.string.hc_message)) },
                maxLines = 5,
                shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedBorderColor = Color.Transparent,
                ),
            )
            androidx.compose.material3.FilledIconButton(
                enabled = !sending && (body.isNotBlank() || attachments.isNotEmpty()),
                onClick = send@{
                    if (sending) return@send
                    sending = true
                    val sentDraft = draftRevision.snapshot()
                    fun clearSentDraft() {
                        draftRevision.clearUnchanged(sentDraft, { updateBody("") }, { updateAttachments(emptyList()) })
                    }
                    val asMms = attachments.isNotEmpty() || addresses.size > 1
                    val text = body
                    val picked = attachments
                    val sub = if (sims.size >= 2) simId else -1
                    if (sub >= 0) SmsSims.remember(context, conversation.address, sub)
                    failed = false
                    val wait = if (delaySend) 3000L else 0L
                    val dest = addresses.firstOrNull().orEmpty()
                    sendScope.launch {
                        try {
                        if (wait > 0) kotlinx.coroutines.delay(wait)
                        val signature = settings.smsSignature.first()
                        val outbound = if (signature.isBlank()) text else "$text\n$signature"
                        val channel = de.mm20.launcher2.comms.intent.MessengerChannel.fromId(
                            sendVia ?: de.mm20.launcher2.comms.intent.MessengerApps.resolvePref(messageApps, dest).id
                        ).let {
                            if (it == de.mm20.launcher2.comms.intent.MessengerChannel.Phone) de.mm20.launcher2.comms.intent.MessengerChannel.Sms else it
                        }
                        if (channel != de.mm20.launcher2.comms.intent.MessengerChannel.Sms && !asMms) {
                            val opened = de.mm20.launcher2.comms.intent.MessengerApps.openChat(context, channel, dest, outbound)
                            if (opened) { clearSentDraft(); return@launch }
                            android.widget.Toast.makeText(
                                context,
                                context.getString(I18nR.string.comms_messenger_fallback_sms, channel.id),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                        val ok = withContext(Dispatchers.IO) {
                            if (asMms) SmsThreads.sendMms(context, addresses, outbound, picked, sub)
                            else {
                                val encrypted = encryptedAtClick ||
                                    (settings.smsE2eEnabled.first() && de.mm20.launcher2.comms.sms.EncryptedSms.hasPeer(context, dest))
                                sendWithRequiredEncryption(
                                    requireEncryption = encrypted,
                                    encrypt = { de.mm20.launcher2.comms.sms.EncryptedSms.encrypt(context, dest, outbound) },
                                    send = { wire -> SmsThreads.send(context, dest, outbound, sub, wire) },
                                )
                            }
                        }
                        failed = !ok
                        if (ok) { clearSentDraft(); version++ }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            sending = false
                        }
                    }
                },
            ) {
                Icon(painterResource(BaseR.drawable.sms_24px), contentDescription = stringResource(I18nR.string.hc_send))
            }
        }
        androidx.compose.foundation.layout.FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (isDefault) IconButton(onClick = { picker.launch("*/*") }) {
                Icon(painterResource(BaseR.drawable.add_24px), contentDescription = stringResource(I18nR.string.au_messages_attach))
            }
            IconButton(onClick = {
                runCatching {
                    speech.launch(
                        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        }
                    )
                }
            }) {
                Icon(painterResource(BaseR.drawable.mic_24px), contentDescription = stringResource(I18nR.string.comms_speak))
            }
            FilterChip(selected = delaySend, onClick = { delaySend = !delaySend },
                label = { Text(stringResource(I18nR.string.comms_delayed_send) + " · 3 s") })
            var scheduleOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            FilterChip(selected = false, onClick = { scheduleOpen = true }, label = { Text(stringResource(I18nR.string.comms_schedule_send)) })
            if (scheduleOpen) {
                var whenMs by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(System.currentTimeMillis() + 3_600_000L) }
                val cal = java.util.Calendar.getInstance().apply { timeInMillis = whenMs }
                AlertDialog(
                    onDismissRequest = { scheduleOpen = false },
                    containerColor = virtualAppPopup(),
                    title = { TelosCyberHeading { Text(stringResource(I18nR.string.comms_schedule_send)) } },
                    text = {
                        Column {
                            TextButton(onClick = {
                                android.app.DatePickerDialog(context, { _, year, month, day ->
                                    val selected = java.util.Calendar.getInstance().apply {
                                        timeInMillis = whenMs
                                        set(year, month, day)
                                    }
                                    whenMs = selected.timeInMillis
                                }, cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH), cal.get(java.util.Calendar.DAY_OF_MONTH)).show()
                            }) { Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(whenMs))) }
                            TextButton(onClick = {
                                android.app.TimePickerDialog(context, { _, hour, minute ->
                                    val selected = java.util.Calendar.getInstance().apply {
                                        timeInMillis = whenMs
                                        set(java.util.Calendar.HOUR_OF_DAY, hour)
                                        set(java.util.Calendar.MINUTE, minute)
                                        set(java.util.Calendar.SECOND, 0)
                                        set(java.util.Calendar.MILLISECOND, 0)
                                    }
                                    whenMs = selected.timeInMillis
                                }, cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE),
                                    android.text.format.DateFormat.is24HourFormat(context)).show()
                            }) { Text(android.text.format.DateFormat.getTimeFormat(context).format(Date(whenMs))) }
                        }
                    },
                    confirmButton = {
                        TextButton(enabled = body.isNotBlank() && single && e2eOn != null, onClick = {
                            if (whenMs <= System.currentTimeMillis()) {
                                android.widget.Toast.makeText(context, I18nR.string.au_messages_scheduled_past, android.widget.Toast.LENGTH_SHORT).show()
                                return@TextButton
                            }
                            val dest = addresses.firstOrNull().orEmpty()
                            ScheduledSmsStore.add(context, dest, body, whenMs, if (sims.size >= 2) simId else -1, requireEncryption = encryptedAtClick)
                            updateBody("")
                            scheduleOpen = false
                        }) { Text(stringResource(android.R.string.ok)) }
                    },
                    dismissButton = { TextButton(onClick = { scheduleOpen = false }) { Text(stringResource(I18nR.string.hc_cancel)) } },
                )
            }
            if (single && e2eOn == true) {
                TextButton(onClick = {
                    sendScope.launch {
                        withContext(Dispatchers.IO) {
                            SmsThreads.send(context, addresses[0], de.mm20.launcher2.comms.sms.EncryptedSms.handshakeSms(context))
                        }
                    }
                }) { Text(stringResource(I18nR.string.comms_e2e_start)) }
                de.mm20.launcher2.comms.sms.EncryptedSms.safetyNumber(context, addresses[0])?.let { sn ->
                    Text(sn, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 12.dp))
                    ContactQrImage(sn.replace("\n", " "), Modifier.padding(12.dp))
                }
            }
            if (single) {
                val installed = listOf(
                    "sms" to stringResource(I18nR.string.comms_channel_sms),
                    "signal" to stringResource(I18nR.string.action_signal),
                    "whatsapp" to stringResource(I18nR.string.action_whatsapp),
                    "telegram" to stringResource(I18nR.string.action_telegram),
                    "viber" to stringResource(I18nR.string.action_viber),
                ).filter { (id, _) ->
                    id == "sms" || de.mm20.launcher2.comms.intent.MessengerApps.installedPackage(
                        context, de.mm20.launcher2.comms.intent.MessengerChannel.fromId(id),
                    ) != null
                }
                val current = sendVia ?: de.mm20.launcher2.comms.intent.MessengerApps.resolvePref(messageApps, addresses[0]).let {
                    if (it == de.mm20.launcher2.comms.intent.MessengerChannel.Phone) "sms" else it.id
                }
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    installed.forEach { (id, label) ->
                        val pkg = remember(id) {
                            if (id == "sms") null
                            else de.mm20.launcher2.comms.intent.MessengerApps.installedPackage(
                                context, de.mm20.launcher2.comms.intent.MessengerChannel.fromId(id)
                            )
                        }
                        val iconDrawable = remember(pkg) {
                            if (pkg != null) runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull() else null
                        }
                        Surface(
                            onClick = { sendVia = id },
                            shape = RoundedCornerShape(12.dp),
                            color = if (current == id) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (current == id) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 2.dp).heightIn(min = 48.dp).semantics { selected = current == id }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (iconDrawable != null) {
                                    AsyncImage(
                                        model = iconDrawable,
                                        contentDescription = label,
                                        modifier = Modifier.size(20.dp),
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(BaseR.drawable.sms_24px),
                                        contentDescription = label,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
    }
    }
    }
}

fun shortDate(ms: Long): String =
    if (ms <= 0) "" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

/** The SIM that sends: one chip per active SIM (slot and carrier) */
@Composable
fun SimChooser(sims: List<SmsSims.Sim>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.FlowRow(
        modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(I18nR.string.au2_msg2_send_with), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        sims.forEach { sim ->
            FilterChip(selected = sim.subId == selected, onClick = { onSelect(sim.subId) }, label = { Text(sim.label) })
        }
    }
}
