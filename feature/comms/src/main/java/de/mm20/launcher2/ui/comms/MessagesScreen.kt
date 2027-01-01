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
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import de.mm20.launcher2.ui.component.TelosSearchBar
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Scaffold
import de.mm20.launcher2.ui.component.virtualAppPopup
import androidx.compose.material3.AlertDialog
import de.mm20.launcher2.comms.repository.SpamRepository
import de.mm20.launcher2.comms.sms.BlockedMessage
import de.mm20.launcher2.comms.sms.BlockedMessages
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.res.painterResource
import de.mm20.launcher2.ui.component.SearchEmptyState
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import de.mm20.launcher2.comms.sms.SmsRole
import de.mm20.launcher2.comms.sms.SmsStore
import de.mm20.launcher2.comms.sms.SmsThreads
import de.mm20.launcher2.comms.sms.MutedConversations
import de.mm20.launcher2.preferences.comms.commsConversationKey
import de.mm20.launcher2.preferences.comms.CommsSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.viewmodel.compose.viewModel
import de.mm20.launcher2.comms.sms.ScheduledSmsStore
import de.mm20.launcher2.comms.sms.sendWithRequiredEncryption
import org.koin.compose.koinInject

/** The kept messages of blocked numbers, and the blocked numbers with a way to unblock them */
@Composable
fun BlockedMessagesView(onBack: () -> Unit) {
    val context = LocalContext.current
    val spam: SpamRepository = koinInject()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var version by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var busyKey by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<BlockedMessage?>(null) }
    var messages by remember { mutableStateOf(emptyList<BlockedMessage>()) }
    var numbers by remember { mutableStateOf(emptyList<String>()) }
    // Contact names are resolved once on IO, not with a provider query per row per recomposition.
    var names by remember { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(version) {
        loading = true
        loadFailed = false
        try {
            val loaded = withContext(Dispatchers.IO) {
                val msgs = BlockedMessages.list(context)
                val nums = runCatching { spam.getAllBlocked() }.getOrDefault(emptyList())
                val resolved = (nums + msgs.map { it.address }).distinct()
                    .mapNotNull { n -> SmsThreads.displayNameOf(context, n)?.let { n to it } }.toMap()
                Triple(msgs, nums, resolved)
            }
            messages = loaded.first
            numbers = loaded.second
            names = loaded.third
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            loadFailed = true
        }
        loading = false
    }
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 8.dp)) {
            TextButton(onClick = onBack) { Text(stringResource(I18nR.string.hc_back)) }
            Text(stringResource(I18nR.string.au2_msg2_blocked_messages), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        when {
            loading && messages.isEmpty() && numbers.isEmpty() ->
                MessageLoadingIndicator(stringResource(I18nR.string.messages_loading))
            loadFailed && messages.isEmpty() && numbers.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(I18nR.string.hc_failed_try_again), modifier = Modifier.weight(1f).padding(16.dp),
                    color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { version++ }) { Text(stringResource(I18nR.string.hc_retry)) }
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
            if (numbers.isNotEmpty()) {
                item {
                    Text(
                        stringResource(I18nR.string.au2_msg2_blocked_numbers), style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                items(numbers, key = { "n$it" }) { n ->
                    ListItem(
                        supportingContent = if (names[n] != null) ({ Text(n) }) else null,
                        trailingContent = {
                            TextButton(enabled = busyKey == null, onClick = {
                                busyKey = "n$n"
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        updateBlockedWithFeedback(context, spam, n, false)
                                        BlockedMessages.restore(context, n)
                                    }
                                    busyKey = null
                                    version++
                                }
                            }) { Text(stringResource(I18nR.string.au2_msg2_unblock_number)) }
                        },
                    ) { Text(names[n] ?: n, maxLines = 1, overflow = TextOverflow.Ellipsis) }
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
                    trailingContent = {
                        TextButton(enabled = busyKey == null, onClick = { pendingDelete = m }) {
                            Text(stringResource(I18nR.string.hc_delete))
                        }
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
                ) {
                    Text(
                        names[m.address] ?: m.address,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            }
        }
    }
    pendingDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { if (busyKey == null) pendingDelete = null },
            containerColor = virtualAppPopup(),
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.messages_delete_blocked_confirm)) } },
            confirmButton = {
                TextButton(enabled = busyKey == null, onClick = {
                    busyKey = "m${m.id}"
                    scope.launch {
                        withContext(Dispatchers.IO) { BlockedMessages.delete(context, m.id) }
                        busyKey = null
                        pendingDelete = null
                        version++
                    }
                }) { Text(stringResource(I18nR.string.hc_delete)) }
            },
            dismissButton = {
                TextButton(enabled = busyKey == null, onClick = { pendingDelete = null }) { Text(stringResource(I18nR.string.hc_cancel)) }
            },
        )
    }
}

