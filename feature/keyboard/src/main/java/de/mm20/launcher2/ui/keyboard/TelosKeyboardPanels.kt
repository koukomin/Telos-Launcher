package de.mm20.launcher2.ui.keyboard

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import java.util.Date
import kotlinx.coroutines.delay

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

@Composable
fun EmojiKeyboardGrid(height: Dp = 240.dp, onSelectEmoji: (String) -> Unit) {
    de.mm20.launcher2.ui.component.emojipicker.EmojiPicker(
        modifier = Modifier.fillMaxWidth().height(height).padding(8.dp),
        onEmojiSelected = onSelectEmoji,
    )
}

@Composable
fun ClipboardPanel(
    items: List<ClipboardItem>,
    onPasteItem: (ClipboardItem) -> Unit,
    onDeleteItem: ((ClipboardItem) -> Unit)? = null,
    onTogglePin: ((ClipboardItem) -> Unit)? = null,
    isPinned: (ClipboardItem) -> Boolean = { false },
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PanelTitle(stringResource(I18nR.string.keyboard_panel_clipboard_title))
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
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(items, key = { it.id }) { item ->
                    ClipboardCard(item, isPinned(item), onPasteItem, onDeleteItem, onTogglePin)
                }
            }
        }
    }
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
    val context = LocalContext.current
    val date = remember(item.timestamp, context) {
        Date(item.timestamp).let { "${DateFormat.getDateFormat(context).format(it)} · ${DateFormat.getTimeFormat(context).format(it)}" }
    }
    val pasteLabel = stringResource(I18nR.string.kbui_clipboard_paste)
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.width(176.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Column {
            Column(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = pasteLabel) { onPaste(item) }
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
                        Text(stringResource(I18nR.string.kbui_panel_clip_pinned), style = MaterialTheme.typography.labelMedium)
                    }
                    Text(date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
