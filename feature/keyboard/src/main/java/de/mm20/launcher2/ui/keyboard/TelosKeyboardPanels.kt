package de.mm20.launcher2.ui.keyboard

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import java.text.Normalizer
import kotlinx.coroutines.delay

/**
 * Gboard-parity panels (batch B): text editing, emoji, clipboard, and a
 * keyboard layout panel (one-handed side, height/scale resize, floating).
 *
 * Emoji: the shared EmojiPicker still provides the full catalogue, but the
 * panel now adds what Gboard has around it — a search field (bound to the
 * previously unused [TelosKeyboardState.emojiSearchQuery], which the
 * service already clears per editor), category chips, a recents row
 * (never recorded or shown in private mode), and a bottom row with ABC /
 * space / backspace. Search and categories run over a small built-in
 * catalogue with English and Greek keywords because EmojiPicker exposes
 * no query API; "All" with an empty query shows the full picker.
 *
 * Clipboard: search, Pinned / Recent sections in a two-column grid,
 * relative timestamps, and clear-history (when wired). Text editing
 * gained Home / End, which the service already handles.
 */

@Composable
fun TextEditingPanel(
    onAction: (String) -> Unit,
    canCopyOrCut: Boolean = true,
    canPaste: Boolean = true,
    hasEditor: Boolean = true,
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PanelTitle(stringResource(I18nR.string.keyboard_panel_edit_title))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditAction(stringResource(I18nR.string.hc_select_all), hasEditor, Modifier.weight(1f)) { onAction("select_all") }
            EditAction(stringResource(I18nR.string.hc_copy), hasEditor && canCopyOrCut, Modifier.weight(1f)) { onAction("copy") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditAction(stringResource(I18nR.string.hc_cut), hasEditor && canCopyOrCut, Modifier.weight(1f)) { onAction("cut") }
            EditAction(stringResource(I18nR.string.hc_paste), hasEditor && canPaste, Modifier.weight(1f)) { onAction("paste") }
        }
        // The service already handles home/end; the panel just never
        // exposed them. Gboard's text-editing panel has both.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EditAction(stringResource(I18nR.string.kbui_gboard_b_edit_home), hasEditor, Modifier.weight(1f)) { onAction("home") }
            EditAction(stringResource(I18nR.string.kbui_gboard_b_edit_end), hasEditor, Modifier.weight(1f)) { onAction("end") }
        }
        RepeatDirection(BaseR.drawable.keyboard_arrow_up_24px, stringResource(I18nR.string.pdft_move_up), hasEditor) { onAction("up") }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            RepeatDirection(BaseR.drawable.arrow_back_24px, stringResource(I18nR.string.kbui_panel_move_left), hasEditor) { onAction("left") }
            RepeatDirection(BaseR.drawable.arrow_forward_24px, stringResource(I18nR.string.kbui_panel_move_right), hasEditor) { onAction("right") }
        }
        RepeatDirection(BaseR.drawable.keyboard_arrow_down_24px, stringResource(I18nR.string.pdft_move_down), hasEditor) { onAction("down") }
    }
}

