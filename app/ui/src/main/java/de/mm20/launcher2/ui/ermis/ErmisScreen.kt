package de.mm20.launcher2.ui.ermis

import de.mm20.launcher2.ui.component.virtualAppPopup
import de.mm20.launcher2.ui.component.TelosCyberHeading
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

import android.net.Uri
import android.content.Intent
import android.widget.Toast
import android.provider.ContactsContract
import androidx.compose.foundation.lazy.LazyColumn
import kotlinx.coroutines.flow.first
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.luminance
import de.mm20.launcher2.ui.locals.LocalBackStack
import android.accounts.AccountManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.Manifest
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.navigation3.runtime.NavKey
import de.mm20.launcher2.comms.ermis.*
import de.mm20.launcher2.ui.component.TelosCyber
import de.mm20.launcher2.ui.component.TelosTechPill
import de.mm20.launcher2.ui.component.telosTechSurface
import de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy
import de.mm20.launcher2.ui.layout.UiSpacing
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.UUID

internal fun ermisPasswordKeyboardOptions() = androidx.compose.foundation.text.KeyboardOptions(
    keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
    autoCorrectEnabled = false,
)

// Local search operators (Gmail/K-9 style) over already-loaded messages only;
// server search stays the explicit button. Unknown tokens fall back to plain text.
internal fun ermisMatchesQuery(message: ErmisMessage, query: String): Boolean {
    val tokens = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return tokens.all { token ->
        val lower = token.lowercase()
        when {
            lower.startsWith("from:") -> message.from.contains(token.drop(5), true)
            lower.startsWith("subject:") -> message.subject.contains(token.drop(8), true)
            lower == "is:unread" -> !message.read
            lower == "is:read" -> message.read
            lower == "is:starred" -> message.starred
            lower == "has:attachment" -> message.attachments.isNotEmpty()
            else -> listOf(message.from, message.subject, message.preview, message.body)
                .any { it.contains(token, true) }
        }
    }
}

internal fun ermisValidRecipients(value: String): Boolean =
    value.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        .all { it.matches(Regex("[^@\\s]+@[^@\\s]+")) && !it.endsWith('.') }

@Serializable
data object ErmisRoute : NavKey

@Composable
fun ErmisScreen() {
    // VirtualAppTheme deliberately clears surface colors. Reconstruct readable mail surfaces
    // from a tonal container before applying translucency; text must never sit on raw wallpaper.
    val inherited = MaterialTheme.colorScheme
    val dark = inherited.onSurface.luminance() > .5f
    val paper = if (dark) androidx.compose.ui.graphics.Color(0xFF141A20) else androidx.compose.ui.graphics.Color(0xFFF6F8FC)
    val ink = if (dark) androidx.compose.ui.graphics.Color(0xFFE6EAF0) else androidx.compose.ui.graphics.Color(0xFF18212A)
    val colors = remember(inherited, dark) { inherited.copy(surface = paper, background = paper,
        surfaceContainer = paper, surfaceContainerLow = paper, surfaceContainerHigh = paper,
        surfaceContainerHighest = paper, onSurface = ink, onBackground = ink,
        onSurfaceVariant = ink.copy(alpha = .78f)) }
    MaterialTheme(colorScheme = colors) {
        Surface(color = androidx.compose.ui.graphics.Color.Transparent, modifier = Modifier.fillMaxSize()) { ErmisMailbox() }
    }
}

