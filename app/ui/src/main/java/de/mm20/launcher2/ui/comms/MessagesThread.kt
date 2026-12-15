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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Scaffold
import de.mm20.launcher2.ui.component.TelosCyber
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
import de.mm20.launcher2.ui.component.SearchEmptyState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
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
    body: String,
    onBody: (String) -> Unit,
    attachments: List<Uri>,
    onAttachments: (List<Uri>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    var messages by remember { mutableStateOf(emptyList<SmsMessage>()) }
    LaunchedEffect(version) {
        withContext(Dispatchers.IO) { SmsStore.markThreadRead(context, conversation.threadId) }
        messages = withContext(Dispatchers.IO) { SmsThreads.messages(context, conversation) }
    }
    var failed by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val draftRevision = remember { MessageDraftRevision() }
    fun updateBody(value: String) { draftRevision.bodyChanged(); onBody(value) }
    fun updateAttachments(value: List<Uri>) { draftRevision.attachmentsChanged(); onAttachments(value) }
    val sendScope = androidx.compose.runtime.rememberCoroutineScope()
    val listState = rememberLazyListState()
    var searching by remember { mutableStateOf(false) }
    var threadQuery by remember { mutableStateOf("") }
    val shownMessages = (if (threadQuery.isBlank()) messages else messages.filter {
        de.mm20.launcher2.comms.search.TelosSearch.matches(threadQuery, it.body)
    }).filter { !de.mm20.launcher2.comms.sms.EncryptedSms.isHandshake(it.body) }
    LaunchedEffect(shownMessages.size) { if (shownMessages.isNotEmpty()) listState.scrollToItem(shownMessages.lastIndex) }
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

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
            TextButton(onClick = onBack) { Text(stringResource(I18nR.string.hc_back)) }
            val names by settings.conversationNames.collectAsStateWithLifecycle(emptyMap())
            val title = names[conversation.address.filter { it.isDigit() || it == ',' }] ?: conversation.name ?: conversation.address
            var rename by remember { mutableStateOf(false) }
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).clickable { rename = true })
            if (rename) {
                var draft by remember { mutableStateOf(title) }
                AlertDialog(
                    onDismissRequest = { rename = false },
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
            if (single) TextButton(onClick = {
                val number = addresses[0]
                val block = !blocked
                sendScope.launch {
                    withContext(Dispatchers.IO) {
                        updateBlockedWithFeedback(context, spam, number, block)
                        blocked = spam.isNumberBlocked(number)
                        // unblocking returns what was kept while the number was blocked
                        if (!block) BlockedMessages.restore(context, number)
                    }
                    if (!block) version++
                }
            }) { Text(stringResource(if (blocked) I18nR.string.au2_msg2_unblock_number else I18nR.string.au2_msg2_block_number)) }
            IconButton(onClick = { searching = !searching; if (!searching) threadQuery = "" }) {
                Icon(
                    painterResource(if (searching) BaseR.drawable.close_24px else BaseR.drawable.search_24px),
                    contentDescription = stringResource(I18nR.string.ts_search),
                )
            }
        }
        if (searching) TelosSearchBar(
            value = threadQuery,
            onValueChange = { threadQuery = it },
            placeholder = stringResource(I18nR.string.tsp_search_in_conversation),
            autoFocus = true,
        )
        if (searching && threadQuery.isNotBlank() && shownMessages.isEmpty()) SearchEmptyState(threadQuery, Modifier.weight(1f), onClear = { threadQuery = "" })
        else LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = listState,
            verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(12.dp),
        ) {
            items(shownMessages, key = { it.id + it.date }) { m ->
                var messageMenuOpen by remember { mutableStateOf(false) }
                Box(Modifier.fillMaxWidth(), contentAlignment = if (m.outgoing) Alignment.CenterEnd else Alignment.CenterStart) {
                    @OptIn(ExperimentalFoundationApi::class)
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (m.outgoing) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.widthIn(max = 300.dp).combinedClickable(
                            onClick = {
                                if (m.body.isNotBlank()) de.mm20.launcher2.comms.sms.SmsTts.speak(context, m.body)
                            },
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
                            if (m.body.isNotBlank()) Text(m.body)
                            Text(
                                shortDate(m.date) + if (m.failed) " · " + stringResource(I18nR.string.au_messages_not_sent) else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (m.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        androidx.compose.material3.DropdownMenu(
                            expanded = messageMenuOpen,
                            onDismissRequest = { messageMenuOpen = false }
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
                                leadingIcon = { Icon(painterResource(BaseR.drawable.search_24px), contentDescription = null) }
                            )
                            if (isDefault) {
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(stringResource(I18nR.string.comms_delete_conversation), color = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        messageMenuOpen = false
                                        sendScope.launch {
                                            withContext(Dispatchers.IO) {
                                                SmsStore.deleteMessage(context, m.id)
                                            }
                                            version++
                                        }
                                    },
                                    leadingIcon = { Icon(painterResource(BaseR.drawable.close_24px), contentDescription = null, tint = MaterialTheme.colorScheme.error) }
                                )
                            }
                        }
                    }
                }
            }
        }
        if (failed) Text(stringResource(I18nR.string.hc_the_message_could_not_be_sent), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
        if (attachments.isNotEmpty()) {
            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(I18nR.string.au_messages_attached_count, attachments.size), modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                TextButton(onClick = { updateAttachments(emptyList()) }) { Text(stringResource(I18nR.string.hc_remove)) }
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
                Icon(painterResource(BaseR.drawable.search_24px), contentDescription = stringResource(I18nR.string.comms_speak))
            }
            OutlinedTextField(body, ::updateBody, modifier = Modifier.weight(1f), placeholder = { Text(stringResource(I18nR.string.hc_message)) })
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
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = delaySend, onClick = { delaySend = !delaySend }, label = { Text("3s") })
            var scheduleOpen by remember { mutableStateOf(false) }
            FilterChip(selected = false, onClick = { scheduleOpen = true }, label = { Text(stringResource(I18nR.string.comms_schedule_send)) })
            if (scheduleOpen) {
                val fmt = remember { java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()) }
                var whenText by remember { mutableStateOf(fmt.format(java.util.Date(System.currentTimeMillis() + 3_600_000L))) }
                AlertDialog(
                    onDismissRequest = { scheduleOpen = false },
                    title = { TelosCyberHeading {  Text(stringResource(I18nR.string.comms_schedule_send))  } },
                    text = {
                        OutlinedTextField(whenText, { whenText = it }, label = { Text("yyyy-MM-dd HH:mm") }, singleLine = true)
                    },
                    confirmButton = {
                        TextButton(
                            enabled = body.isNotBlank() && single && e2eOn != null,
                            onClick = {
                                val dest = addresses.firstOrNull().orEmpty()
                                val whenMs = runCatching { fmt.parse(whenText)?.time }.getOrNull() ?: return@TextButton
                                if (whenMs <= System.currentTimeMillis()) return@TextButton
                                ScheduledSmsStore.add(context, dest, body, whenMs, if (sims.size >= 2) simId else -1, requireEncryption = encryptedAtClick)
                                updateBody("")
                                scheduleOpen = false
                            },
                        ) { Text(stringResource(android.R.string.ok)) }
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
                            modifier = Modifier.padding(vertical = 2.dp)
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

fun shortDate(ms: Long): String =
    if (ms <= 0) "" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

/** The SIM that sends: one chip per active SIM (slot and carrier) */
@Composable
fun SimChooser(sims: List<SmsSims.Sim>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(I18nR.string.au2_msg2_send_with), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        sims.forEach { sim ->
            FilterChip(
                selected = sim.subId == selected,
                onClick = { onSelect(sim.subId) },
                label = { Text(sim.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}
