@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.mm20.launcher2.ui.keyboard

import de.mm20.launcher2.ui.component.TelosCyber

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import kotlinx.coroutines.delay

@Composable
fun TelosKeyboardView(
    onKeyTap: (String) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    onSpace: () -> Unit,
    onToggleIncognito: () -> Unit,
    onSwitchLanguage: () -> Unit,
    onSelectLanguage: (KeyboardLanguage) -> Unit,
    onPickSystemKeyboard: () -> Unit,
    onSelectSuggestion: (String) -> Unit,
    onPasteClipboardItem: (ClipboardItem) -> Unit,
    onStartVoiceTyping: () -> Unit,
    onTextEditingAction: (String) -> Unit,
    onVibrate: () -> Unit,
    credentialStrip: @Composable () -> Unit = {},
) {
    val state = TelosKeyboardState
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLow

    OneHandedContainer(
        oneHandedSide = state.oneHandedSide,
        onExpand = { state.oneHandedSide = OneHandedSide.Off },
        onSwitchSide = {
            state.oneHandedSide = if (state.oneHandedSide == OneHandedSide.Left) OneHandedSide.Right else OneHandedSide.Left
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(surfaceColor)
                .navigationBarsPadding()
                .padding(start = 3.dp, end = 3.dp, top = 4.dp, bottom = 4.dp)
        ) {
            val suggestions = if (state.keyboardMode == KeyboardMode.Letters && !state.privateMode) {
                TelosKeyboardBuffer.activeSuggestions.toList()
            } else emptyList()
            var showTools by remember(suggestions.isEmpty()) { mutableStateOf(suggestions.isEmpty()) }

            Row(modifier = Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                if (suggestions.isNotEmpty() && !state.isListeningVoice) {
                    IconButton(onClick = { showTools = !showTools }) {
                        Icon(
                            painterResource(BaseR.drawable.keyboard_24px),
                            contentDescription = stringResource(I18nR.string.keyboard_settings_category),
                        )
                    }
                }
                Box(Modifier.weight(1f)) {
                    if (showTools || state.isListeningVoice) {
                        GboardToolbar(
                            onVibrate = onVibrate,
                            onToggleIncognito = onToggleIncognito,
                            onSwitchLanguage = onSwitchLanguage,
                            onPasteClipboardItem = onPasteClipboardItem,
                            onStartVoiceTyping = onStartVoiceTyping,
                        )
                    } else {
                        GboardCandidateStrip(suggestions) { word ->
                            onVibrate()
                            onSelectSuggestion(word)
                        }
                    }
                }
            }
            credentialStrip()

            Box(modifier = Modifier.fillMaxWidth()) {
                // Main Keyboard Area
                when (state.keyboardMode) {
                    KeyboardMode.Letters -> CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        LetterKeyboardGrid(
                            onKeyTap = onKeyTap,
                            onBackspace = onBackspace,
                            onEnter = onEnter,
                            onSpace = onSpace,
                            onVibrate = onVibrate,
                            onSwitchLanguage = onSwitchLanguage,
                            onSelectLanguage = onSelectLanguage,
                            onPickSystemKeyboard = onPickSystemKeyboard,
                            onMoveCursor = { steps ->
                                val direction = if (steps < 0) "left" else "right"
                                repeat(kotlin.math.abs(steps)) { onTextEditingAction(direction) }
                            },
                        )
                    }
                    KeyboardMode.Numbers ->
                        SymbolKeyboardGrid(
                            isSymbols = false,
                            onKeyTap = onKeyTap,
                            onBackspace = onBackspace,
                            onEnter = onEnter,
                            onSpace = onSpace,
                            onVibrate = onVibrate,
                        )
                    KeyboardMode.Symbols ->
                        SymbolKeyboardGrid(
                            isSymbols = true,
                            onKeyTap = onKeyTap,
                            onBackspace = onBackspace,
                            onEnter = onEnter,
                            onSpace = onSpace,
                            onVibrate = onVibrate,
                        )
                    KeyboardMode.Emojis ->
                        EmojiKeyboardGrid { emoji ->
                            onVibrate()
                            onKeyTap(emoji)
                        }
                    KeyboardMode.Clipboard ->
                        ClipboardPanel(
                            items = state.clipboardItems,
                            onPasteItem = { item ->
                                onVibrate()
                                onPasteClipboardItem(item)
                            }
                        )
                    KeyboardMode.TextEditing ->
                        TextEditingPanel(
                            onAction = { action ->
                                onVibrate()
                                onTextEditingAction(action)
                            }
                        )
                    KeyboardMode.Numpad ->
                        NumpadGrid(
                            onKeyTap = onKeyTap,
                            onBackspace = onBackspace,
                            onEnter = onEnter,
                            onVibrate = onVibrate
                        )
                    KeyboardMode.Translate ->
                        SymbolKeyboardGrid(
                            isSymbols = false,
                            onKeyTap = onKeyTap,
                            onBackspace = onBackspace,
                            onEnter = onEnter,
                            onSpace = onSpace,
                            onVibrate = onVibrate
                        )
                }

                // Visual Swipe Trail Overlay
                GlideTypingTrailOverlay()

                // Floating Key Preview Bubble (Magnifier)
                val previewText = state.activeKeyPreview
                if (previewText != null) {
                    KeyPreviewBubble(text = previewText)
                }
            }
        }
    }
}