@Composable
internal fun ErmisMailboxHeader(
    mailbox: String,
    query: String,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onFontSize: () -> Unit,
    onAccounts: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), contentAlignment = Alignment.TopCenter) {
        Surface(
            modifier = Modifier.widthIn(max = de.mm20.launcher2.ui.layout.AdaptiveLayoutPolicy.ContentWidth.dp)
                .fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(BaseR.drawable.arrow_back_24px), stringResource(I18nR.string.hc_close))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(I18nR.string.ermis_title), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(mailbox, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onFontSize) {
                        Icon(painterResource(BaseR.drawable.settings_24px), stringResource(I18nR.string.per_app_font_size))
                    }
                    IconButton(onClick = onAccounts) {
                        Icon(painterResource(BaseR.drawable.person_24px), stringResource(I18nR.string.ermis_accounts))
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    label = { Text(stringResource(I18nR.string.ermis_search)) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = androidx.compose.ui.text.input.ImeAction.Search, autoCorrectEnabled = false),
                    trailingIcon = if (query.isEmpty()) null else {
                        { IconButton(onClick = { onQueryChange("") }) {
                            Icon(painterResource(BaseR.drawable.close_24px), stringResource(I18nR.string.ermis_clear_search)) } }
                    },
                )
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ErmisMailbox() {
    val context = LocalContext.current
    val (compactList, setCompactList) = de.mm20.launcher2.ui.component.rememberCompactList("ermis")
    val activity = LocalActivity.current
    val backStack = LocalBackStack.current
    val repository = remember { ErmisRepository.get(context.applicationContext) }
    val state by repository.state.collectAsState()
    val scope = rememberCoroutineScope()
    var accountId by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var starred by rememberSaveable { mutableStateOf(false) }
    var accounts by remember { mutableStateOf(false) }
    var showPinnedActions by rememberSaveable { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var reconnecting by remember { mutableStateOf<ErmisAccount?>(null) }
    var composing by remember { mutableStateOf(false) }
    var showingDrafts by rememberSaveable { mutableStateOf(false) }
    var deletingDraft by remember { mutableStateOf<ErmisSavedDraft?>(null) }
    var removingAccount by remember { mutableStateOf<ErmisAccount?>(null) }
    var editingDraft by remember { mutableStateOf<ErmisSavedDraft?>(null) }
    var reply by remember { mutableStateOf<ErmisMessage?>(null) }
    var replyAll by remember { mutableStateOf(false) }
    var forwarding by remember { mutableStateOf<ErmisForwardSource?>(null) }
    var mailboxId by rememberSaveable { mutableStateOf("INBOX") }
    var foldersOpen by remember { mutableStateOf(false) }
    var editingFolder by remember { mutableStateOf<ErmisFolder?>(null) }
    var folderEditorOpen by remember { mutableStateOf(false) }
    var folderName by rememberSaveable { mutableStateOf("") }
    var moving by remember { mutableStateOf<ErmisMessage?>(null) }
    var moveTarget by remember { mutableStateOf<Pair<ErmisMessage, ErmisFolder>?>(null) }
    var serverResults by remember { mutableStateOf<Set<Long>?>(null) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<ErmisMessage?>(null) }
    fun task(block: suspend () -> Unit) { scope.launch { try { block(); repository.state.value.error?.let { error = it } } catch (e: CancellationException) { throw e } catch (_: Exception) { error = repository.state.value.error ?: context.getString(I18nR.string.ermis_operation_failed) } } }
    fun selectAccount(id: String?) {
        accountId = id; mailboxId = "INBOX"; serverResults = null; selected = null
        if (id != null) task { repository.loadFolders(id); repository.sync(id) }
        else task { repository.sync() }
    }
    LaunchedEffect(Unit) {
        val initial = repository.state.first { !it.loading }
        if (initial.accounts.isNotEmpty()) task { repository.sync() }
    }
    val accountFolders = remember(state.folders, accountId) { state.folders.filter { it.accountId == accountId } }
    val visible = remember(state.messages, accountId, mailboxId, starred, query, serverResults) { state.messages.filter { message ->
        (accountId == null || message.accountId == accountId) && (starred || message.folder == mailboxId) &&
            (serverResults == null || message.uid in serverResults.orEmpty()) && (!starred || message.starred) &&
            (serverResults != null || query.isBlank() || ermisMatchesQuery(message, query))
    }.sortedByDescending { it.date } }
    val visibleDrafts = remember(state.drafts, accountId, query) {
        state.drafts.filter { draft -> (accountId == null || draft.accountId == accountId) &&
            (query.isBlank() || listOf(draft.to, draft.cc, draft.bcc, draft.subject, draft.body).any { it.contains(query, true) }) }
    }
    val conversations = remember(visible) { ErmisConversations.group(visible) }
    val selectedConversation = remember(state.messages, selected?.accountId, selected?.folder, selected?.uid) { ErmisConversations.group(state.messages.filter { it.accountId == selected?.accountId }).firstOrNull { thread -> thread.any { it.accountId == selected?.accountId && it.folder == selected?.folder && it.uid == selected?.uid } }.orEmpty() }
    val dateFormatter = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val timeFormatter = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }
    fun listDate(date: Long): String {
        val then = Calendar.getInstance().apply { timeInMillis = date }
        val now = Calendar.getInstance()
        val sameDay = then.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        return if (sameDay) timeFormatter.format(Date(date)) else dateFormatter.format(Date(date))
    }
    // Folder targets for swipe actions; load once per account set.
    // Include the reconnect state in the key: a newly reconnected account with
    // the same ID needs a fresh catalog, while locked accounts should not be queried.
    val folderAccountIds = state.accounts.filterNot { it.needsReconnect }.map { it.id }.sorted()
    LaunchedEffect(folderAccountIds) {
        folderAccountIds.forEach { id ->
            try { repository.loadFolders(id) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Keep the last successfully cached catalog. */ }
        }
    }
    var showFontDialog by remember { mutableStateOf(false) }
    if (showFontDialog) {
        de.mm20.launcher2.ui.component.PerAppFontScaleDialog(
            appKey = "ermis",
            appName = stringResource(I18nR.string.ermis_title),
            onDismiss = { showFontDialog = false }
        )
    }
    @Composable
    fun MessageDetail(inline: Boolean, modifier: Modifier = Modifier) {
        val message = selected ?: return
        BackHandler(enabled = inline) { selected = null }

        val messageFolders = remember(state.folders, message.accountId) {
            state.folders.filter { it.accountId == message.accountId }
        }
        fun isSelected(expected: ErmisMessage): Boolean = selected?.let {
            it.accountId == expected.accountId && it.folder == expected.folder && it.uid == expected.uid
        } == true

        MessageDialog(
            message,
            conversation = selectedConversation,
            inline = inline,
            modifier = modifier,
            folders = messageFolders,
            onSelect = { other ->
                selected = other
                task {
                    val loaded = repository.loadMessage(other.accountId, other.uid, other.folder) ?: other
                    if (isSelected(other)) selected = loaded
                }
            },
            onDismiss = { selected = null },
            onReply = { editingDraft = null; replyAll = false; forwarding = null; reply = message; selected = null; composing = true },
            onReplyAll = { editingDraft = null; replyAll = true; forwarding = null; reply = message; selected = null; composing = true },
            onForward = { task {
                val source = repository.forwardSource(message.accountId, message.folder, message.uid)
                editingDraft = null; replyAll = false; forwarding = source; reply = message; selected = null; composing = true
            } },
            onMarkUnread = { task {
                repository.setRead(message.accountId, message.uid, false, message.folder)
                if (isSelected(message)) selected = null
            } },
            onMove = { target -> moveTarget = message to target },
            onMoveAny = { moving = message; task { repository.loadFolders(message.accountId) } },
            onSaveNote = { value -> task {
                repository.saveNote(message.accountId, message.uid, value, message.folder)
                if (isSelected(message)) selected = selected?.copy(note = value)
            } },
            onDownload = { attachment, uri -> task {
                repository.downloadAttachment(message.accountId, message.uid, attachment.index, uri, message.folder)
            } },
        )
    }

    @Composable
    fun MailboxList(modifier: Modifier) {
        Scaffold(modifier = modifier, containerColor = androidx.compose.ui.graphics.Color.Transparent,
            topBar = {
                ErmisMailboxHeader(
                    mailbox = when {
                        showingDrafts -> stringResource(I18nR.string.ermis_drafts)
                        starred -> stringResource(I18nR.string.ermis_starred)
                        mailboxId == "INBOX" -> stringResource(I18nR.string.ermis_inbox)
                        else -> state.folders.firstOrNull { it.id == mailboxId && (accountId == null || it.accountId == accountId) }?.name ?: mailboxId
                    },
                    query = query,
                    onQueryChange = { query = it; serverResults = null },
                    onBack = { backStack.removeLastOrNull() },
                    onFontSize = { showFontDialog = true },
                    onAccounts = { accounts = true },
                )
            },
            floatingActionButton = { if (state.accounts.isNotEmpty()) ExtendedFloatingActionButton(
                onClick = { editingDraft = null; reply = null; replyAll = false; forwarding = null; composing = true }, icon = { Icon(painterResource(BaseR.drawable.edit_24px), null) },
                text = { Text(stringResource(I18nR.string.ermis_compose)) }) }
        ) { padding ->
          androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = state.loading && state.accounts.isNotEmpty(),
            onRefresh = { task { repository.sync(accountId, mailboxId); serverResults = null } },
            modifier = Modifier.fillMaxSize().padding(padding),
          ) {
          LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 104.dp), verticalArrangement = Arrangement.spacedBy(if (compactList) 0.dp else 4.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TelosTechPill(stringResource(I18nR.string.ermis_inbox), !starred && !showingDrafts && mailboxId == "INBOX", { starred = false; showingDrafts = false; mailboxId = "INBOX"; serverResults = null; selected = null; task { repository.sync(accountId) } }, accentColor = TelosCyber.NeonCyan)
                        TelosTechPill(stringResource(I18nR.string.ermis_starred), starred && !showingDrafts, { starred = true; showingDrafts = false; serverResults = null; selected = null }, accentColor = TelosCyber.NeonOrange)
                        TelosTechPill(stringResource(I18nR.string.ermis_drafts), showingDrafts, { showingDrafts = true; serverResults = null; selected = null }, accentColor = TelosCyber.NeonMagenta)
                        TextButton(onClick = { task { repository.sync(accountId, mailboxId); serverResults = null } }, enabled = !state.loading && state.accounts.isNotEmpty()) { Text(stringResource(I18nR.string.ermis_sync)) }
                        de.mm20.launcher2.ui.component.ListDensityControl(compactList, setCompactList)
                        TextButton(onClick = { showPinnedActions = true }) { Text("${stringResource(I18nR.string.notes_pin)} · ${stringResource(I18nR.string.action_more_actions)}") }
                    }
                    de.mm20.launcher2.ui.component.TelosPinnedActions(
                        key = "ermis.shortcuts",
                        editing = showPinnedActions,
                        onDismiss = { showPinnedActions = false },
                        actions = buildList {
                            add(de.mm20.launcher2.ui.component.TelosHudAction("accounts", BaseR.drawable.person_24px, stringResource(I18nR.string.ermis_accounts)) { accounts = true })
                            add(de.mm20.launcher2.ui.component.TelosHudAction("starred", BaseR.drawable.star_24px, stringResource(I18nR.string.ermis_starred), selected = starred && !showingDrafts) { starred = true; showingDrafts = false; serverResults = null; selected = null })
                            add(de.mm20.launcher2.ui.component.TelosHudAction("drafts", BaseR.drawable.draft_24px, stringResource(I18nR.string.ermis_drafts), selected = showingDrafts) { showingDrafts = true; serverResults = null; selected = null })
                            if (state.accounts.isNotEmpty() && !state.loading) {
                                add(de.mm20.launcher2.ui.component.TelosHudAction("sync", BaseR.drawable.autorenew_24px, stringResource(I18nR.string.ermis_sync)) { task { repository.sync(accountId, mailboxId); serverResults = null } })
                                add(de.mm20.launcher2.ui.component.TelosHudAction("folders", BaseR.drawable.folder_24px, stringResource(I18nR.string.ermis_folders)) { foldersOpen = true; accountId?.let { id -> task { repository.loadFolders(id) } } })
                            }
                        },
                    )
                    val selectedAccounts = if (accountId == null) state.accounts else state.accounts.filter { it.id == accountId }
                    val lastSync = if (!showingDrafts && selectedAccounts.none { it.needsReconnect })
                        de.mm20.launcher2.comms.ermis.ErmisSyncTimePolicy.lastForAccounts(state.syncTimes, selectedAccounts.map { it.id }, mailboxId)
                    else null
                    if (lastSync != null) {
                        Text(
                            stringResource(I18nR.string.au3_commsfreeze_last_sync,
                                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(lastSync))),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (state.accounts.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(accountId == null, onClick = { selectAccount(null) }, label = { Text(stringResource(I18nR.string.ermis_all_accounts)) })
                            state.accounts.forEach { account -> FilterChip(accountId == account.id, onClick = { selectAccount(account.id) }, label = { Text(account.email) }) }
                        }
                    }
                    if (state.accounts.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(enabled = !state.loading, onClick = { foldersOpen = true; accountId?.let { id -> task { repository.loadFolders(id) } } }) { Text(stringResource(I18nR.string.ermis_folders)) }
                            if (accountId != null && query.isNotBlank()) TextButton(enabled = !state.loading, onClick = {
                                val id = accountId ?: return@TextButton
                                val searchedFolder = mailboxId
                                val searchedQuery = query
                                task {
                                    val matches = repository.serverSearch(id, searchedFolder, searchedQuery).map { it.uid }.toSet()
                                    if (accountId == id && mailboxId == searchedFolder && query == searchedQuery) serverResults = matches
                                }
                            }) { Text(stringResource(I18nR.string.ermis_search_server)) }
                            if (serverResults != null) FilterChip(true, onClick = { serverResults = null }, label = { Text(stringResource(I18nR.string.ermis_show_folder)) })
                        }
                        if (!showingDrafts) {
                            val unread = visible.count { !it.read }
                            Text((if (serverResults != null) stringResource(I18nR.string.ermis_server_results)
                                else if (starred) stringResource(I18nR.string.ermis_starred)
                                else state.folders.firstOrNull { it.id == mailboxId && (accountId == null || it.accountId == accountId) }?.name
                                    ?: if (mailboxId == "INBOX") stringResource(I18nR.string.ermis_inbox) else mailboxId) +
                                if (unread > 0) " · " + stringResource(I18nR.string.ermis_unread_count, unread) else "",
                                style = MaterialTheme.typography.labelLarge)
                        }
                        if (query.isNotBlank()) Text(stringResource(I18nR.string.ermis_search_operators_help), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (accountId != null && query.isNotBlank()) Text(stringResource(I18nR.string.ermis_search_server_help), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (state.accounts.isEmpty() && state.loading) item {
                Row(Modifier.fillMaxWidth().padding(24.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text(stringResource(I18nR.string.ermis_loading))
                }
            }
            if (state.accounts.isEmpty() && !state.loading) item {
                ElevatedCard(modifier = Modifier.fillMaxWidth().padding(16.dp), onClick = { adding = true }) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(I18nR.string.ermis_add_account), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(I18nR.string.ermis_native_intro))
                    }
                }
            }
            if (state.accounts.isNotEmpty() && !state.loading && ((showingDrafts && visibleDrafts.isEmpty()) || (!showingDrafts && visible.isEmpty()))) item {
                Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(when {
                        query.isNotBlank() -> I18nR.string.ermis_search_no_results
                        showingDrafts -> I18nR.string.ermis_drafts_empty
                        starred -> I18nR.string.ermis_starred_empty
                        else -> I18nR.string.ermis_empty
                    }))
                    if (query.isNotBlank()) TextButton(onClick = { query = ""; serverResults = null }) { Text(stringResource(I18nR.string.ermis_clear_search)) }
                    else if (!showingDrafts) TextButton(onClick = { task { repository.sync(accountId, mailboxId) } }) { Text(stringResource(I18nR.string.ermis_sync)) }
                }
            }
            if (showingDrafts) items(visibleDrafts, key = { "draft:${it.id}" }) { draft ->
                ListItem(supportingContent = { Text(draft.to.ifBlank { draft.cc.ifBlank { draft.bcc } } + "\n" + draft.body.take(160), maxLines = 3) },
                    leadingContent = { Icon(painterResource(BaseR.drawable.draft_24px), null) },
                    trailingContent = { IconButton(onClick = { deletingDraft = draft }) { Icon(painterResource(BaseR.drawable.delete_24px), stringResource(I18nR.string.hc_delete)) } },
                    modifier = Modifier.clickable { editingDraft = draft; reply = null; replyAll = false; forwarding = draft.forwardSource; composing = true }) { Text(draft.subject.ifBlank { stringResource(I18nR.string.ermis_no_subject) }, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
            }
            if (!showingDrafts) items(conversations, key = { "${it.first().accountId}:${it.first().folder}:${it.first().uid}" }) { conversation ->
                val message = conversation.first()
                val archiveFolder = ErmisMailboxPolicy.archiveTarget(message, state.folders)
                val trashFolder = ErmisMailboxPolicy.roleTarget(message, state.folders, ErmisFolderRole.TRASH)
                val currentMessage by rememberUpdatedState(message)
                val currentArchive by rememberUpdatedState(archiveFolder)
                val currentTrash by rememberUpdatedState(trashFolder)
                val swipeState = androidx.compose.material3.rememberSwipeToDismissBoxState(
                    confirmValueChange = { value ->
                        // Spring back: swipe only opens the existing move confirmation,
                        // so TalkBack/keyboard users keep the labelled detail actions.
                        when (value) {
                            androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd ->
                                currentArchive?.let { moveTarget = currentMessage to it }
                            androidx.compose.material3.SwipeToDismissBoxValue.EndToStart ->
                                currentTrash?.let { moveTarget = currentMessage to it }
                            else -> {}
                        }
                        false
                    },
                )
                androidx.compose.material3.SwipeToDismissBox(
                    state = swipeState,
                    enableDismissFromStartToEnd = archiveFolder != null,
                    enableDismissFromEndToStart = trashFolder != null,
                    modifier = Modifier.padding(horizontal = 12.dp),
                    backgroundContent = {
                        val toEnd = swipeState.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd
                        Box(Modifier.fillMaxSize().background(
                            if (toEnd) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                            MaterialTheme.shapes.medium).padding(horizontal = 20.dp),
                            contentAlignment = if (toEnd) Alignment.CenterStart else Alignment.CenterEnd) {
                            if (swipeState.dismissDirection != androidx.compose.material3.SwipeToDismissBoxValue.Settled) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(painterResource(if (toEnd) BaseR.drawable.archive_24px else BaseR.drawable.delete_24px), null)
                                    Text(stringResource(if (toEnd) I18nR.string.ermis_archive else I18nR.string.ermis_trash))
                                }
                            }
                        }
                    },
                ) {
                Card(
                    Modifier
                        .fillMaxWidth()
                        .telosTechSurface(borderColor = TelosCyber.accentFor(message.uid.hashCode()), shape = MaterialTheme.shapes.medium),
                    colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                ) {
                    Row(Modifier.fillMaxWidth().clickable {
                        selected = message
                        task { val loaded = repository.loadMessage(message.accountId, message.uid, message.folder) ?: message; if (selected?.accountId == message.accountId && selected?.folder == message.folder && selected?.uid == message.uid) selected = loaded; repository.loadFolders(message.accountId) }
                    }.heightIn(min = 48.dp).padding(if (compactList) 8.dp else 14.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) { Text(message.from.firstOrNull()?.uppercase() ?: "@", color = MaterialTheme.colorScheme.onSecondaryContainer) }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (!message.read) Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape)
                                    .semantics { contentDescription = context.getString(I18nR.string.ermis_unread) })
                                Text(message.from, fontWeight = if (message.read) FontWeight.Normal else FontWeight.Bold,
                                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            }
                            Text(message.subject.ifBlank { context.getString(I18nR.string.ermis_no_subject) }, style = MaterialTheme.typography.titleMedium, fontWeight = if (message.read) FontWeight.Normal else FontWeight.SemiBold, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(message.preview, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(listDate(message.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (conversation.size > 1) Text(stringResource(I18nR.string.ermis_conversation_count, conversation.size), style = MaterialTheme.typography.labelSmall)
                        }
                        if (message.attachments.isNotEmpty()) Icon(painterResource(BaseR.drawable.attach_file_24px),
                            stringResource(I18nR.string.ermis_has_attachment), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        IconToggleButton(checked = message.starred, onCheckedChange = { task { repository.star(message.accountId, message.uid, it, message.folder) } }) { Icon(painterResource(BaseR.drawable.star_24px), stringResource(if (message.starred) I18nR.string.ermis_remove_star else I18nR.string.ermis_add_star), tint = if (message.starred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                }
            }
          }
          }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding()) {
        val showPane = selected != null && AdaptiveLayoutPolicy.sideBySide(
            (maxWidth - UiSpacing.Content * 2).value,
            maxHeight.value,
            LocalDensity.current.fontScale,
        )
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(if (showPane) UiSpacing.Gap else 0.dp)) {
            MailboxList(Modifier.weight(1f))
            MessageDetail(showPane, if (showPane) Modifier.weight(1f).padding(end = UiSpacing.Content) else Modifier)
        }
    }
    if (accounts) AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { accounts = false }, title = { TelosCyberHeading {  Text(stringResource(I18nR.string.ermis_accounts))  } }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.accounts.forEach { account ->
                Text(account.email, style = MaterialTheme.typography.titleMedium)
                Text("IMAP ${account.imapHost}:${account.imapPort}\nSMTP ${account.smtpHost}:${account.smtpPort}", style = MaterialTheme.typography.bodySmall)
                val googleAccount = account.googleAccount
                if (googleAccount != null && activity != null) TextButton(enabled = !state.loading, onClick = {
                    task { repository.addAccount(account, ErmisGoogleAuth.consent(activity, googleAccount)); repository.sync(account.id) }
                }) { Text(stringResource(I18nR.string.ermis_google_sign_in)) }
                if (account.needsReconnect && googleAccount == null) {
                    TextButton(enabled = !state.loading, onClick = {
                        reconnecting = account
                        accounts = false
                        adding = true
                    }) { Text(stringResource(I18nR.string.ermis_connect)) }
                }
                TextButton(onClick = { removingAccount = account }) { Text(stringResource(I18nR.string.ermis_remove)) }
            }
            Button(onClick = { reconnecting = null; adding = true; accounts = false }) { Text(stringResource(I18nR.string.ermis_add_account)) }
            OutlinedButton(onClick = {
                accounts = false
                backStack.add(PrivacyMailboxesRoute)
            }) { Text(stringResource(I18nR.string.privacy_mailboxes_title)) }
            SavedPrivacyMailboxButtons()
        }
    }, confirmButton = { TextButton(onClick = { accounts = false }) { Text(stringResource(I18nR.string.hc_close)) } })
    if (adding) AddAccountDialog(
        busy = state.loading,
        onDismiss = { adding = false; reconnecting = null },
        onAuthError = { error = context.getString(I18nR.string.ermis_google_unavailable) },
        reconnecting = reconnecting,
    ) { account, password ->
        task {
            repository.addAccount(account, password)
            adding = false
            reconnecting = null
            if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            repository.sync(account.id)
        }
    }
    fun closeComposer() { composing = false; reply = null; editingDraft = null; forwarding = null; replyAll = false }
    if (composing) ComposeDialog(state.accounts, accountId, reply, replyAll, forwarding, editingDraft, state.loading,
        onDismiss = { closeComposer() },
        onAutosave = { id, draft -> repository.saveDraft(id, draft); Unit },
        onSave = { id, draft, finished -> task { try { repository.saveDraft(id, draft); closeComposer() } finally { finished() } } },
        onDiscard = { id, finished -> task { try { repository.deleteDraft(id); closeComposer() } finally { finished() } } },
        onSend = { id, draft, finished -> task {
            try {
                repository.send(draft)
                val sentWarning = repository.state.value.error
                closeComposer() // SMTP already accepted the mail; never leave Send available during cache cleanup.
                if (repository.state.value.drafts.any { it.id == id }) repository.deleteDraft(id)
                error = sentWarning
            } finally { finished() }
        } })
    if (foldersOpen) AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { foldersOpen = false }, title = { TelosCyberHeading {  Text(stringResource(I18nR.string.ermis_folders))  } }, text = {
        LazyColumn(Modifier.heightIn(max = 480.dp)) {
            if (accountId == null) {
                item { Text(stringResource(I18nR.string.ermis_select_account)) }
                items(state.accounts, key = { it.id }) { account -> TextButton(enabled = !state.loading, onClick = { selectAccount(account.id) }) { Text(account.email) } }
            } else {
                item { TextButton(enabled = !state.loading, onClick = {
                    editingFolder = null; folderName = ""; folderEditorOpen = true; foldersOpen = false
                }) { Text(stringResource(I18nR.string.hc_new_folder)) } }
                items(accountFolders, key = { it.id }) { folder ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(modifier = Modifier.weight(1f), enabled = !state.loading, onClick = { mailboxId = folder.id; foldersOpen = false; serverResults = null; showingDrafts = false; starred = false; selected = null; query = ""; task { repository.sync(accountId, folder.id) } }) { Text(folder.name) }
                        if (folder.role == ErmisFolderRole.OTHER) TextButton(enabled = !state.loading, onClick = {
                            editingFolder = folder; folderName = folder.id; folderEditorOpen = true; foldersOpen = false
                        }) { Text(stringResource(I18nR.string.hc_rename)) }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { foldersOpen = false }) { Text(stringResource(I18nR.string.hc_close)) } })
    if (folderEditorOpen) AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { if (!state.loading) folderEditorOpen = false },
        title = { TelosCyberHeading {  Text(stringResource(if (editingFolder == null) I18nR.string.hc_new_folder else I18nR.string.hf_folder_rename))  } },
        text = { OutlinedTextField(folderName, { folderName = it }, enabled = !state.loading,
            label = { Text(stringResource(I18nR.string.hf_folder_name)) }, singleLine = true) },
        confirmButton = { TextButton(enabled = !state.loading && folderName.isNotBlank() && accountId != null, onClick = {
            val id = accountId ?: return@TextButton
            val original = editingFolder
            val requestedName = folderName
            task {
                if (original == null) repository.createFolder(id, requestedName)
                else repository.renameFolder(id, original.id, requestedName)
                folderEditorOpen = false; foldersOpen = true
                if (original != null && mailboxId == original.id) {
                    mailboxId = requestedName.trim(); serverResults = null; selected = null
                }
                repository.loadFolders(id)
                repository.sync(id, mailboxId)
            }
        }) { Text(stringResource(I18nR.string.hc_save)) } },
        dismissButton = { TextButton(enabled = !state.loading, onClick = { folderEditorOpen = false }) { Text(stringResource(I18nR.string.hc_cancel)) } })
    moving?.let { message ->
        val choices = remember(state.folders, message.accountId, message.folder) {
            ErmisMailboxPolicy.moveTargets(message, state.folders)
        }
        AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { moving = null }, title = { TelosCyberHeading {  Text(stringResource(I18nR.string.ermis_move))  } }, text = {
            LazyColumn(Modifier.heightIn(max = 480.dp)) { items(choices, key = { it.id }) { folder ->
                TextButton(enabled = !state.loading, onClick = { moving = null; moveTarget = message to folder }) { Text(folder.name) }
            } }
        }, confirmButton = { TextButton(onClick = { moving = null }) { Text(stringResource(I18nR.string.hc_cancel)) } })
    }
    moveTarget?.let { (message, target) ->
        val owner = state.accounts.firstOrNull { it.id == message.accountId }
        val validTarget = owner?.needsReconnect == false && ErmisMailboxPolicy.isMoveTarget(message, target)
        AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { moveTarget = null },
            title = { TelosCyberHeading { Text(stringResource(I18nR.string.ermis_move)) } },
            text = {
                Text(listOfNotNull(owner?.email, message.subject.ifBlank { stringResource(I18nR.string.ermis_no_subject) }, target.name).joinToString("\n"))
            },
            confirmButton = {
                TextButton(enabled = !state.loading && validTarget, onClick = {
                    // Freeze the message's owning account and source folder, not the current
                    // unified-inbox filter, and never retry a move just because refresh fails.
                    moveTarget = null
                    task {
                        require(ErmisMailboxPolicy.isMoveTarget(message, target))
                        repository.moveMessage(message.accountId, message.uid, message.folder, target.id)
                        if (selected?.let { ErmisMailboxPolicy.matches(it, message.accountId, message.folder, message.uid) } == true)
                            selected = null
                        if (accountId == message.accountId && mailboxId == message.folder) serverResults = null
                        repository.sync(message.accountId, message.folder)
                    }
                }) { Text(stringResource(I18nR.string.ermis_move)) }
            },
            dismissButton = { TextButton(onClick = { moveTarget = null }) { Text(stringResource(I18nR.string.hc_cancel)) } })
    }
    deletingDraft?.let { draft -> AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { deletingDraft = null },
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.ermis_delete_draft_title)) } },
        text = { Text(draft.subject.ifBlank { stringResource(I18nR.string.ermis_no_subject) }) },
        confirmButton = { TextButton(onClick = { deletingDraft = null; task { repository.deleteDraft(draft.id) } }) { Text(stringResource(I18nR.string.hc_delete)) } },
        dismissButton = { TextButton(onClick = { deletingDraft = null }) { Text(stringResource(I18nR.string.hc_cancel)) } }) }
    removingAccount?.let { account -> AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { removingAccount = null },
        title = { TelosCyberHeading { Text(stringResource(I18nR.string.ermis_remove_account_title)) } },
        text = { Text(stringResource(I18nR.string.ermis_remove_account_text, account.email)) },
        confirmButton = { TextButton(onClick = { removingAccount = null; accounts = false
            task {
                repository.removeAccount(account.id)
                if (accountId == account.id) {
                    accountId = null; mailboxId = "INBOX"; serverResults = null
                }
                if (selected?.accountId == account.id) selected = null
            }
        }) { Text(stringResource(I18nR.string.ermis_remove)) } },
        dismissButton = { TextButton(onClick = { removingAccount = null }) { Text(stringResource(I18nR.string.hc_cancel)) } }) }
    error?.let { detail -> AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { error = null }, title = { TelosCyberHeading {  Text(stringResource(I18nR.string.ermis_operation_failed))  } }, text = { Text(detail, Modifier.verticalScroll(rememberScrollState())) }, confirmButton = { TextButton(onClick = { error = null }) { Text(stringResource(I18nR.string.hc_close)) } }, dismissButton = if (state.accounts.isEmpty()) null else ({ TextButton(onClick = { error = null; task { repository.sync(accountId, mailboxId) } }) { Text(stringResource(I18nR.string.ermis_sync)) } })) }
}

