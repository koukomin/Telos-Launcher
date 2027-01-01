@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.mm20.launcher2.ui.keyboard


import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import coil.compose.AsyncImage
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.base.R as BaseR

@Composable
fun TextEditingPanel(onAction: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            stringResource(I18nR.string.keyboard_panel_edit_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(onClick = { onAction("select_all") }, modifier = Modifier.weight(1f)) { Text(stringResource(I18nR.string.hc_select_all), fontSize = 11.sp) }
            Button(onClick = { onAction("copy") }, modifier = Modifier.weight(1f)) { Text(stringResource(I18nR.string.hc_copy), fontSize = 11.sp) }
            Button(onClick = { onAction("cut") }, modifier = Modifier.weight(1f)) { Text(stringResource(I18nR.string.hc_cut), fontSize = 11.sp) }
            Button(onClick = { onAction("paste") }, modifier = Modifier.weight(1f)) { Text(stringResource(I18nR.string.hc_paste), fontSize = 11.sp) }
        }

        // 4-Way D-Pad
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(onClick = { onAction("up") }) {
                Icon(painterResource(BaseR.drawable.keyboard_arrow_up_24px), contentDescription = stringResource(I18nR.string.pdft_move_up))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onAction("left") }) {
                    Icon(painterResource(BaseR.drawable.arrow_back_24px), contentDescription = stringResource(I18nR.string.hc_previous))
                }
                IconButton(onClick = { onAction("right") }) {
                    Icon(painterResource(BaseR.drawable.arrow_forward_24px), contentDescription = stringResource(I18nR.string.hc_next))
                }
            }
            IconButton(onClick = { onAction("down") }) {
                Icon(painterResource(BaseR.drawable.keyboard_arrow_down_24px), contentDescription = stringResource(I18nR.string.pdft_move_down))
            }
        }
    }
}

@Composable
fun EmojiKeyboardGrid(onSelectEmoji: (String) -> Unit) {
    de.mm20.launcher2.ui.component.emojipicker.EmojiPicker(
        modifier = Modifier.fillMaxWidth().height(240.dp).padding(8.dp),
        onEmojiSelected = onSelectEmoji,
    )
}

@Composable
fun ClipboardPanel(
    items: List<ClipboardItem>,
    onPasteItem: (ClipboardItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(I18nR.string.keyboard_panel_clipboard_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )

        if (items.size > 0) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(items) { _, item ->
                    Surface(
                        modifier = Modifier
                            .widthIn(min = 120.dp, max = 220.dp)
                            .height(140.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onPasteItem(item) },
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (item.imageUri != null) {
                                AsyncImage(
                                    model = item.imageUri,
                                    contentDescription = stringResource(I18nR.string.desktop_opsec_clipboard_title),
                                    modifier = Modifier
                                        .size(90.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    stringResource(I18nR.string.keyboard_panel_paste_image),
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else if (item.text != null) {
                                Text(
                                    text = item.text,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 5,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Text(
                stringResource(I18nR.string.od_no_results),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
