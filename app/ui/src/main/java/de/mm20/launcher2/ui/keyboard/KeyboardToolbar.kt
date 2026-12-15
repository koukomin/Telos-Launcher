package de.mm20.launcher2.ui.keyboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.ui.component.TelosCyber

@Composable
internal fun KeyboardToolbar(
    onVibrate: () -> Unit,
    onToggleIncognito: () -> Unit,
    onSwitchLanguage: () -> Unit,
    onPasteClipboardItem: (ClipboardItem) -> Unit,
    onStartVoiceTyping: () -> Unit,
) {
    val state = TelosKeyboardState
    val legacy = TelosKeyboardAppearance.theme == KeyboardTheme.Telos
    val colors = MaterialTheme.colorScheme
    val primaryColor = if (legacy) TelosKeyboardAppearance.accent else colors.primary

    if (state.isListeningVoice) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                // Cyber Voice Badge
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = TelosCyber.NeonCyan.copy(alpha = 0.2f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, TelosCyber.NeonCyan)
                ) {
                    Text(
                        text = if (legacy) "🎙️ STT · ${state.voiceActiveLanguage.uppercase()}" else state.voiceActiveLanguage.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (legacy) TelosCyber.NeonCyan else colors.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = state.voicePartialText.ifBlank { "Listening..." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (legacy && state.voicePartialText.isNotBlank()) TelosCyber.NeonGreen else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = {
                    onVibrate()
                    onStartVoiceTyping()
                }
            ) {
                Icon(
                    painterResource(BaseR.drawable.close_24px),
                    contentDescription = stringResource(I18nR.string.close),
                    tint = if (legacy) TelosCyber.NeonMagenta else colors.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Emoji Mode Button
            IconButton(
                onClick = {
                    onVibrate()
                    state.keyboardMode = if (state.keyboardMode == KeyboardMode.Emojis) KeyboardMode.Letters else KeyboardMode.Emojis
                }
            ) {
                if (state.keyboardMode == KeyboardMode.Emojis) {
                    Text("ABC", fontSize = 13.sp)
                } else {
                    Icon(
                        painterResource(BaseR.drawable.emoji_people_24px),
                        contentDescription = stringResource(I18nR.string.tag_icon_emoji),
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // Clipboard Panel Button
            IconButton(
                onClick = {
                    onVibrate()
                    state.keyboardMode = if (state.keyboardMode == KeyboardMode.Clipboard) KeyboardMode.Letters else KeyboardMode.Clipboard
                }
            ) {
                Icon(
                    painterResource(BaseR.drawable.content_copy_24px),
                    contentDescription = stringResource(I18nR.string.desktop_opsec_clipboard_title),
                    modifier = Modifier.size(20.dp),
                    tint = if (state.keyboardMode == KeyboardMode.Clipboard) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // D-Pad Text Editing Panel Button
            IconButton(
                onClick = {
                    onVibrate()
                    state.keyboardMode = if (state.keyboardMode == KeyboardMode.TextEditing) KeyboardMode.Letters else KeyboardMode.TextEditing
                }
            ) {
                Icon(
                    painterResource(BaseR.drawable.edit_24px),
                    contentDescription = stringResource(I18nR.string.hc_edit),
                    modifier = Modifier.size(20.dp),
                    tint = if (state.keyboardMode == KeyboardMode.TextEditing) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // One-Handed Mode Toggle Button
            IconButton(
                onClick = {
                    onVibrate()
                    state.oneHandedSide = when (state.oneHandedSide) {
                        OneHandedSide.Off -> OneHandedSide.Right
                        OneHandedSide.Right -> OneHandedSide.Left
                        OneHandedSide.Left -> OneHandedSide.Off
                    }
                }
            ) {
                Icon(
                    painterResource(BaseR.drawable.settings_24px),
                    contentDescription = "One-Handed Mode",
                    modifier = Modifier.size(20.dp),
                    tint = if (state.oneHandedSide != OneHandedSide.Off) primaryColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Incognito / Private Mode Toggle
            IconButton(
                onClick = {
                    onVibrate()
                    onToggleIncognito()
                }
            ) {
                Icon(
                    painterResource(BaseR.drawable.lock_24px),
                    contentDescription = stringResource(I18nR.string.keyboard_incognito_title),
                    tint = if (state.privateMode) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Quick Clipboard Snippet Chip (Text or Image Thumbnail)
        val lastClip = state.lastClipboardItem.takeUnless { state.privateMode }
        if (lastClip != null && ((lastClip.text != null && lastClip.text.length > 0) || lastClip.imageUri != null)) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        onVibrate()
                        onPasteClipboardItem(lastClip)
                    },
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (lastClip.imageUri != null) {
                        AsyncImage(
                            model = lastClip.imageUri,
                            contentDescription = "Clipboard Image",
                            modifier = Modifier.size(22.dp).clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = "Image",
                            maxLines = 1,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    } else if (lastClip.text != null) {
                        Text(
                            text = "📋 " + lastClip.text,
                            maxLines = 1,
                            fontSize = 12.sp,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }

        // Language Pill Switcher
        Text(
            text = state.currentLanguage.locale.language.uppercase(),
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            color = primaryColor,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable {
                    onVibrate()
                    onSwitchLanguage()
                }
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
internal fun KeyboardRoundTool(icon: Int, label: String, selected: Boolean, onClick: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Surface(
            shape = CircleShape,
            color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
            contentColor = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
        ) {
            Box(modifier = Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                Icon(painterResource(icon), label, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
internal fun KeyboardCandidateStrip(suggestions: List<String>, onSelectWord: (String) -> Unit) {
    if (suggestions.isEmpty()) return

    val visible = listOf(suggestions.getOrNull(1), suggestions.first(), suggestions.getOrNull(2))
    Row(
        modifier = Modifier.fillMaxWidth().height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        visible.forEachIndexed { index, word ->
            if (index > 0) {
                VerticalDivider(
                    modifier = Modifier.height(20.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            Box(
                modifier = Modifier.weight(1f).fillMaxHeight()
                    .then(if (word == null) Modifier else Modifier.clickable { onSelectWord(word) })
                    .padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (word != null) {
                    Text(
                        text = word,
                        fontSize = 15.sp,
                        fontWeight = if (index == 1) FontWeight.Medium else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