@Composable
private fun AddAccountDialog(busy: Boolean, onDismiss: () -> Unit, onAuthError: () -> Unit, reconnecting: ErmisAccount? = null, onConnect: (ErmisAccount, String) -> Unit) {
    val activity = LocalActivity.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var authenticating by remember { mutableStateOf(false) }

    val deviceGoogleAccounts: List<String> = remember {
        runCatching {
            val manager = AccountManager.get(context.applicationContext)
            manager.getAccountsByType("com.google").map { it.name }
        }.getOrDefault(emptyList())
    }

    val googleChooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val email: String? = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            ?: result.data?.getStringExtra("authAccount")
        if (result.resultCode == android.app.Activity.RESULT_OK && email != null && email.isNotEmpty() && activity != null) scope.launch {
            authenticating = true
            try {
                val token = ErmisGoogleAuth.consent(activity, email)
                onConnect(ErmisAccount(UUID.randomUUID().toString(), email, email, "imap.gmail.com", 993, "smtp.gmail.com", googleAccount = email), token)
            } catch (e: CancellationException) { throw e } catch (_: Exception) { onAuthError() }
            finally { authenticating = false }
        } else if (result.resultCode == android.app.Activity.RESULT_OK) onAuthError()
    }
    var email by rememberSaveable { mutableStateOf(reconnecting?.email.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf(reconnecting?.username.orEmpty()) }
    var imap by rememberSaveable { mutableStateOf(reconnecting?.imapHost.orEmpty()) }
    var smtp by rememberSaveable { mutableStateOf(reconnecting?.smtpHost.orEmpty()) }
    var imapPort by rememberSaveable { mutableStateOf(reconnecting?.imapPort?.toString() ?: "993") }
    var smtpPort by rememberSaveable { mutableStateOf(reconnecting?.smtpPort?.toString() ?: "465") }
    var startTls by rememberSaveable { mutableStateOf(reconnecting?.smtpStartTls ?: false) }
    AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { if (!busy && !authenticating) onDismiss() }, title = { TelosCyberHeading {  Text(stringResource(I18nR.string.ermis_add_account))  } }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(I18nR.string.ermis_tls_help))
            if (reconnecting == null && deviceGoogleAccounts.size > 0 && activity != null) {
                Text(stringResource(I18nR.string.ermis_select_account), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                deviceGoogleAccounts.forEach { googleEmail ->
                    OutlinedButton(
                        enabled = !busy && !authenticating,
                        onClick = {
                            scope.launch {
                                authenticating = true
                                try {
                                    val token = ErmisGoogleAuth.consent(activity, googleEmail)
                                    onConnect(ErmisAccount(UUID.randomUUID().toString(), googleEmail, googleEmail, "imap.gmail.com", 993, "smtp.gmail.com", googleAccount = googleEmail), token)
                                } catch (e: CancellationException) { throw e } catch (_: Exception) { onAuthError() }
                                finally { authenticating = false }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(googleEmail)
                    }
                }
            } else if (reconnecting == null) {
                OutlinedButton(enabled = !busy && !authenticating && activity != null, onClick = {
                    runCatching { googleChooser.launch(AccountManager.newChooseAccountIntent(null, null, arrayOf("com.google"), null, null, null, null)) }.onFailure { onAuthError() }
                }) { Text(stringResource(I18nR.string.ermis_google_sign_in)) }
            }
            if (reconnecting == null) Text(stringResource(I18nR.string.ermis_google_help), style = MaterialTheme.typography.bodySmall)
            if (authenticating) LinearProgressIndicator(Modifier.fillMaxWidth())
            OutlinedTextField(email, { email = it; if (it.trim().endsWith("@gmail.com", true) || it.trim().endsWith("@googlemail.com", true)) { imap = "imap.gmail.com"; smtp = "smtp.gmail.com" } }, label = { Text(stringResource(I18nR.string.ermis_email)) }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email, autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(username, { username = it }, label = { Text(stringResource(I18nR.string.ermis_username)) }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email, autoCorrectEnabled = false), supportingText = { Text(stringResource(I18nR.string.ermis_username_help)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(password, { password = it }, label = { Text(stringResource(I18nR.string.ermis_password)) }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = ermisPasswordKeyboardOptions(), modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(imap, { imap = it }, label = { Text(stringResource(I18nR.string.ermis_imap_host)) }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri, autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(imapPort, { imapPort = it.filter(Char::isDigit) }, label = { Text(stringResource(I18nR.string.ermis_imap_port)) }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(smtp, { smtp = it }, label = { Text(stringResource(I18nR.string.ermis_smtp_host)) }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri, autoCorrectEnabled = false), modifier = Modifier.fillMaxWidth(), singleLine = true)
            OutlinedTextField(smtpPort, { smtpPort = it.filter(Char::isDigit) }, label = { Text(stringResource(I18nR.string.ermis_smtp_port)) }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.fillMaxWidth(), singleLine = true)
            Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(startTls, { startTls = it; smtpPort = if (it) "587" else "465" }); Text(stringResource(I18nR.string.ermis_starttls), Modifier.weight(1f)) }
        }
    }, confirmButton = { TextButton(enabled = !busy && !authenticating && ermisValidRecipients(email.trim()) && !email.trim().contains(' ') && !imap.contains(' ') && !smtp.contains(' ') && password.isNotEmpty() && imap.isNotBlank() && smtp.isNotBlank() && (imapPort.toIntOrNull() ?: 0) in 1..65535 && (smtpPort.toIntOrNull() ?: 0) in 1..65535, onClick = {
        onConnect(ErmisAccount(reconnecting?.id ?: UUID.randomUUID().toString(), reconnecting?.name ?: email.trim(), email.trim(), imap.trim(), imapPort.toInt(), smtp.trim(), smtpPort.toInt(), startTls, username.trim().ifBlank { email.trim() }), password)
    }) { Text(stringResource(I18nR.string.ermis_connect)) } }, dismissButton = { TextButton(enabled = !busy && !authenticating, onClick = onDismiss) { Text(stringResource(I18nR.string.hc_cancel)) } })
}

@Composable
internal fun ComposeDialog(accounts: List<ErmisAccount>, initialAccount: String?, reply: ErmisMessage?, replyAll: Boolean, forwarding: ErmisForwardSource?, saved: ErmisSavedDraft?, busy: Boolean, onDismiss: () -> Unit, onSave: (String, ErmisDraft, () -> Unit) -> Unit, onDiscard: (String, () -> Unit) -> Unit, onSend: (String, ErmisDraft, () -> Unit) -> Unit, onAutosave: (suspend (String, ErmisDraft) -> Unit)? = null) {
    val context = LocalContext.current
    val recipients = remember(reply, replyAll, accounts, forwarding) {
        if (reply == null || forwarding != null) ErmisReplyRecipients("", "")
        else runCatching { ErmisReplies.recipients(reply, accounts.map { it.email }, replyAll) }.getOrDefault(ErmisReplyRecipients("", ""))
    }
    var original by remember { mutableStateOf(saved?.forwardSource ?: forwarding) }
    val draftId = rememberSaveable { saved?.id ?: UUID.randomUUID().toString() }
    var confirmClose by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf(saved?.accountId ?: reply?.accountId ?: initialAccount ?: accounts.firstOrNull()?.id) }
    var to by rememberSaveable { mutableStateOf(saved?.to ?: recipients.to) }; var subject by rememberSaveable { mutableStateOf(saved?.subject ?: reply?.subject?.let { if (forwarding != null) { if (it.startsWith("Fwd:", true)) it else "Fwd: $it" } else if (it.startsWith("Re:", true)) it else "Re: $it" }.orEmpty()) }; var body by rememberSaveable { mutableStateOf(saved?.body ?: if (forwarding != null) reply?.body.orEmpty() else "") }
    var cc by rememberSaveable { mutableStateOf(saved?.cc ?: recipients.cc) }
    var bcc by rememberSaveable { mutableStateOf(saved?.bcc.orEmpty()) }
    var attachments by remember { mutableStateOf(saved?.attachmentUris?.map(Uri::parse).orEmpty()) }
    val scope = rememberCoroutineScope()
    var contactError by remember { mutableStateOf(false) }
    var contactLoading by remember { mutableStateOf(false) }
    var cloudUploading by remember { mutableStateOf(false) }
    // INVARIANT: A submission owns its snapshot until completion; no later edits may be silently discarded.
    var submitting by remember { mutableStateOf(false) }
    val editingEnabled = !busy && !submitting
    var autosaving by remember { mutableStateOf(false) }
    val canSubmit = editingEnabled && !contactLoading && !cloudUploading && !autosaving
    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == android.app.Activity.RESULT_OK && uri != null) {
          contactLoading = true
          scope.launch {
            try {
              val address = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                } }.getOrNull()
              }
              if (address.isNullOrBlank()) contactError = true
              else { contactError = false; to = if (to.isBlank()) address else to.trimEnd().trimEnd(',') + ", " + address }
            } finally { contactLoading = false }
          }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri -> runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        attachments = (attachments + uris).distinct()
    }
    fun currentDraft() = ErmisDraft(account!!, to.trim(), subject, body, attachments,
        saved?.inReplyTo ?: reply?.messageId?.takeIf { forwarding == null }, saved?.references ?: if (forwarding != null) emptyList() else (reply?.references.orEmpty() + listOfNotNull(reply?.messageId)).distinct(), cc = cc.trim(), bcc = bcc.trim(), forwardSource = original)
    var autosave by rememberSaveable { mutableStateOf(false) }
    var autosaveFailed by remember { mutableStateOf(false) }
    var autosaveAttachmentDenied by remember { mutableStateOf(false) }
    var autosaveRetry by remember { mutableIntStateOf(0) }
    var autosaveExists by rememberSaveable { mutableStateOf(false) }
    val snapshot = account?.let { currentDraft() }
    var savedSnapshot by remember { mutableStateOf(snapshot) }
    val autosaveAction by rememberUpdatedState(onAutosave)
    val repositoryBusy by rememberUpdatedState(busy)
    LaunchedEffect(autosave, snapshot, submitting, contactLoading, cloudUploading, autosaveRetry) {
        val action = autosaveAction ?: return@LaunchedEffect
        if (snapshot == savedSnapshot) {
            autosaveFailed = false
            autosaveAttachmentDenied = false
            return@LaunchedEffect
        }
        if (!autosave || snapshot == null || submitting || contactLoading || cloudUploading) return@LaunchedEffect
        autosaveFailed = false
        autosaveAttachmentDenied = false
        kotlinx.coroutines.delay(1_200)
        snapshotFlow { repositoryBusy }.first { !it }
        autosaving = true
        try {
            action(draftId, snapshot)
            autosaveExists = true
            savedSnapshot = snapshot
            autosaveFailed = false
            autosaveAttachmentDenied = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            autosaveFailed = true
            autosaveAttachmentDenied = runCatching {
                val permissions = context.contentResolver.persistedUriPermissions
                snapshot.attachments.any { uri -> permissions.none { it.uri == uri && it.isReadPermission } }
            }.getOrDefault(false)
        } finally {
            autosaving = false
        }
    }
    fun save() { if (!canSubmit) return; submitting = true; onSave(draftId, currentDraft()) { submitting = false } }
    fun send() { if (!canSubmit) return; submitting = true; onSend(draftId, currentDraft()) { submitting = false } }
    fun discard() { if (!canSubmit) return; submitting = true; onDiscard(draftId) { submitting = false } }
    fun requestClose() {
        val changed = if (saved != null) account != saved.accountId || to != saved.to || subject != saved.subject || body != saved.body || cc != saved.cc || bcc != saved.bcc || attachments.map { it.toString() } != saved.attachmentUris || original != saved.forwardSource
            else to.isNotBlank() || subject.isNotBlank() || body.isNotBlank() || cc.isNotBlank() || bcc.isNotBlank() || attachments.isNotEmpty() || original != null
        if (changed || autosaveExists) confirmClose = true else onDismiss()
    }
    MailPage(onDismiss = { if (canSubmit) requestClose() }, title = stringResource(I18nR.string.ermis_compose), action = {
        IconButton(enabled = canSubmit && account != null, onClick = ::save) { Icon(painterResource(BaseR.drawable.save_24px), stringResource(I18nR.string.hc_save)) }
        TextButton(enabled = canSubmit && account != null && listOf(to, cc, bcc).any { it.isNotBlank() } && listOf(to, cc, bcc).all { ermisValidRecipients(it) }, onClick = ::send) { Text(stringResource(I18nR.string.ermis_send)) }
    }) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow { accounts.forEach { a -> FilterChip(account == a.id, enabled = editingEnabled, onClick = { account = a.id }, label = { Text(a.email) }) } }
            if (onAutosave != null) {
                androidx.compose.material3.FilterChip(
                    selected = autosave,
                    onClick = { autosave = !autosave; autosaveFailed = false },
                    enabled = canSubmit,
                    label = { Text(stringResource(I18nR.string.ermis_drafts) + " · " +
                        stringResource(I18nR.string.wallpaper_content_auto)) },
                )
                if (autosave && snapshot != null) {
                    val status = when {
                        autosaveFailed -> stringResource(I18nR.string.au_viewer_save_failed)
                        autosaving -> stringResource(I18nR.string.au_viewer_saving)
                        snapshot != savedSnapshot -> stringResource(I18nR.string.dl_state_queued)
                        autosaveExists || saved != null -> stringResource(I18nR.string.od_saved)
                        else -> null
                    }
                    if (status != null) Text(status,
                        modifier = Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
                        color = if (autosaveFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (autosaveFailed) {
                        if (autosaveAttachmentDenied) Text(
                            stringResource(I18nR.string.ermis_attach) + " · " + stringResource(I18nR.string.hc_allow_access),
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(enabled = canSubmit, onClick = { autosaveFailed = false; autosaveRetry++ }) {
                            Text(stringResource(I18nR.string.hc_retry))
                        }
                    }
                }
            }
            OutlinedTextField(to, { to = it }, enabled = editingEnabled, label = { Text(stringResource(I18nR.string.ermis_to)) }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email, imeAction = androidx.compose.ui.text.input.ImeAction.Next, autoCorrectEnabled = false),
                trailingIcon = { IconButton(enabled = editingEnabled && !contactLoading, onClick = { runCatching { contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Email.CONTENT_URI)) }.onFailure { contactError = true } }) {
                    Icon(painterResource(BaseR.drawable.person_24px), stringResource(I18nR.string.tsp_search_contacts))
                } })
            OutlinedTextField(cc, { cc = it }, enabled = editingEnabled, label = { Text(stringResource(I18nR.string.ermis_cc)) }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email, imeAction = androidx.compose.ui.text.input.ImeAction.Next, autoCorrectEnabled = false))
            OutlinedTextField(bcc, { bcc = it }, enabled = editingEnabled, label = { Text(stringResource(I18nR.string.ermis_bcc)) }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email, imeAction = androidx.compose.ui.text.input.ImeAction.Next, autoCorrectEnabled = false))
            if (listOf(to, cc, bcc).any { it.isNotBlank() && !ermisValidRecipients(it) }) Text(stringResource(I18nR.string.ermis_invalid_recipient), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            if (contactError) Text(stringResource(I18nR.string.hc_no_contacts_found), color = MaterialTheme.colorScheme.error)
            OutlinedTextField(subject, { subject = it }, enabled = editingEnabled, label = { Text(stringResource(I18nR.string.ermis_subject)) }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Next))
            OutlinedTextField(body, { body = it }, enabled = editingEnabled, label = { Text(stringResource(I18nR.string.ermis_body)) }, minLines = 5, modifier = Modifier.fillMaxWidth().testTag("ermis_compose_body"))
    val cloudUploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            cloudUploading = true
            scope.launch {
                val res = try { de.mm20.launcher2.downloads.TransferUploader.upload(context, uri, de.mm20.launcher2.downloads.UploadService.FileIo) }
                    finally { cloudUploading = false }
                res.onSuccess { r ->
                    body += (if (body.isNotBlank()) "\n\n" else "") + context.getString(I18nR.string.ermis_attachment_link, r.fileName, r.downloadUrl)
                    Toast.makeText(context, context.getString(I18nR.string.ermis_upload_done), Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, context.getString(I18nR.string.ermis_upload_failed, err.message.orEmpty()), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    TextButton(enabled = editingEnabled, onClick = { picker.launch(arrayOf("*/*")) }) { Icon(painterResource(BaseR.drawable.attach_file_24px), null); Spacer(Modifier.width(8.dp)); Text(stringResource(I18nR.string.ermis_attach)) }
    TextButton(onClick = { cloudUploadPicker.launch("*/*") }, enabled = editingEnabled && !cloudUploading) {
        if (cloudUploading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else Icon(painterResource(BaseR.drawable.share_24px), null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (cloudUploading) I18nR.string.ermis_uploading else I18nR.string.ermis_upload_link))
    }
            Text(stringResource(I18nR.string.ermis_saf_help), style = MaterialTheme.typography.bodySmall)
            if (original != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(I18nR.string.ermis_forward_original), Modifier.weight(1f))
                IconButton(enabled = editingEnabled, onClick = { original = null }) { Icon(painterResource(BaseR.drawable.close_24px), stringResource(I18nR.string.ermis_remove)) }
            }
            attachments.forEach { uri ->
                val name by produceState(uri.lastPathSegment.orEmpty(), uri) { value = withContext(Dispatchers.IO) { runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull() ?: uri.lastPathSegment.orEmpty() } }
                Row(verticalAlignment = Alignment.CenterVertically) { Text(name, Modifier.weight(1f)); IconButton(enabled = editingEnabled, onClick = { attachments = attachments - uri }) { Icon(painterResource(BaseR.drawable.close_24px), stringResource(I18nR.string.ermis_remove)) } }
            }
        }
    }
    if (confirmClose) AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { confirmClose = false }, title = { TelosCyberHeading {  Text(stringResource(I18nR.string.ermis_drafts))  } },
        text = { Text(subject.ifBlank { stringResource(I18nR.string.ermis_no_subject) }) },
        confirmButton = { TextButton(enabled = canSubmit && account != null, onClick = ::save) { Text(stringResource(I18nR.string.hc_save)) } },
        dismissButton = { FlowRow { TextButton(onClick = { confirmClose = false }) { Text(stringResource(I18nR.string.hc_cancel)) }; TextButton(enabled = canSubmit, onClick = ::discard) { Text(stringResource(I18nR.string.ermis_discard_draft)) } } })

}