@Composable
private fun EditAction(label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier, contentPadding = PaddingValues(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun RepeatDirection(icon: Int, label: String, enabled: Boolean, onStep: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val step by rememberUpdatedState(onStep)
    var repeated by remember { mutableStateOf(false) }
    LaunchedEffect(pressed, enabled) {
        if (pressed && enabled) {
            repeated = false
            delay(400)
            repeated = true
            while (true) {
                step()
                delay(75)
            }
        }
    }
    IconButton(
        onClick = {
            if (!repeated) step()
            repeated = false
        },
        enabled = enabled,
        interactionSource = source,
    ) {
        Icon(painterResource(icon), contentDescription = label)
    }
}

// ---------------------------------------------------------------- emoji

internal data class EmojiEntry(
    val emoji: String,
    val category: String,
    val name: String,
    val keywords: String,
)

private val emojiCategories = listOf(
    "all", "recent", "smileys", "people", "animals",
    "food", "travel", "activities", "objects", "symbols",
)

@Composable
private fun emojiCategoryLabel(category: String): String = stringResource(
    when (category) {
        "recent" -> I18nR.string.kbui_gboard_b_emoji_recent
        "smileys" -> I18nR.string.kbui_gboard_b_emoji_smileys
        "people" -> I18nR.string.kbui_gboard_b_emoji_people
        "animals" -> I18nR.string.kbui_gboard_b_emoji_animals
        "food" -> I18nR.string.kbui_gboard_b_emoji_food
        "travel" -> I18nR.string.kbui_gboard_b_emoji_travel
        "activities" -> I18nR.string.kbui_gboard_b_emoji_activities
        "objects" -> I18nR.string.kbui_gboard_b_emoji_objects
        "symbols" -> I18nR.string.kbui_gboard_b_emoji_symbols
        else -> I18nR.string.kbui_gboard_b_emoji_all
    }
)

@Composable
fun EmojiKeyboardGrid(
    height: Dp = 240.dp,
    onSelectEmoji: (String) -> Unit,
    onBackspace: (() -> Unit)? = null,
    onSpace: (() -> Unit)? = null,
) {
    val state = TelosKeyboardState
    val context = LocalContext.current
    val privateMode = state.privateMode
    var category by remember { mutableStateOf("all") }
    var recents by remember(privateMode) {
        mutableStateOf(if (privateMode) emptyList() else loadEmojiRecents(context))
    }
    val query = state.emojiSearchQuery

    fun select(emoji: String) {
        if (!privateMode) {
            recents = (listOf(emoji) + recents.filterNot { it == emoji }).take(24)
            saveEmojiRecents(context, recents)
        }
        onSelectEmoji(emoji)
    }

    Column(
        // `height` is the emoji area; search, categories and the bottom row
        // sit on top of it, as in Gboard's taller emoji panel.
        modifier = Modifier.fillMaxWidth().height(height + 156.dp).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { state.emojiSearchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text(stringResource(I18nR.string.kbui_gboard_b_emoji_search)) },
            leadingIcon = {
                Icon(
                    painterResource(BaseR.drawable.search_24px),
                    contentDescription = null,
                )
            },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { state.emojiSearchQuery = "" }) {
                        Icon(
                            painterResource(BaseR.drawable.close_24px),
                            contentDescription = stringResource(I18nR.string.kbui_gboard_b_clear_search),
                        )
                    }
                }
            } else {
                null
            },
            shape = MaterialTheme.shapes.extraLarge,
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(emojiCategories, key = { it }) { item ->
                val selected = category == item
                val selectedLabel = stringResource(I18nR.string.kbui_selected)
                FilterChip(
                    selected = selected,
                    onClick = { category = item },
                    label = { Text(emojiCategoryLabel(item)) },
                    modifier = Modifier.semantics {
                        if (selected) stateDescription = selectedLabel
                    },
                )
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                query.isBlank() && category == "all" -> Column(Modifier.fillMaxSize()) {
                    if (recents.isNotEmpty() && !privateMode) {
                        Text(
                            stringResource(I18nR.string.kbui_gboard_b_emoji_recent),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            items(recents, key = { it }) { emoji ->
                                EmojiCell(emoji, emoji) { select(emoji) }
                            }
                        }
                    }
                    de.mm20.launcher2.ui.component.emojipicker.EmojiPicker(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        onEmojiSelected = ::select,
                    )
                }
                category == "recent" && query.isBlank() -> {
                    if (recents.isEmpty()) {
                        PanelEmptyText(stringResource(I18nR.string.kbui_gboard_b_emoji_no_recent))
                    } else {
                        EmojiGrid(recents.map { EmojiEntry(it, "recent", it, "") }, ::select)
                    }
                }
                else -> {
                    val results = remember(query, category) {
                        searchEmojiCatalog(query, category)
                    }
                    if (results.isEmpty()) {
                        PanelEmptyText(stringResource(I18nR.string.kbui_gboard_b_emoji_no_results))
                    } else {
                        EmojiGrid(results, ::select)
                    }
                }
            }
        }

        // Gboard's emoji bottom row: back to letters, space, delete.
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalButton(
                onClick = { state.keyboardMode = KeyboardMode.Letters },
                modifier = Modifier.heightIn(min = 44.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text("ABC", fontWeight = FontWeight.Bold)
            }
            if (onSpace != null) {
                FilledTonalButton(
                    onClick = onSpace,
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text(stringResource(I18nR.string.kbui_key_space))
                }
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (onBackspace != null) {
                val backspaceLabel = stringResource(I18nR.string.kbui_key_backspace)
                FilledTonalButton(
                    onClick = onBackspace,
                    modifier = Modifier.heightIn(min = 44.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = backspaceLabel
                        },
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Text("⌫", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun EmojiGrid(entries: List<EmojiEntry>, onSelect: (String) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 44.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(2.dp),
    ) {
        gridItems(entries, key = { it.emoji + it.name }) { entry ->
            EmojiCell(entry.emoji, entry.name) { onSelect(entry.emoji) }
        }
    }
}

@Composable
private fun EmojiCell(emoji: String, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(MaterialTheme.shapes.small)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = description
            }
            .clickable(onClickLabel = description) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
private fun PanelEmptyText(text: String) {
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val EMOJI_PREFS = "telos_keyboard_emoji"
private const val EMOJI_RECENTS_KEY = "recents"

private fun loadEmojiRecents(context: Context): List<String> =
    context.applicationContext
        .getSharedPreferences(EMOJI_PREFS, Context.MODE_PRIVATE)
        .getString(EMOJI_RECENTS_KEY, null)
        ?.split('\u0001')
        ?.filter { it.isNotBlank() }
        .orEmpty()

private fun saveEmojiRecents(context: Context, recents: List<String>) {
    context.applicationContext
        .getSharedPreferences(EMOJI_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(EMOJI_RECENTS_KEY, recents.joinToString("\u0001"))
        .apply()
}

/** Lowercase + strip diacritics so Greek search works with or without tonos. */
internal fun normalizeEmojiQuery(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .trim()

internal fun searchEmojiCatalog(query: String, category: String): List<EmojiEntry> {
    val needle = normalizeEmojiQuery(query)
    return emojiCatalog.filter { entry ->
        (category == "all" || category == "recent" || entry.category == category) &&
            (needle.isEmpty() ||
                normalizeEmojiQuery(entry.name + " " + entry.keywords).contains(needle))
    }
}

/**
 * Small built-in catalogue for search/categories (emoji|category|name|
 * English keywords|Greek keywords). The full catalogue remains the shared
 * EmojiPicker; this only backs search, where the picker has no query API.
 * Plain Unicode emoji, no proprietary assets.
 */
private val emojiCatalog: List<EmojiEntry> by lazy {
    EMOJI_CATALOG.trim().lines().mapNotNull { line ->
        val parts = line.split('|')
        if (parts.size < 5) {
            null
        } else {
            EmojiEntry(parts[0], parts[1], parts[2], parts[3] + " " + parts[4])
        }
    }
}

private const val EMOJI_CATALOG = """
😀|smileys|grinning face|smile happy grin|χαμόγελο χαρά
😂|smileys|face with tears of joy|laugh cry funny|γέλιο κλάμα αστείο
🤣|smileys|rolling on the floor laughing|laugh rofl|γέλιο
😊|smileys|smiling face|smile blush happy|χαμόγελο
😍|smileys|heart eyes|love adore|αγάπη έρωτας καρδιά
😘|smileys|blowing a kiss|kiss love|φιλί αγάπη
😎|smileys|sunglasses face|cool sunglasses|γυαλιά ήλιος άνετος
🤔|smileys|thinking face|think hmm|σκέψη
😐|smileys|neutral face|neutral blank|ουδέτερο
😴|smileys|sleepy face|sleep tired|ύπνος κουρασμένος
😢|smileys|crying face|cry sad tear|κλάμα λύπη δάκρυ
😭|smileys|loudly crying|cry sob sad|κλάμα λύπη
😡|smileys|angry face|angry mad rage|θυμός νεύρα
🥳|smileys|partying face|party celebrate|πάρτι γιορτή
🤯|smileys|exploding head|mind blown shock|έκπληξη σοκ
🥺|smileys|pleading face|please puppy eyes|παρακαλώ
😷|smileys|face with mask|mask sick|μάσκα άρρωστος
🤒|smileys|face with thermometer|sick fever|άρρωστος πυρετός
👍|people|thumbs up|like yes ok approve|ναι καλό μπράβο
👎|people|thumbs down|dislike no|όχι κακό
👏|people|clapping hands|clap applause bravo|χειροκρότημα μπράβο
🙏|people|folded hands|please thank pray|παρακαλώ ευχαριστώ προσευχή
💪|people|flexed biceps|strong muscle gym|δύναμη μυς γυμναστήριο
👋|people|waving hand|hello hi bye wave|γεια χαιρετισμός
✌️|people|victory hand|peace victory|ειρήνη νίκη
🤞|people|crossed fingers|luck hope|τύχη ελπίδα
👀|people|eyes|look see watch|μάτια βλέπω
🧠|people|brain|brain mind smart|εγκέφαλος μυαλό
❤️|symbols|red heart|heart love|καρδιά αγάπη
💔|symbols|broken heart|heartbreak sad|σπασμένη καρδιά
🔥|symbols|fire|fire hot flame lit|φωτιά ζέστη
⭐|symbols|star|star favorite|αστέρι
✨|symbols|sparkles|sparkle magic shine|λάμψη μαγεία
🎉|activities|party popper|party celebrate confetti|πάρτι γιορτή
🎂|food|birthday cake|birthday cake|γενέθλια τούρτα
🍕|food|pizza|pizza food|πίτσα φαγητό
🍔|food|hamburger|burger food|μπέργκερ φαγητό
🍟|food|french fries|fries food|πατάτες τηγανητές
🌮|food|taco|taco food|τάκο
🍎|food|red apple|apple fruit|μήλο φρούτο
🍌|food|banana|banana fruit|μπανάνα
🍇|food|grapes|grapes fruit wine|σταφύλια
🍓|food|strawberry|strawberry fruit|φράουλα
☕|food|coffee|coffee drink morning|καφές ποτό πρωί
🍺|food|beer|beer drink cheers|μπύρα ποτό γεια μας
🍷|food|wine glass|wine drink|κρασί ποτό
🐶|animals|dog face|dog puppy pet|σκύλος κατοικίδιο
🐱|animals|cat face|cat kitten pet|γάτα κατοικίδιο
🐭|animals|mouse face|mouse|ποντίκι
🐰|animals|rabbit face|rabbit bunny|κουνέλι
🦊|animals|fox|fox|αλεπού
🐻|animals|bear|bear|αρκούδα
🐼|animals|panda|panda|πάντα
🦁|animals|lion|lion|λιοντάρι
🐸|animals|frog|frog|βάτραχος
🐵|animals|monkey|monkey|μαϊμού
🦄|animals|unicorn|unicorn magic|μονόκερος
🐝|animals|bee|bee honey|μέλισσα μέλι
🦋|animals|butterfly|butterfly|πεταλούδα
🌸|animals|cherry blossom|flower spring blossom|λουλούδι άνοιξη
🌹|animals|rose|rose flower love|τριαντάφυλλο λουλούδι
🌻|animals|sunflower|sunflower flower|ηλιοτρόπιο
🌍|travel|globe|earth world europe|γη κόσμος ευρώπη
☀️|travel|sun|sun sunny weather|ήλιος καιρός
🌧️|travel|rain cloud|rain weather|βροχή καιρός
❄️|travel|snowflake|snow winter cold|χιόνι χειμώνας κρύο
🌊|travel|water wave|sea ocean wave beach|θάλασσα κύμα παραλία
🏖️|travel|beach|beach summer sea|παραλία καλοκαίρι θάλασσα
✈️|travel|airplane|plane flight travel|αεροπλάνο πτήση ταξίδι
🚗|travel|car|car drive|αυτοκίνητο οδήγηση
🚲|travel|bicycle|bike cycling|ποδήλατο
🏠|travel|house|house home|σπίτι
⚽|activities|soccer ball|football soccer sport|ποδόσφαιρο μπάλα αθλητισμός
🏀|activities|basketball|basketball sport|μπάσκετ
🎾|activities|tennis|tennis sport|τένις
🏆|activities|trophy|trophy win champion|τρόπαιο νίκη πρωταθλητής
🎮|activities|video game|game gaming controller|παιχνίδι βιντεοπαιχνίδι
🎵|activities|musical note|music song note|μουσική τραγούδι νότα
🎸|activities|guitar|guitar music|κιθάρα μουσική
🎬|activities|clapper board|movie film cinema|ταινία σινεμά
📚|objects|books|book read study|βιβλία διάβασμα
📱|objects|mobile phone|phone mobile smartphone|κινητό τηλέφωνο
💻|objects|laptop|computer laptop work|υπολογιστής λάπτοπ δουλειά
⌚|objects|watch|watch time|ρολόι ώρα
📷|objects|camera|camera photo|κάμερα φωτογραφία
💡|objects|light bulb|idea light bulb|ιδέα φως λάμπα
🔑|objects|key|key lock password|κλειδί κλειδαριά κωδικός
💰|objects|money bag|money cash rich|χρήματα λεφτά
🎁|objects|wrapped gift|gift present birthday|δώρο γενέθλια
✉️|objects|envelope|mail email letter|γράμμα email αλληλογραφία
📌|objects|pushpin|pin location|καρφίτσα τοποθεσία
📍|objects|round pushpin|location place map|τοποθεσία χάρτης
⏰|objects|alarm clock|alarm clock time wake|ξυπνητήρι ώρα
🛒|objects|shopping cart|shopping cart buy|καλάθι αγορές ψώνια
✅|symbols|check mark button|check done yes ok|έλεγχος ολοκληρώθηκε ναι
❌|symbols|cross mark|no wrong cancel|όχι λάθος ακύρωση
⚠️|symbols|warning|warning caution alert|προειδοποίηση προσοχή
❓|symbols|question mark|question help|ερώτηση βοήθεια
❗|symbols|exclamation mark|important alert|σημαντικό
💯|symbols|hundred points|100 perfect score|εκατό τέλειο
♻️|symbols|recycling symbol|recycle environment|ανακύκλωση περιβάλλον
🔒|symbols|locked|lock private secure|κλειδαριά ιδιωτικό ασφάλεια
🔓|symbols|unlocked|unlock open|ξεκλείδωμα ανοιχτό
🇬🇷|travel|flag Greece|greece greek flag|ελλάδα ελληνική σημαία
🇪🇺|travel|flag European Union|europe eu flag|ευρώπη ευρωπαϊκή ένωση
"""

// ------------------------------------------------------------ clipboard

@Composable
fun ClipboardPanel(
    items: List<ClipboardItem>,
    onPasteItem: (ClipboardItem) -> Unit,
    onDeleteItem: ((ClipboardItem) -> Unit)? = null,
    onTogglePin: ((ClipboardItem) -> Unit)? = null,
    isPinned: (ClipboardItem) -> Boolean = { false },
    onClearAll: (() -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val filtered = remember(items, query) {
        val needle = normalizeEmojiQuery(query)
        if (needle.isEmpty()) {
            items
        } else {
            items.filter {
                normalizeEmojiQuery(it.text.orEmpty()).contains(needle)
            }
        }
    }
    val pinned = filtered.filter(isPinned)
    val recent = filtered.filterNot(isPinned)

    Column(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                PanelTitle(stringResource(I18nR.string.keyboard_panel_clipboard_title))
            }
            if (onClearAll != null && items.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }) {
                    Text(stringResource(I18nR.string.kbui_gboard_b_clipboard_clear_all))
                }
            }
        }

        if (items.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(painterResource(BaseR.drawable.content_copy_24px), contentDescription = null)
                Text(
                    stringResource(I18nR.string.kbui_panel_clipboard_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text(stringResource(I18nR.string.kbui_gboard_b_clipboard_search)) },
                leadingIcon = {
                    Icon(painterResource(BaseR.drawable.search_24px), contentDescription = null)
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                painterResource(BaseR.drawable.close_24px),
                                contentDescription = stringResource(I18nR.string.kbui_gboard_b_clear_search),
                            )
                        }
                    }
                } else {
                    null
                },
                shape = MaterialTheme.shapes.extraLarge,
            )

            if (filtered.isEmpty()) {
                PanelEmptyText(stringResource(I18nR.string.kbui_gboard_b_clipboard_no_results))
            } else {
                // Gboard separates pinned clips from the recent history;
                // a two-column grid uses the panel height far better than
                // the old single horizontal row.
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (pinned.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            ClipboardSectionTitle(
                                stringResource(I18nR.string.kbui_gboard_b_clipboard_pinned)
                            )
                        }
                        gridItems(pinned, key = { it.id }) { item ->
                            ClipboardCard(item, true, onPasteItem, onDeleteItem, onTogglePin)
                        }
                    }
                    if (recent.isNotEmpty()) {
                        if (pinned.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                ClipboardSectionTitle(
                                    stringResource(I18nR.string.kbui_gboard_b_clipboard_recent)
                                )
                            }
                        }
                        gridItems(recent, key = { it.id }) { item ->
                            ClipboardCard(item, false, onPasteItem, onDeleteItem, onTogglePin)
                        }
                    }
                }
            }
        }
    }

    if (confirmClear && onClearAll != null) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(stringResource(I18nR.string.kbui_gboard_b_clipboard_clear_all)) },
            text = { Text(stringResource(I18nR.string.kbui_gboard_b_clipboard_clear_confirm)) },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClearAll() }) {
                    Text(stringResource(I18nR.string.kbui_gboard_b_clipboard_clear_all))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(I18nR.string.hc_cancel))
                }
            },
        )
    }
}

