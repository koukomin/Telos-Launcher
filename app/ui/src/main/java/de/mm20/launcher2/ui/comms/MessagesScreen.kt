package de.mm20.launcher2.ui.comms

import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.ui.component.AppPermissionSettingsButton
import de.mm20.launcher2.ui.component.openPermissionSettings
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
fun BlockedMessagesView(onBack: () -> Unit) {
    val context = LocalContext.current
    val spam: SpamRepository = koinInject()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var version by remember { mutableStateOf(0) }
    var messages by remember { mutableStateOf(emptyList<BlockedMessage>()) }
    var numbers by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(version) {
        withContext(Dispatchers.IO) {
            messages = BlockedMessages.list(context)
            numbers = runCatching { spam.getAllBlocked() }.getOrDefault(emptyList())
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
            TextButton(onClick = onBack) { Text(stringResource(I18nR.string.hc_back)) }
            Text(stringResource(I18nR.string.au2_msg2_blocked_messages), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (numbers.isNotEmpty()) {
                item {
                    Text(
                        stringResource(I18nR.string.au2_msg2_blocked_numbers), style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                items(numbers, key = { "n$it" }) { n ->
                    ListItem(
                        headlineContent = { Text(SmsThreads.displayNameOf(context, n) ?: n, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = if (SmsThreads.displayNameOf(context, n) != null) ({ Text(n) }) else null,
                        trailingContent = {
                            TextButton(onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        updateBlockedWithFeedback(context, spam, n, false)
                                        BlockedMessages.restore(context, n)
                                    }
                                    version++
                                }
                            }) { Text(stringResource(I18nR.string.au2_msg2_unblock_number)) }
                        },
                    )
                }
                item {
                    Text(
                        stringResource(I18nR.string.au2_msg2_blocked_restore_hint), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }
            if (messages.isEmpty()) {
                item {
                    EmptyCommsTab(stringResource(I18nR.string.au2_msg2_blocked_empty_title), stringResource(I18nR.string.au2_msg2_blocked_empty_hint))
                }
            }
            items(messages, key = { "m${it.id}" }) { m ->
                ListItem(
                    headlineContent = {
                        Text(
                            SmsThreads.displayNameOf(context, m.address) ?: m.address,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingContent = {
                        TextButton(onClick = {
                            scope.launch {
                                withContext(Dispatchers.IO) { BlockedMessages.delete(context, m.id) }
                                version++
                            }
                        }) { Text(stringResource(I18nR.string.hc_delete)) }
                    },
                    supportingContent = {
                        Column {
                            m.attachments.forEach { a ->
                                if (a.mimeType.startsWith("image/")) AsyncImage(
                                    model = a.uri, contentDescription = stringResource(I18nR.string.au_messages_attachment), contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp),
                                ) else Text(stringResource(I18nR.string.au_messages_attachment) + " (${a.mimeType})", style = MaterialTheme.typography.labelSmall)
                            }
                            if (m.body.isNotBlank()) Text(m.body, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            Text(shortDate(m.date), style = MaterialTheme.typography.labelSmall)
                        }
                    },
                )
            }
        }
    }
}

/**
 * The text and multimedia messages of the phone: the conversations, one conversation with a reply
 * field, and new messages.
 */
@Composable
fun MessagesScreen(
    searchQuery: String = "",
    initialNumber: String = "",
    initialBody: String = "",
    initialAttachments: List<String> = emptyList(),
    onClearSearch: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val settings: CommsSettings = koinInject()
    val sendScope = rememberCoroutineScope()
    val hidden by settings.hiddenNumbers.collectAsStateWithLifecycle(emptyMap())
    val unlocked by PrivacySession.hiderUnlocked.collectAsStateWithLifecycle()

    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED)
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = it[Manifest.permission.READ_SMS] == true }

    var isDefault by remember { mutableStateOf(SmsRole.isDefault(context)) }
    var roleSettingsFallback by remember { mutableStateOf(false) }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = SmsRole.isDefault(context)
        granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
        // Android may suppress a repeatedly denied role prompt. Offer the system picker explicitly.
        roleSettingsFallback = !isDefault
    }
    fun requestSmsRole() {
        try { roleLauncher.launch(if (roleSettingsFallback) SmsRole.settingsIntent() else SmsRole.requestIntent(context)) }
        catch (_: Exception) {
            roleSettingsFallback = true
            try { roleLauncher.launch(SmsRole.settingsIntent()) } catch (_: Exception) { }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isDefault = SmsRole.isDefault(context)
        granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    }

    if (!granted) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(stringResource(I18nR.string.hc_messages), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(I18nR.string.hc_allow_telos_to_read_and_send_text_messag),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            Button(onClick = { if (!isDefault) requestSmsRole() else launcher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS)) }) { Text(stringResource(I18nR.string.hc_allow)) }
            AppPermissionSettingsButton { context.openPermissionSettings() }
        }
        return
    }


    var refresh by remember { mutableStateOf(0) }
    var all by remember { mutableStateOf<List<SmsConversation>?>(null) }
    LaunchedEffect(refresh, isDefault) { all = withContext(Dispatchers.IO) { SmsThreads.conversations(context) } }
    var open by remember { mutableStateOf<SmsConversation?>(null) }
    var newMessage by remember { mutableStateOf(false) }
    var showBlocked by remember { mutableStateOf(false) }
    val spam: SpamRepository = koinInject()
    var blockedCount by remember { mutableStateOf(0) }
    LaunchedEffect(refresh, showBlocked) { blockedCount = withContext(Dispatchers.IO) { BlockedMessages.count(context) } }
    var body by remember { mutableStateOf(initialBody) }
    var attachments by remember { mutableStateOf(initialAttachments.map { Uri.parse(it) }) }

    fun isHidden(c: SmsConversation) = c.address.split(", ").any { HiddenContacts.matches(it, hidden) }
    // an existing conversation with a number, or a new one. The history of a hidden contact stays
    // closed while the hidden contacts are locked.
    fun conversationFor(number: String): SmsConversation {
        val existing = all?.firstOrNull { c -> c.address.split(", ").any { PhoneNumbers.match(it, number) } }
        return if (existing != null && (unlocked || !isHidden(existing))) existing
        else SmsConversation(-1, number, null, "", 0, 0)
    }

    // something was shared to Telos Messages: write to that number (once, not again after going back)
    var initialHandled by remember(initialNumber) { mutableStateOf(false) }
    LaunchedEffect(initialNumber, all) {
        if (all == null || initialHandled) return@LaunchedEffect
        if (initialNumber.isNotBlank() && open == null) open = conversationFor(initialNumber)
        initialHandled = true
    }
    val archived by settings.archivedConversations.collectAsStateWithLifecycle(emptyMap())
    val pinned by settings.pinnedConversations.collectAsStateWithLifecycle(emptyMap())
    var showArchived by remember { mutableStateOf(false) }
    fun convKey(address: String) = address.filter { it.isDigit() || it == ',' }
    fun isArchived(c: SmsConversation) = archived.containsKey(convKey(c.address))
    fun isPinned(c: SmsConversation) = pinned.containsKey(convKey(c.address))
    val listQuery = searchQuery
    // message texts per thread, loaded in the background while a search is active
    val bodies = remember { androidx.compose.runtime.mutableStateMapOf<Long, List<String>>() }
    LaunchedEffect(listQuery.isNotBlank(), all) {
        val list = all
        if (listQuery.isBlank() || list == null) return@LaunchedEffect
        for (c in list) {
            if (c.threadId in bodies) continue
            val texts = withContext(Dispatchers.IO) {
                runCatching { SmsThreads.messages(context, c).map { it.body } }.getOrDefault(emptyList())
            }
            bodies[c.threadId] = texts
        }
    }
    val visibleAll = all?.filter { unlocked || !isHidden(it) }
        ?.filter { if (showArchived) isArchived(it) else !isArchived(it) }
    val searched = if (visibleAll == null || listQuery.isBlank()) visibleAll else
        de.mm20.launcher2.comms.search.TelosSearch.filter(visibleAll, listQuery) { c ->
            listOf(c.name, c.address, c.snippet) + (bodies[c.threadId] ?: emptyList())
        }
    val unreadOnTop by settings.unreadOnTop.collectAsStateWithLifecycle(true)
    val names by settings.conversationNames.collectAsStateWithLifecycle(emptyMap())
    fun displayName(c: SmsConversation) = names[convKey(c.address)] ?: c.name ?: c.address
    LaunchedEffect(Unit) {
        val days = settings.smsAutoDeleteDays.first()
        if (days > 0) withContext(Dispatchers.IO) {
            SmsStore.deleteOlderThan(context, System.currentTimeMillis() - days * 86_400_000L)
        }
    }
    val shown = searched?.sortedWith(
        compareByDescending<SmsConversation> { isPinned(it) }
            .thenByDescending { if (unreadOnTop) it.unread else 0 }
            .thenByDescending { it.date }
    )

    if (showBlocked) {
        BackHandler { showBlocked = false; refresh++ }
        BlockedMessagesView(onBack = { showBlocked = false; refresh++ })
        return
    }

    val current = open
    if (current != null) {
        BackHandler { open = null; refresh++ }
        ThreadView(
            conversation = current,
            isDefault = isDefault,
            body = body,
            onBody = { body = it },
            attachments = attachments,
            onAttachments = { attachments = it },
            onBack = { open = null; refresh++ },
        )
        return
    }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { newMessage = true },
                containerColor = TelosCyber.NeonCyan,
                contentColor = Color.Black
            ) {
                Icon(painterResource(BaseR.drawable.sms_24px), contentDescription = stringResource(I18nR.string.hc_new_message))
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (!isDefault) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(I18nR.string.hc_make_telos_your_sms_app_to_receive_messa),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(onClick = ::requestSmsRole) { Text(stringResource(if (roleSettingsFallback) I18nR.string.hc_settings else I18nR.string.hc_set)) }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (blockedCount > 0) TextButton(onClick = { showBlocked = true }) {
                    Text(stringResource(I18nR.string.au2_msg2_blocked_messages_count, blockedCount))
                }
                TextButton(onClick = { showArchived = !showArchived }) {
                    Text(stringResource(if (showArchived) I18nR.string.comms_unarchive_conversation else I18nR.string.comms_archived))
                }
            }
        when {
            shown == null -> Box(Modifier.fillMaxSize())
            shown.isEmpty() && listQuery.isNotBlank() -> SearchEmptyState(listQuery, onClear = onClearSearch)
            shown.isEmpty() -> EmptyCommsTab(stringResource(I18nR.string.au_messages_no_conversations), stringResource(I18nR.string.au_messages_no_conversations_hint))
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.threadId.toString() + it.address }) { c ->
                    val dismiss = androidx.compose.material3.rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            when (value) {
                                androidx.compose.material3.SwipeToDismissBoxValue.EndToStart -> {
                                    settings.setConversationArchived(c.address, !isArchived(c))
                                    true
                                }
                                androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd -> {
                                    if (isDefault) sendScope.launch {
                                        withContext(Dispatchers.IO) {
                                            if (c.unread > 0) SmsStore.markThreadRead(context, c.threadId)
                                            else SmsStore.markThreadUnread(context, c.threadId)
                                        }
                                        refresh++
                                    }
                                    false
                                }
                                else -> false
                            }
                        },
                    )
                    androidx.compose.material3.SwipeToDismissBox(
                        state = dismiss,
                        backgroundContent = {
                            val color = if (dismiss.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.EndToStart) {
                                MaterialTheme.colorScheme.primary
                            } else if (dismiss.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                Color.Transparent
                            }
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(color)
                                    .padding(horizontal = 24.dp),
                                contentAlignment = if (dismiss.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd
                            ) {
                                val icon = if (dismiss.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.EndToStart) {
                                    painterResource(if (isArchived(c)) BaseR.drawable.unarchive_24px else BaseR.drawable.archive_24px)
                                } else {
                                    painterResource(if (c.unread > 0) BaseR.drawable.draft_24px else BaseR.drawable.search_24px)
                                }
                                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = if (c.unread > 0) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable { open = c },
                    ) {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(shape = androidx.compose.foundation.shape.CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                                Text((c.name ?: c.address).trim().take(1).uppercase(), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    (if (isPinned(c)) "📌 " else "") + displayName(c),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (c.unread > 0) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(shortDate(c.date), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (c.snippet.isNotBlank()) Text(c.snippet, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (c.unread > 0) androidx.compose.material3.Badge { Text(c.unread.toString()) }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                IconButton(onClick = { open = c }) {
                                    Icon(painterResource(BaseR.drawable.sms_24px), contentDescription = stringResource(I18nR.string.comms_reply))
                                }
                                var cardMenuOpen by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { cardMenuOpen = true }) {
                                        Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.comms_menu))
                                    }
                                    androidx.compose.material3.DropdownMenu(
                                        expanded = cardMenuOpen,
                                        onDismissRequest = { cardMenuOpen = false }
                                    ) {
                                        androidx.compose.material3.DropdownMenuItem(
                                            text = { Text(if (isPinned(c)) stringResource(I18nR.string.comms_unpin_conversation) else stringResource(I18nR.string.comms_pin_conversation)) },
                                            onClick = {
                                                cardMenuOpen = false
                                                settings.setConversationPinned(c.address, !isPinned(c))
                                            },
                                            leadingIcon = { Icon(painterResource(BaseR.drawable.add_24px), contentDescription = null) }
                                        )
                                        if (isDefault) {
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(if (c.unread > 0) stringResource(I18nR.string.comms_mark_read) else stringResource(I18nR.string.comms_mark_unread)) },
                                                onClick = {
                                                    cardMenuOpen = false
                                                    sendScope.launch {
                                                        withContext(Dispatchers.IO) {
                                                            if (c.unread > 0) SmsStore.markThreadRead(context, c.threadId)
                                                            else SmsStore.markThreadUnread(context, c.threadId)
                                                        }
                                                        refresh++
                                                    }
                                                },
                                                leadingIcon = { Icon(painterResource(BaseR.drawable.search_24px), contentDescription = null) }
                                            )
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = { Text(stringResource(I18nR.string.comms_delete_conversation), color = MaterialTheme.colorScheme.error) },
                                                onClick = {
                                                    cardMenuOpen = false
                                                    sendScope.launch {
                                                        withContext(Dispatchers.IO) { SmsStore.deleteThread(context, c.threadId) }
                                                        refresh++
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
                    }
                }
            }
        }
    }

    if (newMessage) {
        var number by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newMessage = false },
            title = { TelosCyberHeading {  Text(stringResource(I18nR.string.hc_new_message))  } },
            text = { OutlinedTextField(number, { number = it }, label = { Text(stringResource(I18nR.string.hc_number)) }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = number.isNotBlank(), onClick = {
                    val n = number.trim()
                    newMessage = false
                    open = conversationFor(n)
                }) { Text(stringResource(I18nR.string.hc_write)) }
            },
            dismissButton = { TextButton(onClick = { newMessage = false }) { Text(stringResource(I18nR.string.hc_cancel)) } },
        )
    }
    }
}