@Composable
private fun MessageDialog(message: ErmisMessage, conversation: List<ErmisMessage>, folders: List<ErmisFolder>, onSelect: (ErmisMessage) -> Unit, onDismiss: () -> Unit, onReply: () -> Unit, onReplyAll: () -> Unit, onForward: () -> Unit, onMarkUnread: () -> Unit, onMove: (ErmisFolder) -> Unit, onMoveAny: () -> Unit, onSaveNote: (String) -> Unit, onDownload: (ErmisAttachment, Uri) -> Unit, inline: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var conversationOpen by remember { mutableStateOf(false) }
    var showHtml by remember(message.accountId, message.folder, message.uid, message.html) { mutableStateOf(message.html.isNotBlank()) }
    var summary by remember(message.accountId, message.folder, message.uid) { mutableStateOf<String?>(null) }
    var summarizing by remember(message.accountId, message.folder, message.uid) { mutableStateOf(false) }
    val messageScroll = key(message.accountId, message.folder, message.uid) { rememberScrollState() }
    val moveActions = remember(folders, message.accountId, message.folder) {
        listOfNotNull(
            ErmisMailboxPolicy.archiveTarget(message, folders)?.let { I18nR.string.ermis_archive to it },
            ErmisMailboxPolicy.roleTarget(message, folders, ErmisFolderRole.TRASH)?.let { I18nR.string.ermis_trash to it },
            ErmisMailboxPolicy.roleTarget(message, folders, ErmisFolderRole.SPAM)?.let { I18nR.string.ermis_spam to it },
        )
    }
    var note by remember(message.accountId, message.folder, message.uid, message.note) { mutableStateOf(message.note) }
    var attachment by remember { mutableStateOf<ErmisAttachment?>(null) }
    val download = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> if (uri != null) attachment?.let { onDownload(it, uri) } }
    MailPage(
        onDismiss,
        title = message.subject.ifBlank { stringResource(I18nR.string.ermis_no_subject) },
        action = { TextButton(onClick = onReply) { Text(stringResource(I18nR.string.ermis_reply)) } },
        inline = inline,
        modifier = modifier,
    ) {
      BoxWithConstraints(Modifier.fillMaxSize()) {
        val htmlHeight = (maxHeight * 0.6f).coerceIn(180.dp, 640.dp)
        Column(Modifier.verticalScroll(messageScroll), verticalArrangement = Arrangement.spacedBy(UiSpacing.Content)) {
            if (conversation.size > 1) {
                TextButton(onClick = { conversationOpen = true }) { Text(stringResource(I18nR.string.ermis_conversation_count, conversation.size)) }
            }
            Text(message.from, style = MaterialTheme.typography.titleMedium)
            Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(message.date)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (message.to.isNotEmpty()) Text(stringResource(I18nR.string.ermis_to) + ": " + message.to.joinToString(", "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (message.cc.isNotEmpty()) Text(stringResource(I18nR.string.ermis_cc) + ": " + message.cc.joinToString(", "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            
            if (summary != null) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(painterResource(BaseR.drawable.auto_awesome_20dp), contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(I18nR.string.ai_summary_title), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                        Text(summary!!, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else {
                OutlinedButton(
                    onClick = {
                        summarizing = true
                        scope.launch {
                            try {
                                val plain = message.body.ifBlank { message.preview }
                                val result = de.mm20.launcher2.search.TelosSearchSummarizer.summarize(plain)
                                summary = result.summaryBullets.joinToString("\n").ifBlank { null }
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { summary = null }
                            finally { summarizing = false }
                        }
                    },
                    enabled = !summarizing,
                    modifier = Modifier.padding(vertical = 2.dp)
                ) {
                    Icon(painterResource(BaseR.drawable.auto_awesome_20dp), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (summarizing) stringResource(I18nR.string.ai_summarizing) else stringResource(I18nR.string.ai_summarize))
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onReplyAll) { Text(stringResource(I18nR.string.ermis_reply_all)) }
                TextButton(onClick = onForward) { Text(stringResource(I18nR.string.ermis_forward)) }
                TextButton(onClick = onMoveAny) { Text(stringResource(I18nR.string.ermis_move)) }
                TextButton(onClick = onMarkUnread) { Text(stringResource(I18nR.string.comms_mark_unread)) }
                moveActions.forEach { (label, folder) -> TextButton(onClick = { onMove(folder) }) { Text(stringResource(label)) } }
            }
            if (message.html.isNotBlank()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(showHtml, onClick = { showHtml = true }, label = { Text(stringResource(I18nR.string.ermis_html_view)) })
                FilterChip(!showHtml, onClick = { showHtml = false }, label = { Text(stringResource(I18nR.string.ermis_text_view)) })
            }
            if (showHtml && message.html.isNotBlank()) {
                key(message.accountId, message.folder, message.uid) {
                    ErmisHtmlBody(message.html, message.body.ifBlank { message.preview }, Modifier.fillMaxWidth().height(htmlHeight))
                }
            } else SelectionContainer { Text(message.body.ifBlank { message.preview }) }
            message.attachments.forEach { item -> OutlinedButton(onClick = { attachment = item; download.launch(item.name) }) {
                Text(item.name + if (item.size > 0) " · " + android.text.format.Formatter.formatShortFileSize(context, item.size.toLong()) else "")
            } }
            OutlinedTextField(note, { note = it }, label = { Text(stringResource(I18nR.string.ermis_note)) }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            TextButton(enabled = note != message.note, onClick = { onSaveNote(note) }) { Text(stringResource(I18nR.string.ermis_note_save)) }
        }
      }
    }
    if (conversationOpen) AlertDialog(containerColor = virtualAppPopup(), onDismissRequest = { conversationOpen = false }, title = { TelosCyberHeading {  Text(stringResource(I18nR.string.ermis_conversation_count, conversation.size))  } }, text = {
        LazyColumn(Modifier.heightIn(max = 480.dp)) { items(conversation, key = { "${it.accountId}:${it.folder}:${it.uid}" }) { other ->
            TextButton(onClick = { conversationOpen = false; onSelect(other) }) { Text(other.from + "\n" + other.subject.ifBlank { stringResource(I18nR.string.ermis_no_subject) } + "\n" + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(other.date)), fontWeight = if (other.read) FontWeight.Normal else FontWeight.Bold) }
        } }
    }, confirmButton = { TextButton(onClick = { conversationOpen = false }) { Text(stringResource(I18nR.string.hc_close)) } })

}

@Composable
private fun MailPage(
    onDismiss: () -> Unit,
    title: String,
    action: @Composable () -> Unit,
    inline: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (inline) {
        MailPageSurface(modifier.fillMaxHeight(), MaterialTheme.shapes.large, onDismiss, title, action, content)
        return
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        CompositionLocalProvider(de.mm20.launcher2.ui.component.LocalGlassSurface provides false) {
            de.mm20.launcher2.ui.component.VirtualAppTheme {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val wide = AdaptiveLayoutPolicy.sideBySide(maxWidth.value, maxHeight.value, LocalDensity.current.fontScale)
                    MailPageSurface(
                        modifier = if (wide) Modifier.fillMaxWidth(0.75f).fillMaxHeight(0.88f) else Modifier.fillMaxSize(),
                        shape = if (wide) MaterialTheme.shapes.extraLarge else androidx.compose.ui.graphics.RectangleShape,
                        onDismiss = onDismiss,
                        title = title,
                        action = action,
                        content = content,
                    )
                }
            }
        }
    }
}

@Composable
private fun MailPageSurface(
    modifier: Modifier,
    shape: androidx.compose.ui.graphics.Shape,
    onDismiss: () -> Unit,
    title: String,
    action: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    Surface(
        modifier = modifier,
        shape = shape,
        color = container,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Scaffold(containerColor = container, topBar = {
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(UiSpacing.Small), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) {
                    Icon(painterResource(BaseR.drawable.arrow_back_24px), stringResource(I18nR.string.hc_close))
                }
                Text(title, Modifier.weight(1f), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                action()
            }
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding().padding(horizontal = UiSpacing.Content)) {
                content()
            }
        }
    }
}