/**
 * The text and multimedia messages of the phone: the conversations, one conversation with a reply
 * field, and new messages.
 */
@Composable
fun MessagesScreen(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    shareConsumed: Boolean,
    onShareConsumed: () -> Unit,
    initialHandled: Boolean,
    onInitialHandled: () -> Unit,
    onOpenAppMenu: () -> Unit,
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
            try { roleLauncher.launch(SmsRole.settingsIntent()) } catch (_: Exception) { android.widget.Toast.makeText(context, I18nR.string.hc_failed_try_again, android.widget.Toast.LENGTH_LONG).show() }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isDefault = SmsRole.isDefault(context)
        granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    }

    if (!granted) {
        Box(Modifier.fillMaxSize()) {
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
            IconButton(onClick = onOpenAppMenu, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.comms_menu))
            }
        }
        return
    }

    var refresh by remember { mutableStateOf(0) }
    val messageLifecycle = LocalLifecycleOwner.current
    LaunchedEffect(messageLifecycle, context) {
        messageLifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            refresh++
            de.mm20.launcher2.comms.sms.observeMessageChanges(context).collect { refresh++ }
        }
    }
    var all by remember { mutableStateOf<List<SmsConversation>?>(null) }
    var inboxFailed by remember { mutableStateOf(false) }
    val inboxLoadToken = remember(refresh, isDefault) { Any() }
    var completedInboxLoad by remember { mutableStateOf<Any?>(null) }
    val inboxLoading = completedInboxLoad !== inboxLoadToken
    LaunchedEffect(inboxLoadToken) {
        inboxFailed = false
        try {
            all = withContext(Dispatchers.IO) { SmsThreads.conversations(context) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            inboxFailed = true
        }
        completedInboxLoad = inboxLoadToken
    }
    var openAddress by rememberSaveable { mutableStateOf<String?>(null) }
    var openSearchQuery by rememberSaveable { mutableStateOf("") }
    val drafts: MessageDraftsViewModel = viewModel()
    LaunchedEffect(drafts) { drafts.initialize(context) }
    var pendingDelete by remember { mutableStateOf<SmsConversation?>(null) }
    var deleteBusy by remember { mutableStateOf(false) }
    var deleteFailed by remember { mutableStateOf(false) }
    var newMessage by remember { mutableStateOf(false) }
    var showBlocked by remember { mutableStateOf(false) }
    val spam: SpamRepository = koinInject()
    var blockedCount by remember { mutableStateOf(0) }
    LaunchedEffect(refresh, showBlocked) { blockedCount = withContext(Dispatchers.IO) { BlockedMessages.count(context) } }
    var mutedKeys by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(refresh) { mutedKeys = withContext(Dispatchers.IO) { MutedConversations.mutedKeys(context) } }
    fun isMuted(c: SmsConversation) = MutedConversations.key(c.address) in mutedKeys

    fun isHidden(c: SmsConversation) = c.address.split(", ").any { HiddenContacts.matches(it, hidden) }
    // an existing conversation with a number, or a new one. The history of a hidden contact stays
    // closed while the hidden contacts are locked.
    fun conversationFor(number: String): SmsConversation {
        val existing = all?.firstOrNull { c -> c.address.split(", ").any { PhoneNumbers.match(it, number) } }
        return if (existing != null && (unlocked || !isHidden(existing))) existing
        else SmsConversation(-1, number, null, "", 0, 0)
    }

    fun openConversation(conversation: SmsConversation, query: String = "") {
        if (!shareConsumed) {
            drafts.appendShared(conversation.address, initialBody, initialAttachments.map(Uri::parse))
            onShareConsumed()
        }
        openSearchQuery = query
        openAddress = conversation.address
    }

    // Restore the selected address and consume a shared payload once per entry.
    LaunchedEffect(initialNumber, all, initialHandled, drafts.ready) {
        if (all == null || initialHandled || !drafts.ready) return@LaunchedEffect
        if (initialNumber.isNotBlank() && openAddress == null) openConversation(conversationFor(initialNumber))
        onInitialHandled()
    }
    val archived by settings.archivedConversations.collectAsStateWithLifecycle(emptyMap())
    val pinned by settings.pinnedConversations.collectAsStateWithLifecycle(emptyMap())
    var showArchived by remember { mutableStateOf(false) }
    fun convKey(address: String) = commsConversationKey(address)
    fun isArchived(c: SmsConversation) = archived.containsKey(convKey(c.address))
    fun isPinned(c: SmsConversation) = pinned.containsKey(convKey(c.address))
    val matches = remember { androidx.compose.runtime.mutableStateMapOf<String, Boolean>() }
    val searchToken = remember(refresh, searchQuery, all, hidden, unlocked) { Any() }
    var activeSearch by remember { mutableStateOf<Any?>(null) }
    var completedSearch by remember { mutableStateOf<Any?>(null) }
    val searchLoading = messageSearchPending(searchQuery, all != null, searchToken, completedSearch)
    LaunchedEffect(searchToken) {
        matches.clear()
        activeSearch = searchToken
        val list = all
        if (list != null && searchQuery.isNotBlank()) {
            for (c in list) {
                if (!unlocked && isHidden(c)) continue
                val found = withContext(Dispatchers.IO) {
                    try { SmsThreads.matchesConversation(context, c, searchQuery) }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (_: Exception) { de.mm20.launcher2.comms.search.TelosSearch.matches(searchQuery, c.name, c.address, c.snippet) }
                }
                matches[c.threadId.toString() + ":" + c.address] = found
            }
        }
        completedSearch = searchToken
    }
    val visibleAll = all?.filter { unlocked || !isHidden(it) }
        ?.filter { if (showArchived) isArchived(it) else !isArchived(it) }
    val searched = if (visibleAll == null || searchQuery.isBlank()) visibleAll else
        visibleAll.filter { c ->
            (if (messageSearchResultsCurrent(searchToken, activeSearch)) matches[c.threadId.toString() + ":" + c.address] else null)
                ?: de.mm20.launcher2.comms.search.TelosSearch.matches(searchQuery, c.name, c.address, c.snippet)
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

    if (!drafts.ready) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            androidx.compose.material3.CircularProgressIndicator()
        }
        return
    }
    val current = openAddress?.let { address ->
        all?.firstOrNull { it.address == address && (unlocked || !isHidden(it)) }
            ?: conversationFor(address)
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    val sideBySide = de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy.sideBySide(
        maxWidth.value,
        maxHeight.value,
        androidx.compose.ui.platform.LocalDensity.current.fontScale,
    )
    if (current != null && !sideBySide) {
        val address = current.address
        val draft = drafts.get(address)
        BackHandler { openAddress = null; refresh++ }
        ThreadView(
            conversation = current,
            isDefault = isDefault,
            draftSaveFailed = drafts.saveFailed,
            body = draft.body,
            onBody = { drafts.setBody(address, it) },
            attachments = draft.attachments,
            onAttachments = { drafts.setAttachments(address, it) },
            onBack = { openAddress = null; refresh++ },
            initialSearchQuery = openSearchQuery,
        )
        return@BoxWithConstraints
    }

    BackHandler(enabled = showArchived) { showArchived = false }
    var inboxMenuOpen by remember { mutableStateOf(false) }
    val showRootBack = de.mm20.launcher2.ui.component.scaffold.rememberCanShowTelosBackButton()
    val navigateBack = de.mm20.launcher2.ui.component.scaffold.rememberTelosNavigateBack()
    Row(Modifier.fillMaxSize()) {
    Box(Modifier.weight(if (sideBySide) 0.42f else 1f).fillMaxSize()) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        topBar = {
            Column(
                modifier = Modifier.windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                    )
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(start = if (showArchived || showRootBack) 4.dp else 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showArchived || showRootBack) {
                        IconButton(onClick = { if (showArchived) showArchived = false else navigateBack() }) {
                            Icon(painterResource(BaseR.drawable.arrow_back_24px), contentDescription = stringResource(I18nR.string.hc_back))
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        de.mm20.launcher2.ui.component.TelosCyberHeading {
                            Text(
                                stringResource(if (showArchived) I18nR.string.comms_archived else I18nR.string.hc_messages),
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { inboxMenuOpen = true }) {
                            Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.comms_menu))
                        }
                        DropdownMenu(
                            expanded = inboxMenuOpen,
                            onDismissRequest = { inboxMenuOpen = false },
                            containerColor = virtualAppPopup(),
                        ) {
                            if (!showArchived) DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.comms_archived)) },
                                onClick = { inboxMenuOpen = false; showArchived = true },
                            )
                            if (blockedCount > 0) DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.au2_msg2_blocked_messages_count, blockedCount)) },
                                onClick = { inboxMenuOpen = false; showBlocked = true },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(I18nR.string.comms_menu)) },
                                onClick = { inboxMenuOpen = false; onOpenAppMenu() },
                            )
                        }
                    }
                }
                TelosSearchBar(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = stringResource(I18nR.string.tsp_search_messages),
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { newMessage = true },
                icon = { Icon(painterResource(BaseR.drawable.sms_24px), contentDescription = null) },
                text = { Text(stringResource(I18nR.string.hc_new_message)) },
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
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
        if (inboxLoading && shown != null) MessageLoadingIndicator(stringResource(I18nR.string.messages_loading))
        if (searchLoading && !shown.isNullOrEmpty()) MessageLoadingIndicator(stringResource(I18nR.string.messages_searching))
        if (inboxFailed && !shown.isNullOrEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(I18nR.string.hc_failed_try_again), modifier = Modifier.weight(1f).padding(16.dp),
                color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { refresh++ }) { Text(stringResource(I18nR.string.hc_retry)) }
        }
        when {
            inboxFailed && shown.isNullOrEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(I18nR.string.hc_failed_try_again), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { refresh++ }) { Text(stringResource(I18nR.string.hc_retry)) }
                }
            }
            shown == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                MessageLoadingIndicator(stringResource(I18nR.string.messages_loading))
            }
            shown.isEmpty() && searchLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                MessageLoadingIndicator(stringResource(I18nR.string.messages_searching))
            }
            shown.isEmpty() && searchQuery.isNotBlank() -> SearchEmptyState(searchQuery, onClear = onClearSearch)
            shown.isEmpty() -> EmptyCommsTab(stringResource(I18nR.string.au_messages_no_conversations), stringResource(I18nR.string.au_messages_no_conversations_hint))
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(shown, key = { it.threadId.toString() + it.address }) { c ->
                    val pinnedLabel = stringResource(I18nR.string.messages_pinned)
                    val mutedLabel = stringResource(I18nR.string.messages_muted)
                    val unreadLabel = if (c.unread > 0) stringResource(I18nR.string.messages_unread_count, c.unread) else ""
                    val dismiss = androidx.compose.material3.rememberSwipeToDismissBoxState(
                        confirmValueChange = { value ->
                            when (value) {
                                androidx.compose.material3.SwipeToDismissBoxValue.EndToStart -> {
                                    val archiving = !isArchived(c)
                                    settings.setConversationArchived(c.address, archiving)
                                    android.widget.Toast.makeText(
                                        context,
                                        if (archiving) I18nR.string.comms_archived else I18nR.string.comms_unarchive_conversation,
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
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
                                Icon(
                                    icon,
                                    contentDescription = null,
                                    tint = if (dismiss.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.EndToStart)
                                        MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondary,
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                    Surface(
                        onClick = { openConversation(c, searchQuery) },
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.heightIn(min = 72.dp).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CommsAvatar(displayName(c), photoUri = c.photoUri, size = 44.dp)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (isPinned(c)) Text(
                                        "📌",
                                        modifier = Modifier.semantics { contentDescription = pinnedLabel },
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    Text(
                                        highlightedCommsText(displayName(c), searchQuery),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (c.unread > 0) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (isMuted(c)) Text(mutedLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(shortDate(c.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        highlightedCommsText(c.snippet, searchQuery),
                                        modifier = Modifier.weight(1f),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (c.unread > 0) androidx.compose.material3.Badge(
                                        modifier = Modifier.semantics { contentDescription = unreadLabel },
                                    ) { Text(c.unread.toString()) }
                                }
                            }
                            Box {
                                var cardMenuOpen by remember { mutableStateOf(false) }
                                IconButton(onClick = { cardMenuOpen = true }) {
                                    Icon(painterResource(BaseR.drawable.more_vert_24px), contentDescription = stringResource(I18nR.string.comms_menu))
                                }
                                androidx.compose.material3.DropdownMenu(
                                    expanded = cardMenuOpen,
                                    onDismissRequest = { cardMenuOpen = false },
                                    containerColor = virtualAppPopup(),
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(if (isArchived(c)) I18nR.string.comms_unarchive_conversation else I18nR.string.comms_archive_conversation)) },
                                        onClick = {
                                            cardMenuOpen = false
                                            settings.setConversationArchived(c.address, !isArchived(c))
                                        },
                                        leadingIcon = { Icon(painterResource(if (isArchived(c)) BaseR.drawable.unarchive_24px else BaseR.drawable.archive_24px), contentDescription = null) },
                                    )
                                    androidx.compose.material3.DropdownMenuItem(
                                        text = { Text(if (isPinned(c)) stringResource(I18nR.string.comms_unpin_conversation) else stringResource(I18nR.string.comms_pin_conversation)) },
                                        onClick = {
                                            cardMenuOpen = false
                                            settings.setConversationPinned(c.address, !isPinned(c))
                                        },
                                        leadingIcon = { Icon(painterResource(BaseR.drawable.add_24px), contentDescription = null) }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(if (isMuted(c)) I18nR.string.messages_unmute_conversation else I18nR.string.messages_mute_conversation)) },
                                        onClick = {
                                            cardMenuOpen = false
                                            val mute = !isMuted(c)
                                            mutedKeys = if (mute) mutedKeys + MutedConversations.key(c.address)
                                                else mutedKeys - MutedConversations.key(c.address)
                                            sendScope.launch(Dispatchers.IO) { MutedConversations.setMuted(context, c.address, mute) }
                                        },
                                        leadingIcon = { Icon(painterResource(BaseR.drawable.volume_up_24px), contentDescription = null) },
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
                                                deleteFailed = false
                                                pendingDelete = c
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

    pendingDelete?.let { conversation ->
        AlertDialog(
            onDismissRequest = { if (!deleteBusy) pendingDelete = null },
            containerColor = virtualAppPopup(),
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.comms_delete_conversation)) } },
            text = { if (deleteFailed) Text(stringResource(I18nR.string.messages_delete_failed), color = MaterialTheme.colorScheme.error) },
            confirmButton = {
                TextButton(enabled = !deleteBusy, onClick = {
                    deleteBusy = true
                    sendScope.launch {
                        val ok = withContext(Dispatchers.IO) { SmsStore.deleteThread(context, conversation.threadId, conversation.address) }
                        refresh++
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

    if (newMessage) {
        var number by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newMessage = false },
            containerColor = virtualAppPopup(),
            title = { TelosCyberHeading {  Text(stringResource(I18nR.string.hc_new_message))  } },
            text = { OutlinedTextField(number, { number = it }, label = { Text(stringResource(I18nR.string.hc_number)) },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone),
                singleLine = true) },
            confirmButton = {
                TextButton(enabled = number.any { it.isDigit() }, onClick = {
                    val n = number.trim()
                    newMessage = false
                    openConversation(conversationFor(n))
                }) { Text(stringResource(I18nR.string.hc_write)) }
            },
            dismissButton = { TextButton(onClick = { newMessage = false }) { Text(stringResource(I18nR.string.hc_cancel)) } },
        )
    }
    }
    }
    if (sideBySide) {
        androidx.compose.material3.VerticalDivider()
        Box(Modifier.weight(0.58f).fillMaxSize()) {
            if (current != null) {
                val address = current.address
                val draft = drafts.get(address)
                ThreadView(
                    conversation = current,
                    isDefault = isDefault,
                    draftSaveFailed = drafts.saveFailed,
                    body = draft.body,
                    onBody = { drafts.setBody(address, it) },
                    attachments = draft.attachments,
                    onAttachments = { drafts.setAttachments(address, it) },
                    onBack = { openAddress = null; refresh++ },
                    initialSearchQuery = openSearchQuery,
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        stringResource(I18nR.string.hc_messages),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    }
    }
}

@Composable
fun MessageLoadingIndicator(label: String) {
    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