@Composable
private fun GlideTypingTrailOverlay() {
    val pathColor = TelosKeyboardAppearance.accent
    val pts = TelosGlideTyping.currentPathPoints.toList()
    if (pts.size > 1) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val p = Path()
            val start = pts[0]
            p.moveTo(start.x, start.y)
            var i = 1
            while (i < pts.size) {
                val pt = pts[i]
                p.lineTo(pt.x, pt.y)
                i++
            }
            drawPath(
                path = p,
                color = pathColor,
                style = Stroke(
                    width = 7.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}

@Composable
private fun OneHandedContainer(
    oneHandedSide: OneHandedSide,
    onExpand: () -> Unit,
    onSwitchSide: () -> Unit,
    content: @Composable () -> Unit
) {
    if (oneHandedSide == OneHandedSide.Off) {
        content()
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = if (oneHandedSide == OneHandedSide.Left) Arrangement.Start else Arrangement.End
        ) {
            if (oneHandedSide == OneHandedSide.Right) {
                OneHandedControls(onExpand = onExpand, onSwitchSide = onSwitchSide)
            }

            Box(modifier = Modifier.fillMaxWidth(0.85f)) {
                content()
            }

            if (oneHandedSide == OneHandedSide.Left) {
                OneHandedControls(onExpand = onExpand, onSwitchSide = onSwitchSide)
            }
        }
    }
}

@Composable
private fun OneHandedControls(onExpand: () -> Unit, onSwitchSide: () -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(onClick = onExpand) {
            Icon(painterResource(BaseR.drawable.arrow_forward_24px), contentDescription = "Expand")
        }
        IconButton(onClick = onSwitchSide) {
            Icon(painterResource(BaseR.drawable.arrow_back_24px), contentDescription = "Switch Side")
        }
    }
}