@Composable
private fun ClipboardSectionTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun PanelTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun ClipboardCard(
    item: ClipboardItem,
    pinned: Boolean,
    onPaste: (ClipboardItem) -> Unit,
    onDelete: ((ClipboardItem) -> Unit)?,
    onTogglePin: ((ClipboardItem) -> Unit)?,
) {
    val relativeTime = remember(item.timestamp) {
        DateUtils.getRelativeTimeSpanString(
            item.timestamp,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
        ).toString()
    }
    val pasteLabel = stringResource(I18nR.string.kbui_clipboard_paste)
    val pinnedLabel = stringResource(I18nR.string.kbui_panel_clip_pinned)
    val cardDescription = listOfNotNull(
        item.text?.take(80),
        pinnedLabel.takeIf { pinned },
        relativeTime,
    ).joinToString(", ")
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Column {
            Column(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = pasteLabel) { onPaste(item) }
                    .semantics { contentDescription = cardDescription }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (item.imageUri != null) {
                    AsyncImage(
                        model = item.imageUri,
                        contentDescription = stringResource(I18nR.string.kbui_clipboard_image),
                        modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)),
                    )
                    Text(stringResource(I18nR.string.keyboard_panel_paste_image), style = MaterialTheme.typography.labelMedium)
                } else {
                    Text(item.text.orEmpty(), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    if (pinned) {
                        Text(pinnedLabel, style = MaterialTheme.typography.labelMedium)
                    }
                    Text(relativeTime, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (onDelete != null || onTogglePin != null) {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(painterResource(BaseR.drawable.more_vert_24px), stringResource(I18nR.string.kbui_panel_clip_actions))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            onTogglePin?.let { toggle ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (pinned) I18nR.string.kbui_panel_clip_unpin else I18nR.string.kbui_panel_clip_pin)) },
                                    onClick = { menuOpen = false; toggle(item) },
                                )
                            }
                            onDelete?.let { delete ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(I18nR.string.kbui_panel_clip_delete)) },
                                    onClick = { menuOpen = false; delete(item) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------- layout / resize

/**
 * Gboard's keyboard-layout controls in one panel: one-handed side
 * (drives the existing [TelosKeyboardState.oneHandedSide] container),
 * height and scale sliders (persisted through [TelosKeyboardAppearance],
 * so they take effect immediately and survive), and floating mode when
 * the host wires [onFloatingChange] (the IME window itself lives in the
 * service/view, outside this file).
 */
@Composable
fun KeyboardLayoutPanel(
    floating: Boolean = false,
    onFloatingChange: ((Boolean) -> Unit)? = null,
    onClose: (() -> Unit)? = null,
) {
    val state = TelosKeyboardState
    val context = LocalContext.current
    val selectedLabel = stringResource(I18nR.string.kbui_selected)

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                PanelTitle(stringResource(I18nR.string.kbui_gboard_b_layout_title))
            }
            if (onClose != null) {
                IconButton(onClick = onClose) {
                    Icon(
                        painterResource(BaseR.drawable.close_24px),
                        contentDescription = stringResource(I18nR.string.kbui_gboard_b_close),
                    )
                }
            }
        }

        Text(
            stringResource(I18nR.string.kbui_one_handed),
            style = MaterialTheme.typography.labelLarge,
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val options = listOf(
                OneHandedSide.Off to stringResource(I18nR.string.kbui_gboard_b_one_handed_off),
                OneHandedSide.Left to stringResource(I18nR.string.kbui_gboard_b_one_handed_left),
                OneHandedSide.Right to stringResource(I18nR.string.kbui_gboard_b_one_handed_right),
            )
            options.forEachIndexed { index, (side, label) ->
                val selected = state.oneHandedSide == side
                SegmentedButton(
                    selected = selected,
                    onClick = { state.oneHandedSide = side },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    modifier = Modifier.semantics {
                        if (selected) stateDescription = selectedLabel
                    },
                ) {
                    Text(label)
                }
            }
        }

        Text(
            stringResource(I18nR.string.kbui_gboard_b_layout_height),
            style = MaterialTheme.typography.labelLarge,
        )
        Slider(
            value = TelosKeyboardAppearance.keyHeightDp,
            onValueChange = { TelosKeyboardAppearance.keyHeightDp = it },
            onValueChangeFinished = { TelosKeyboardAppearance.save(context) },
            valueRange = 44f..68f,
            steps = 11,

        )

        Text(
            stringResource(I18nR.string.kbui_gboard_b_layout_scale),
            style = MaterialTheme.typography.labelLarge,
        )
        Slider(
            value = TelosKeyboardAppearance.keyboardScale,
            onValueChange = { TelosKeyboardAppearance.keyboardScale = it },
            onValueChangeFinished = { TelosKeyboardAppearance.save(context) },
            valueRange = 0.85f..1.25f,
            steps = 7,
        )

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(I18nR.string.kbui_gboard_b_layout_floating),
                    style = MaterialTheme.typography.labelLarge,
                )
                if (onFloatingChange == null) {
                    Text(
                        stringResource(I18nR.string.kbui_gboard_b_layout_floating_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Switch(
                checked = floating,
                onCheckedChange = onFloatingChange,
                enabled = onFloatingChange != null,
            )
        }
    }
}

/**
 * Drag handle for Gboard-style resize: dragging vertically adjusts the
 * key height live and persists on release. Place it above the keyboard
 * in the view; it needs no other wiring.
 */
@Composable
fun KeyboardResizeHandle(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val label = stringResource(I18nR.string.kbui_gboard_b_layout_resize)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 24.dp)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { TelosKeyboardAppearance.save(context) },
                    onDragCancel = { TelosKeyboardAppearance.save(context) },
                ) { change, dragAmount ->
                    change.consume()
                    val deltaDp = with(density) { dragAmount.toDp().value }
                    TelosKeyboardAppearance.keyHeightDp =
                        (TelosKeyboardAppearance.keyHeightDp - deltaDp).coerceIn(44f, 68f)
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = label
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(width = 40.dp, height = 4.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
    }
}
