@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.mm20.launcher2.ui.keyboard

import de.mm20.launcher2.ui.component.TelosCyber

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

/**
 * Gboard-style top strip content: the toolbar shown when there are no
 * suggestions (emoji / clipboard / text editing / one-handed / incognito /
 * settings shortcuts, recent-clipboard chip, language pill), the voice-typing
 * status row, and the three-candidate suggestion strip below.
 */
@Composable
fun KeyboardToolbar(
    onVibrate: () -> Unit,
    onToggleIncognito: () -> Unit,
    onSwitchLanguage: () -> Unit,
    onPasteClipboardItem: (ClipboardItem) -> Unit,
    onStartVoiceTyping: () -> Unit,
    // Wiring: shown only when the service supplies a route to keyboard
    // settings; null keeps the button (and a dead tap target) out of the UI.
    onOpenKeyboardSettings: (() -> Unit)? = null,
) {
    val state = TelosKeyboardState
    val legacy = TelosKeyboardAppearance.theme == KeyboardTheme.Telos
    val colors = MaterialTheme.colorScheme
    val primaryColor = if (legacy) TelosKeyboardAppearance.accent else colors.primary

    if (state.isListeningVoice) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                // Pulsing recording dot, as in Gboard's voice strip.
                val pulse = rememberInfiniteTransition(label = "voicePulse")
                val dotAlpha by pulse.animateFloat(
                    initialValue = 0.35f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 700),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "voiceDotAlpha",
                )
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .alpha(dotAlpha)
                        .background(colors.error, CircleShape)
                        .clearAndSetSemantics {},
                )
                // Cyber Voice Badge
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (legacy) TelosCyber.NeonCyan.copy(alpha = 0.2f) else colors.primaryContainer,
                    border = BorderStroke(1.dp, if (legacy) TelosCyber.NeonCyan else colors.primary)
                ) {
                    Text(
                        text = state.voiceActiveLanguage.uppercase(java.util.Locale.ROOT),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (legacy) TelosCyber.NeonCyan else colors.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        fontWeight = FontWeight.Bold
                    )
                }
                if (state.privateMode) {
                    Icon(
                        painterResource(BaseR.drawable.lock_24px),
                        contentDescription = stringResource(I18nR.string.kbg_a_incognito_active),
                        tint = colors.error,
                        modifier = Modifier.size(16.dp),
                    )
                }

                Text(
                    text = state.voicePartialText.ifBlank { stringResource(I18nR.string.keyboard_stt_listening) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (legacy && state.voicePartialText.isNotBlank()) TelosCyber.NeonGreen else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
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
                    contentDescription = stringResource(I18nR.string.kbui_voice_stop),
                    tint = if (legacy) TelosCyber.NeonMagenta else colors.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        return
    }

    val stateOn = stringResource(I18nR.string.kbg_a_state_on)
    val stateOff = stringResource(I18nR.string.kbg_a_state_off)
    fun Modifier.toggleState(on: Boolean): Modifier = semantics {
        stateDescription = if (on) stateOn else stateOff
    }
    fun Modifier.selectedTool(on: Boolean, container: Color? = null): Modifier =
        if (on) clip(CircleShape).background(container ?: colors.primaryContainer) else this

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val emojiOpen = state.keyboardMode == KeyboardMode.Emojis
            val lettersLabel = stringResource(I18nR.string.kbui_key_letters)
            // Emoji Mode Button
            IconButton(
                modifier = Modifier
                    .selectedTool(emojiOpen)
                    .toggleState(emojiOpen)
                    .then(
                        if (emojiOpen) Modifier.semantics { contentDescription = lettersLabel }
                        else Modifier
                    ),
                onClick = {
                    onVibrate()
                    state.keyboardMode = if (emojiOpen) KeyboardMode.Letters else KeyboardMode.Emojis
                }
            ) {
                if (emojiOpen) {
                    Text(
                        "ABC",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryColor,
                    )
                } else {
                    Icon(
                        painterResource(BaseR.drawable.emoji_people_24px),
                        contentDescription = stringResource(I18nR.string.tag_icon_emoji),
                        modifier = Modifier.size(20.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }

            val clipboardOpen = state.keyboardMode == KeyboardMode.Clipboard
            // Clipboard Panel Button
            IconButton(
                modifier = Modifier.selectedTool(clipboardOpen).toggleState(clipboardOpen),
                onClick = {
                    onVibrate()
                    state.keyboardMode = if (clipboardOpen) KeyboardMode.Letters else KeyboardMode.Clipboard
                }
            ) {
                Icon(
                    painterResource(BaseR.drawable.content_copy_24px),
                    contentDescription = stringResource(I18nR.string.desktop_opsec_clipboard_title),
                    modifier = Modifier.size(20.dp),
                    tint = if (clipboardOpen) primaryColor else colors.onSurfaceVariant
                )
            }

            val textEditingOpen = state.keyboardMode == KeyboardMode.TextEditing
            // D-Pad Text Editing Panel Button
            IconButton(
                modifier = Modifier.selectedTool(textEditingOpen).toggleState(textEditingOpen),
                onClick = {
                    onVibrate()
                    state.keyboardMode = if (textEditingOpen) KeyboardMode.Letters else KeyboardMode.TextEditing
                }
            ) {
                Icon(
                    painterResource(BaseR.drawable.edit_24px),
                    contentDescription = stringResource(I18nR.string.kbg_a_text_editing),
                    modifier = Modifier.size(20.dp),
                    tint = if (textEditingOpen) primaryColor else colors.onSurfaceVariant
                )
            }

            val layoutOpen = state.keyboardMode == KeyboardMode.Layout
            IconButton(
                modifier = Modifier.selectedTool(layoutOpen).toggleState(layoutOpen),
                onClick = {
                    onVibrate()
                    state.keyboardMode = if (layoutOpen) KeyboardMode.Letters else KeyboardMode.Layout
                },
            ) {
                Icon(
                    painterResource(BaseR.drawable.aspect_ratio_24px),
                    contentDescription = stringResource(I18nR.string.kbui_gboard_b_layout_title),
                    modifier = Modifier.size(20.dp),
                    tint = if (layoutOpen) primaryColor else colors.onSurfaceVariant,
                )
            }

            val oneHandedOn = state.oneHandedSide != OneHandedSide.Off
            // One-Handed Mode Toggle Button. Drawn in code: the settings gear
            // used here before read as "settings", and base has no
            // one-handed drawable yet.
            val oneHandedIcon = remember { oneHandedImageVector() }
            IconButton(
                modifier = Modifier.selectedTool(oneHandedOn).toggleState(oneHandedOn),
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
                    imageVector = oneHandedIcon,
                    contentDescription = stringResource(I18nR.string.kbui_one_handed),
                    modifier = Modifier.size(20.dp),
                    tint = if (oneHandedOn) primaryColor else colors.onSurfaceVariant
                )
            }

            // Incognito / Private Mode Toggle. In a private editor (password /
            // no-learning field) privacy is forced by the field, so the toggle
            // is disabled instead of flipping a flag that changes nothing.
            val privateEditor = state.privateEditor
            IconButton(
                modifier = Modifier
                    .selectedTool(state.privateMode, colors.errorContainer)
                    .toggleState(state.privateMode),
                enabled = !privateEditor,
                onClick = {
                    onVibrate()
                    onToggleIncognito()
                }
            ) {
                Icon(
                    painterResource(BaseR.drawable.lock_24px),
                    contentDescription = stringResource(
                        if (privateEditor) I18nR.string.kbg_a_private_field
                        else I18nR.string.keyboard_incognito_title
                    ),
                    tint = if (state.privateMode) colors.error else colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            if (onOpenKeyboardSettings != null) {
                IconButton(
                    onClick = {
                        onVibrate()
                        onOpenKeyboardSettings()
                    }
                ) {
                    Icon(
                        painterResource(BaseR.drawable.settings_24px),
                        contentDescription = stringResource(I18nR.string.kbg_a_settings),
                        modifier = Modifier.size(20.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
        }

        // Quick Clipboard Snippet Chip (Text or Image Thumbnail), as in
        // Gboard's empty strip. Width-capped so it cannot squeeze the tool
        // row into scrolling on narrow screens.
        val lastClip = state.lastClipboardItem.takeUnless { state.privateMode }
        if (lastClip != null && ((lastClip.text != null && lastClip.text.length > 0) || lastClip.imageUri != null)) {
            val pasteDescription = stringResource(
                I18nR.string.kbg_a_clipboard_paste_text,
                lastClip.text?.take(40) ?: stringResource(I18nR.string.kbui_clipboard_image_label),
            )
            Surface(
                modifier = Modifier
                    .widthIn(max = 168.dp)
                    .padding(horizontal = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = pasteDescription
                    }
                    .clickable {
                        onVibrate()
                        onPasteClipboardItem(lastClip)
                    },
                color = colors.primaryContainer,
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (lastClip.imageUri != null) {
                        AsyncImage(
                            model = lastClip.imageUri,
                            contentDescription = stringResource(I18nR.string.kbui_clipboard_image),
                            modifier = Modifier.size(22.dp).clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = stringResource(I18nR.string.kbui_clipboard_image_label),
                            maxLines = 1,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onPrimaryContainer
                        )
                    } else if (lastClip.text != null) {
                        Text(
                            text = lastClip.text,
                            maxLines = 1,
                            fontSize = 12.sp,
                            overflow = TextOverflow.Ellipsis,
                            color = colors.onPrimaryContainer
                        )
                    }
                }
            }
        }

        val languageSwitchLabel = stringResource(
            I18nR.string.kbui_language_switch, state.currentLanguage.label,
        )
        // Language Pill Switcher. The full tag keeps en-GB / en-US / pt-BR
        // distinct (the bare language code collapsed them); the spacebar
        // already carries the full language name. 48dp touch target.
        Box(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceContainerHighest)
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    contentDescription = languageSwitchLabel
                }
                .clickable {
                    onVibrate()
                    onSwitchLanguage()
                }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = state.currentLanguage.tag.uppercase(java.util.Locale.ROOT),
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                maxLines = 1,
                color = primaryColor,
            )
        }
    }
}

@Composable
fun KeyboardRoundTool(
    icon: Int,
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    stateDescription: String? = null,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(48.dp)
            .then(
                if (stateDescription == null) Modifier
                else Modifier.semantics { this.stateDescription = stateDescription }
            ),
    ) {
        Surface(
            shape = CircleShape,
            color = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainerHigh,
            contentColor = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .alpha(if (enabled) 1f else 0.55f),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(icon), label, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private data class Candidate(val word: String, val isTop: Boolean, val isVerbatim: Boolean)

/**
 * Three-candidate strip in Gboard order: alternative, top suggestion
 * (centre, bold — the autocorrect candidate once the service applies it on
 * space), alternative. When the top suggestion diverges from what was typed
 * (a correction rather than a completion), the left slot keeps the verbatim
 * typed word so it stays one tap away, as in Gboard.
 *
 * [onRemoveSuggestion] enables Gboard's long-press-to-remove; null disables
 * the long press until the dictionary grows a forget-word API.
 */
@Composable
fun KeyboardCandidateStrip(
    suggestions: List<String>,
    typedWord: String? = null,
    onRemoveSuggestion: ((String) -> Unit)? = null,
    onSelectWord: (String) -> Unit,
) {
    if (suggestions.isEmpty()) return

    val top = suggestions.first()
    val typed = typedWord?.takeIf { it.isNotBlank() }
    val showVerbatim = typed != null &&
        typed.length >= 3 &&
        !top.equals(typed, ignoreCase = true) &&
        !top.startsWith(typed, ignoreCase = true) &&
        suggestions.none { it.equals(typed, ignoreCase = true) }
    val visible: List<Candidate?> = if (showVerbatim) {
        listOf(
            Candidate(typed, isTop = false, isVerbatim = true),
            Candidate(top, isTop = true, isVerbatim = false),
            suggestions.getOrNull(1)?.let { Candidate(it, isTop = false, isVerbatim = false) },
        )
    } else {
        listOf(
            suggestions.getOrNull(1)?.let { Candidate(it, isTop = false, isVerbatim = false) },
            Candidate(top, isTop = true, isVerbatim = false),
            suggestions.getOrNull(2)?.let { Candidate(it, isTop = false, isVerbatim = false) },
        )
    }

    val useLabel = stringResource(I18nR.string.kbg_a_suggestion_use)
    val removeLabel = stringResource(I18nR.string.kbg_a_suggestion_remove)
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        visible.forEachIndexed { index, candidate ->
            if (index > 0 && candidate != null && visible[index - 1] != null) {
                VerticalDivider(
                    modifier = Modifier.height(20.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
            if (candidate == null) {
                // Keep the top suggestion centred with 1-2 candidates, but
                // leave no divider, ripple or semantics in the empty slot.
                Spacer(Modifier.weight(1f).fillMaxHeight().clearAndSetSemantics {})
            } else {
                val candidateState = when {
                    candidate.isTop -> stringResource(I18nR.string.kbg_a_suggestion_top)
                    candidate.isVerbatim -> stringResource(I18nR.string.kbg_a_suggestion_verbatim)
                    else -> null
                }
                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        // Expose one canonical accessibility label for the whole
                        // hit target, not a merged/possibly ellipsized child Text.
                        .semantics(mergeDescendants = true) {
                            contentDescription = candidate.word
                            candidateState?.let { stateDescription = it }
                        }
                        .combinedClickable(
                            role = Role.Button,
                            onClickLabel = useLabel,
                            onLongClickLabel = if (onRemoveSuggestion != null && !candidate.isVerbatim) {
                                removeLabel
                            } else null,
                            onLongClick = if (onRemoveSuggestion != null && !candidate.isVerbatim) {
                                { onRemoveSuggestion(candidate.word) }
                            } else null,
                            onClick = { onSelectWord(candidate.word) },
                        )
                        .padding(horizontal = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = candidate.word,
                        // The button already speaks the complete candidate.
                        modifier = Modifier.clearAndSetSemantics {},
                        fontSize = 15.sp,
                        fontWeight = if (candidate.isTop) FontWeight.Bold else FontWeight.Normal,
                        color = if (candidate.isTop) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Small keyboard with an expand chevron; drawn, no bundled asset. */
private fun oneHandedImageVector(): ImageVector =
    ImageVector.Builder(
        name = "oneHanded",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            // Keyboard outline.
            moveTo(4f, 7f)
            lineTo(14f, 7f)
            quadTo(16f, 7f, 16f, 9f)
            lineTo(16f, 15f)
            quadTo(16f, 17f, 14f, 17f)
            lineTo(4f, 17f)
            quadTo(2f, 17f, 2f, 15f)
            lineTo(2f, 9f)
            quadTo(2f, 7f, 4f, 7f)
            close()
            // Expand chevron.
            moveTo(18.5f, 9f)
            lineTo(21.5f, 12f)
            lineTo(18.5f, 15f)
        }
        path(fill = SolidColor(Color.Black)) {
            // Key dots.
            listOf(5f, 8f, 11f, 14f).forEach { x ->
                moveTo(x - 0.8f, 10.2f)
                lineTo(x + 0.8f, 10.2f)
                lineTo(x + 0.8f, 11.8f)
                lineTo(x - 0.8f, 11.8f)
                close()
            }
            moveTo(5f, 14f)
            lineTo(13f, 14f)
            lineTo(13f, 15.2f)
            lineTo(5f, 15.2f)
            close()
        }
    }.build()