@Composable
private fun GboardToolbar(
    onVibrate: () -> Unit,
    onToggleIncognito: () -> Unit,
    onSwitchLanguage: () -> Unit,
    onPasteClipboardItem: (ClipboardItem) -> Unit,
    onStartVoiceTyping: () -> Unit,
) {
    val state = TelosKeyboardState
    val primaryColor = TelosKeyboardAppearance.accent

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
                        text = "🎙️ STT · ${state.voiceActiveLanguage.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TelosCyber.NeonCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = state.voicePartialText.ifBlank { "Listening..." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.voicePartialText.isNotBlank()) TelosCyber.NeonGreen else MaterialTheme.colorScheme.onSurfaceVariant,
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
                    contentDescription = "Stop Voice Typing",
                    tint = TelosCyber.NeonMagenta,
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
            // Voice Typing Microphone Button
            IconButton(
                onClick = {
                    onVibrate()
                    onStartVoiceTyping()
                }
            ) {
                Icon(
                    painterResource(BaseR.drawable.mic_24px),
                    contentDescription = "Voice Typing",
                    tint = if (state.isListeningVoice) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            // Emoji Mode Button
            IconButton(
                onClick = {
                    onVibrate()
                    state.keyboardMode = if (state.keyboardMode == KeyboardMode.Emojis) KeyboardMode.Letters else KeyboardMode.Emojis
                }
            ) {
                Text(
                    if (state.keyboardMode == KeyboardMode.Emojis) "ABC" else "😊",
                    fontSize = 17.sp,
                )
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
                    contentDescription = "Clipboard",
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
                    contentDescription = "Text Editing",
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
                    contentDescription = "Incognito",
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
private fun GboardCandidateStrip(
    suggestions: List<String>,
    onSelectWord: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val primaryWord = if (suggestions.size > 0) suggestions[0] else ""
        val word2 = if (suggestions.size > 1) suggestions[1] else null
        val word3 = if (suggestions.size > 2) suggestions[2] else null

        if (word2 != null) {
            CandidateItem(
                text = word2,
                isPrimary = false,
                modifier = Modifier.weight(1f),
                onClick = { onSelectWord(word2) }
            )
        }

        if (primaryWord.length > 0) {
            CandidateItem(
                text = primaryWord,
                isPrimary = true,
                modifier = Modifier.weight(1.2f),
                onClick = { onSelectWord(primaryWord) }
            )
        }

        if (word3 != null) {
            CandidateItem(
                text = word3,
                isPrimary = false,
                modifier = Modifier.weight(1f),
                onClick = { onSelectWord(word3) }
            )
        }
    }
}

@Composable
private fun CandidateItem(
    text: String,
    isPrimary: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() },
        color = if (isPrimary) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp)) {
            Text(
                text = text,
                fontSize = if (isPrimary) 15.sp else 13.sp,
                fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.Medium,
                color = if (isPrimary) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun LetterKeyboardGrid(
    onKeyTap: (String) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    onSpace: () -> Unit,
    onVibrate: () -> Unit,
    onSwitchLanguage: () -> Unit,
    onSelectLanguage: (KeyboardLanguage) -> Unit,
    onPickSystemKeyboard: () -> Unit,
    onMoveCursor: (Int) -> Unit,
) {
    val state = TelosKeyboardState
    val look = TelosKeyboardAppearance

    val language = state.currentLanguage
    val letterRows = if (state.alphabetExtras) language.extraPage else language.rows
    val activeLetters = remember(language) { language.rows.flatten().toSet() }
    val cursorStep = with(LocalDensity.current) { 12.dp.toPx() }
    val moveCursor by rememberUpdatedState(onMoveCursor)
    val showExtras = language.extraPage.isNotEmpty()
    var languageMenuOpen by remember { mutableStateOf(false) }
    var gridOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
            .onGloballyPositioned { gridOrigin = it.positionInRoot() }
            .pointerInput(language, state.alphabetExtras, state.privateMode) {
                if (state.alphabetExtras) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = down.position
                    val keys = TelosKeyboardHits.snapshot().filter { it.letter in activeLetters && it.letter.any(Char::isLetter) }
                    if (keys.none { it.bounds.contains(start + gridOrigin) }) return@awaitEachGesture
                    var dragging = false
                    val completed = drag(down.id) { change ->
                        val dist = (change.position - start).getDistance()
                        if (!dragging && dist > 28f) {
                            dragging = true
                            TelosGlideTyping.startSwipe()
                            TelosGlideTyping.addPoint(start + gridOrigin)
                        }
                        if (dragging) {
                            change.consume()
                            TelosGlideTyping.addPoint(change.position + gridOrigin)
                        }
                    }
                    if (dragging && completed) {
                        TelosGlideTyping.finishSwipe(language, keys, state.privateMode) { word ->
                            onKeyTap(word)
                            onSpace()
                        }
                    } else if (dragging) {
                        TelosGlideTyping.currentPathPoints.clear()
                    }
                }
            },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Dedicated Number Row (if enabled)
        if (look.showNumberRow) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").forEach { num ->
                    KeyboardKey(text = num, modifier = Modifier.weight(1f)) {
                        onVibrate()
                        onKeyTap(num)
                    }
                }
            }
        }

        letterRows.dropLast(1).forEachIndexed { rowIndex, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEachIndexed { index, char ->
                    val hint = if (rowIndex == 0 && look.showSymbolHints && !state.alphabetExtras && index < 10) {
                        "1234567890"[index].toString()
                    } else null
                    KeyboardKey(
                        text = char,
                        subLabel = hint,
                        modifier = Modifier.weight(1f),
                        alternateLetters = language.accents(char),
                        onSelectAlternate = onKeyTap,
                        tracksSwipe = !state.alphabetExtras,
                    ) {
                        onVibrate()
                        onKeyTap(char)
                    }
                }
            }
        }

        // Row 3 (Shift + Letters + Backspace)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Shift Key
            Surface(
                modifier = Modifier
                    .weight(1.3f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onVibrate()
                        if (state.isShifted && !state.isCapsLock) {
                            state.isCapsLock = true
                        } else {
                            state.isShifted = !state.isShifted
                            state.isCapsLock = false
                        }
                    },
                color = if (state.isCapsLock || state.isShifted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        if (state.isCapsLock) "⇪" else "⇧",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.isCapsLock || state.isShifted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            letterRows.lastOrNull().orEmpty().forEach { char ->
                KeyboardKey(
                    text = char,
                    modifier = Modifier.weight(1f),
                    alternateLetters = language.accents(char),
                    onSelectAlternate = onKeyTap,
                    tracksSwipe = !state.alphabetExtras,
                ) {
                    onVibrate()
                    onKeyTap(char)
                }
            }

            // Backspace Key
            Surface(
                modifier = Modifier
                    .weight(1.3f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onVibrate()
                        onBackspace()
                    },
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("⌫", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Bottom Control Row (Gboard Style)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // ?123 Mode Toggle
            Surface(
                modifier = Modifier
                    .weight(1.4f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onVibrate()
                        state.keyboardMode = KeyboardMode.Numbers
                    },
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("?123", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            Box(Modifier.weight(1f)) {
                Surface(
                    modifier = Modifier.fillMaxWidth()
                        .height(look.scaledKeyHeightDp().dp)
                        .clip(RoundedCornerShape(12.dp))
                        .combinedClickable(
                            onLongClickLabel = stringResource(I18nR.string.preference_language),
                            onLongClick = { languageMenuOpen = true },
                            onClick = { onVibrate(); onSwitchLanguage() },
                        ),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) { Text("🌐", fontSize = 16.sp) }
                }
                KeyboardLanguageMenu(languageMenuOpen, { languageMenuOpen = false }, onSelectLanguage, onPickSystemKeyboard)
            }

            if (showExtras) {
                KeyboardKey(
                    text = if (state.alphabetExtras) "ABC" else "…",
                    modifier = Modifier.weight(1f),
                ) { state.alphabetExtras = !state.alphabetExtras }
            }

            // Comma
            KeyboardKey(text = ",", modifier = Modifier.weight(1f)) {
                onVibrate()
                onKeyTap(",")
            }

            // Spacebar (Pill Shape with Language Label)
            Surface(
                modifier = Modifier
                    .weight(4.2f)
                    .height(look.scaledKeyHeightDp().dp)
                    .pointerInput(cursorStep) {
                        var remaining = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { remaining = 0f },
                            onHorizontalDrag = { change, distance ->
                                change.consume()
                                remaining += distance
                                val steps = (remaining / cursorStep).toInt()
                                if (steps != 0) {
                                    remaining -= steps * cursorStep
                                    moveCursor(steps.coerceIn(-16, 16))
                                }
                            },
                        )
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onVibrate()
                        onSpace()
                    },
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        language.label,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Period
            KeyboardKey(text = ".", modifier = Modifier.weight(1f)) {
                onVibrate()
                onKeyTap(".")
            }

            // Gboard Dynamic Enter Key
            GboardEnterKey(
                imeAction = state.imeAction,
                modifier = Modifier
                    .weight(1.8f)
                    .height(look.scaledKeyHeightDp().dp),
                onClick = {
                    onVibrate()
                    onEnter()
                }
            )
        }
    }
}

@Composable
private fun GboardEnterKey(
    imeAction: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() },
        color = MaterialTheme.colorScheme.primary,
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (imeAction) {
                EditorInfo.IME_ACTION_SEARCH ->
                    Icon(
                        painter = painterResource(BaseR.drawable.search_24px),
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT ->
                    Icon(
                        painter = painterResource(BaseR.drawable.arrow_forward_24px),
                        contentDescription = "Next",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                EditorInfo.IME_ACTION_DONE ->
                    Icon(
                        painter = painterResource(BaseR.drawable.check_24px),
                        contentDescription = "Done",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                else ->
                    Text(
                        "↵",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
            }
        }
    }
}

@Composable
fun KeyboardKey(
    text: String,
    subLabel: String? = null,
    modifier: Modifier = Modifier,
    alternateLetters: List<String> = emptyList(),
    onSelectAlternate: (String) -> Unit = {},
    tracksSwipe: Boolean = false,
    onClick: () -> Unit,
) {
    val state = TelosKeyboardState
    val look = TelosKeyboardAppearance
    val displayText = if (state.isShifted || state.isCapsLock) text.uppercase(state.currentLanguage.locale) else text
    var showAlternates by remember(text) { mutableStateOf(false) }

    val borderStroke = if (look.showKeyBorders) {
        BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
    } else null

    Surface(
        modifier = modifier
            .height(look.scaledKeyHeightDp().dp)
            .onGloballyPositioned { coords ->
                if (!tracksSwipe) return@onGloballyPositioned
                val box = coords.boundsInRoot()
                TelosKeyboardHits.remember(
                    text,
                    androidx.compose.ui.geometry.Rect(box.left, box.top, box.right, box.bottom),
                )
            }
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onLongClick = if (alternateLetters.isNotEmpty()) ({ showAlternates = true }) else null,
                onClick = {
                    state.activeKeyPreview = displayText
                    onClick()
                },
            ),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = borderStroke,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = displayText,
                fontSize = look.scaledFontSp().sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (showAlternates) {
                DropdownMenu(expanded = true, onDismissRequest = { showAlternates = false }, modifier = Modifier.heightIn(max = 200.dp)) {
                    alternateLetters.forEach { alternate ->
                        DropdownMenuItem(
                            text = {
                                Text(if (state.isShifted || state.isCapsLock) alternate.uppercase(state.currentLanguage.locale) else alternate)
                            },
                            onClick = { showAlternates = false; onSelectAlternate(alternate) },
                        )
                    }
                }
            }

            if (subLabel != null) {
                Text(
                    text = subLabel,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun KeyPreviewBubble(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            shadowElevation = 6.dp,
            modifier = Modifier.size(54.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = text,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }

    LaunchedEffect(text) {
        delay(180)
        TelosKeyboardState.activeKeyPreview = null
    }
}

@Composable
fun SymbolKeyboardGrid(
    isSymbols: Boolean,
    onKeyTap: (String) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    onSpace: () -> Unit,
    onVibrate: () -> Unit,
) {
    val state = TelosKeyboardState
    val look = TelosKeyboardAppearance

    val rows = if (!isSymbols) {
        listOf(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/"),
            listOf("=\\<", "*", "\"", "'", ":", ";", "!", "?", "€", "£"),
        )
    } else {
        listOf(
            listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"),
            listOf("£", "¥", "$", "¢", "^", "°", "=", "{", "}", "\\"),
            listOf("%", "©", "®", "™", "✓", "[", "]", "<", ">", "§"),
        )
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 3.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEach { sym ->
                    KeyboardKey(text = sym, modifier = Modifier.weight(1f)) {
                        onVibrate()
                        onKeyTap(sym)
                    }
                }
            }
        }

        // Bottom Row for Symbols Mode
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier
                    .weight(1.5f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onVibrate()
                        state.keyboardMode = KeyboardMode.Letters
                    },
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("ABC", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            Surface(
                modifier = Modifier
                    .weight(1.5f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onVibrate()
                        state.keyboardMode = if (isSymbols) KeyboardMode.Numbers else KeyboardMode.Symbols
                    },
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        if (isSymbols) "123" else "=\\<",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .weight(4f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onVibrate()
                        onSpace()
                    },
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) {
                Box(contentAlignment = Alignment.Center) { Text("Space", fontSize = 13.sp) }
            }

            Surface(
                modifier = Modifier
                    .weight(1.5f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        onVibrate()
                        onBackspace()
                    },
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Box(contentAlignment = Alignment.Center) { Text("⌫", fontSize = 18.sp) }
            }
        }
    }
}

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
            "✂️ Text Editing / Cursor D-Pad",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(onClick = { onAction("select_all") }, modifier = Modifier.weight(1f)) { Text("Select All", fontSize = 11.sp) }
            Button(onClick = { onAction("copy") }, modifier = Modifier.weight(1f)) { Text("Copy", fontSize = 11.sp) }
            Button(onClick = { onAction("cut") }, modifier = Modifier.weight(1f)) { Text("Cut", fontSize = 11.sp) }
            Button(onClick = { onAction("paste") }, modifier = Modifier.weight(1f)) { Text("Paste", fontSize = 11.sp) }
        }

        // 4-Way D-Pad
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(onClick = { onAction("up") }) {
                Icon(painterResource(BaseR.drawable.keyboard_arrow_up_24px), contentDescription = "Up")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onAction("left") }) {
                    Icon(painterResource(BaseR.drawable.arrow_back_24px), contentDescription = "Left")
                }
                IconButton(onClick = { onAction("right") }) {
                    Icon(painterResource(BaseR.drawable.arrow_forward_24px), contentDescription = "Right")
                }
            }
            IconButton(onClick = { onAction("down") }) {
                Icon(painterResource(BaseR.drawable.keyboard_arrow_down_24px), contentDescription = "Down")
            }
        }
    }
}

@Composable
fun NumpadGrid(
    onKeyTap: (String) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    onVibrate: () -> Unit
) {
    val look = TelosKeyboardAppearance
    val numpadRows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("-", "0", ".")
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        numpadRows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { digit: String ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(look.scaledKeyHeightDp().dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onVibrate()
                                onKeyTap(digit)
                            },
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(digit, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        onVibrate()
                        onBackspace()
                    },
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("⌫", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }

            Surface(
                modifier = Modifier
                    .weight(2f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        onVibrate()
                        onEnter()
                    },
                color = MaterialTheme.colorScheme.primary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("↵", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                }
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
            "📋 Telos Clipboard Manager",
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
                                    contentDescription = "Copied Image",
                                    modifier = Modifier
                                        .size(90.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Tap to paste image",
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
                "No recent items on clipboard",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
