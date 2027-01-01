@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.mm20.launcher2.ui.keyboard


import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR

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
        verticalArrangement = Arrangement.spacedBy(KeyboardChrome.verticalSpacing),
    ) {
        // Dedicated Number Row (if enabled)
        if (look.showNumberRow) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KeyboardChrome.horizontalSpacing)) {
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").forEach { num ->
                    KeyboardKey(text = num, modifier = Modifier.weight(1f)) {
                        onVibrate()
                        onKeyTap(num)
                    }
                }
            }
        }

        letterRows.dropLast(1).forEachIndexed { rowIndex, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KeyboardChrome.horizontalSpacing)) {
                val inset = KeyboardChrome.rowInset(letterRows.first().size, row.size)
                if (inset > 0f) Spacer(Modifier.weight(inset))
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
                if (inset > 0f) Spacer(Modifier.weight(inset))
            }
        }

        // Row 3 (Shift + Letters + Backspace)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(KeyboardChrome.horizontalSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val shiftLabel = stringResource(I18nR.string.kbui_key_shift)
            val shiftState = when {
                state.isCapsLock -> stringResource(I18nR.string.kbui_key_caps_lock_on)
                state.isShifted -> stringResource(I18nR.string.kbui_key_shift_on)
                else -> ""
            }
            // Shift Key
            Surface(
                modifier = Modifier
                    .weight(1.3f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(KeyboardChrome.keyShape)
                    .semantics(mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = shiftLabel
                        stateDescription = shiftState
                    }
                    .clickable {
                        onVibrate()
                        if (state.isShifted && !state.isCapsLock) {
                            state.isCapsLock = true
                        } else {
                            state.isShifted = !state.isShifted
                            state.isCapsLock = false
                        }
                    },
                color = if (state.isCapsLock || state.isShifted) MaterialTheme.colorScheme.primary else keyboardModifierColor(),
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
                    .clip(KeyboardChrome.keyShape)
                    .repeatBackspace(onVibrate, onBackspace),
                color = keyboardModifierColor(),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("⌫", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Bottom Control Row (Gboard Style)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(KeyboardChrome.horizontalSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier
                    .weight(1.4f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(KeyboardChrome.actionShape)
                    .keySemantics(stringResource(I18nR.string.kbui_key_numbers))
                    .clickable {
                        onVibrate()
                        state.keyboardMode = KeyboardMode.Numbers
                    },
                color = keyboardModifierColor(),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("?123", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            KeyboardKey(
                text = ",",
                subLabel = "☺",
                modifier = Modifier.weight(1f),
                onSecondaryAction = { state.keyboardMode = KeyboardMode.Emojis },
            ) {
                onVibrate()
                onKeyTap(",")
            }

            Box(Modifier.weight(1f)) {
                Surface(
                    modifier = Modifier.fillMaxWidth()
                        .height(look.scaledKeyHeightDp().dp)
                        .clip(KeyboardChrome.keyShape)
                        .combinedClickable(
                            onLongClickLabel = stringResource(I18nR.string.preference_language),
                            onLongClick = { languageMenuOpen = true },
                            onClick = { onVibrate(); onSwitchLanguage() },
                        ),
                    color = keyboardModifierColor(),
                ) {
                    Box(contentAlignment = Alignment.Center) { Icon(
                        painterResource(BaseR.drawable.language_24px),
                        stringResource(I18nR.string.preference_language),
                        modifier = Modifier.size(18.dp),
                    ) }
                }
                KeyboardLanguageMenu(languageMenuOpen, { languageMenuOpen = false }, onSelectLanguage, onPickSystemKeyboard, current = language)
            }

            if (showExtras) {
                KeyboardKey(
                    text = if (state.alphabetExtras) "ABC" else "…",
                    modifier = Modifier.weight(1f),
                    contentDescription = stringResource(
                        if (state.alphabetExtras) I18nR.string.kbui_key_letters
                        else I18nR.string.kbui_key_extra_letters
                    ),
                ) { state.alphabetExtras = !state.alphabetExtras }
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
                    .clip(KeyboardChrome.keyShape)
                    .keySemantics(stringResource(I18nR.string.kbui_key_space))
                    .clickable {
                        onVibrate()
                        onSpace()
                    },
                color = keyboardLetterColor(),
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
            KeyboardEnterKey(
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
private fun KeyboardEnterKey(
    imeAction: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(KeyboardChrome.actionShape)
            .keySemantics(stringResource(I18nR.string.kbui_key_enter))
            .clickable { onClick() },
        color = MaterialTheme.colorScheme.primary,
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (imeAction) {
                EditorInfo.IME_ACTION_SEARCH ->
                    Icon(
                        painter = painterResource(BaseR.drawable.search_24px),
                        contentDescription = stringResource(I18nR.string.hc_search),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT ->
                    Icon(
                        painter = painterResource(BaseR.drawable.arrow_forward_24px),
                        contentDescription = stringResource(I18nR.string.hc_next),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                EditorInfo.IME_ACTION_DONE ->
                    Icon(
                        painter = painterResource(BaseR.drawable.check_24px),
                        contentDescription = stringResource(I18nR.string.hc_done),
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
    onSecondaryAction: (() -> Unit)? = null,
    contentDescription: String? = null,
    onClick: () -> Unit,
) {
    val state = TelosKeyboardState
    val look = TelosKeyboardAppearance
    val displayText = keyboardLetterCase(text, state.isShifted || state.isCapsLock, state.currentLanguage.locale)
    var keyBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var showAlternates by remember(text) { mutableStateOf(false) }

    val borderStroke = if (look.showKeyBorders) {
        BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
    } else null

    Surface(
        modifier = modifier
            .height(look.scaledKeyHeightDp().dp)
            .onGloballyPositioned { coords ->
                val box = coords.boundsInRoot()
                keyBounds = box
                if (!tracksSwipe) return@onGloballyPositioned
                TelosKeyboardHits.remember(
                    text,
                    androidx.compose.ui.geometry.Rect(box.left, box.top, box.right, box.bottom),
                )
            }
            .clip(KeyboardChrome.keyShape)
            .keySemantics(contentDescription ?: displayText)
            .combinedClickable(
                onLongClickLabel = if (alternateLetters.isNotEmpty()) {
                    stringResource(I18nR.string.kbui_key_alternates)
                } else null,
                onLongClick = if (alternateLetters.isNotEmpty()) ({ showAlternates = true }) else onSecondaryAction,
                onClick = {
                    state.activeKeyPreview = keyPreviewFor(state.privateMode, displayText)
                    state.activeKeyBounds = keyBounds.takeUnless { state.privateMode }
                    state.activeKeyPreviewNonce++
                    onClick()
                },
            ),
        color = keyboardLetterColor(),
        border = borderStroke,
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = displayText,
                fontSize = look.scaledFontSp().sp,
                fontWeight = if (TelosKeyboardAppearance.theme == KeyboardTheme.Telos) FontWeight.Medium else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (showAlternates) {
                TelosDropdownMenu(expanded = true, onDismissRequest = { showAlternates = false }, modifier = Modifier.heightIn(max = 200.dp)) {
                    alternateLetters.forEach { alternate ->
                        DropdownMenuItem(
                            text = {
                                Text(keyboardLetterCase(alternate, state.isShifted || state.isCapsLock, state.currentLanguage.locale))
                            },
                            onClick = {
                                showAlternates = false
                                // Insert what the popup showed (shifted case included).
                                onSelectAlternate(
                                    keyboardLetterCase(alternate, state.isShifted || state.isCapsLock, state.currentLanguage.locale)
                                )
                            },
                        )
                    }
                }
            }

            if (subLabel != null) {
                Text(
                    text = subLabel,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun keyboardLetterColor(): Color {
    val colors = MaterialTheme.colorScheme
    return if (TelosKeyboardAppearance.theme != KeyboardTheme.Telos && colors.surface.luminance() > .5f) {
        colors.surfaceContainerLowest
    } else colors.surfaceContainerHighest
}

@Composable
private fun keyboardModifierColor(): Color {
    val colors = MaterialTheme.colorScheme
    return if (TelosKeyboardAppearance.theme == KeyboardTheme.Telos) colors.surfaceContainer else colors.secondaryContainer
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
        verticalArrangement = Arrangement.spacedBy(KeyboardChrome.verticalSpacing),
    ) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KeyboardChrome.horizontalSpacing)) {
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
            horizontalArrangement = Arrangement.spacedBy(KeyboardChrome.horizontalSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier
                    .weight(1.5f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(KeyboardChrome.actionShape)
                    .keySemantics(stringResource(I18nR.string.kbui_key_letters))
                    .clickable {
                        onVibrate()
                        state.keyboardMode = KeyboardMode.Letters
                    },
                color = keyboardModifierColor(),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("ABC", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            Surface(
                modifier = Modifier
                    .weight(1.5f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(KeyboardChrome.actionShape)
                    .keySemantics(
                        stringResource(
                            if (isSymbols) I18nR.string.kbui_key_numbers
                            else I18nR.string.kbui_key_more_symbols
                        )
                    )
                    .clickable {
                        onVibrate()
                        state.keyboardMode = if (isSymbols) KeyboardMode.Numbers else KeyboardMode.Symbols
                    },
                color = keyboardModifierColor(),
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
                    .clip(KeyboardChrome.keyShape)
                    .keySemantics(stringResource(I18nR.string.kbui_key_space))
                    .clickable {
                        onVibrate()
                        onSpace()
                    },
                color = keyboardLetterColor(),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(stringResource(I18nR.string.kbui_key_space), fontSize = 13.sp)
                }
            }

            Surface(
                modifier = Modifier
                    .weight(1.5f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(KeyboardChrome.actionShape)
                    .repeatBackspace(onVibrate, onBackspace),
                color = keyboardModifierColor(),
            ) {
                Box(contentAlignment = Alignment.Center) { Text("⌫", fontSize = 18.sp) }
            }
        }
    }
}

@Composable
/** Merged button semantics with a spoken label for glyph-only keys (⌫, ⇧, ↵, ?123…). */
private fun Modifier.keySemantics(label: String): Modifier =
    semantics(mergeDescendants = true) {
        role = Role.Button
        contentDescription = label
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
                            .clip(KeyboardChrome.keyShape)
                            .clickable {
                                onVibrate()
                                onKeyTap(digit)
                            },
                        color = keyboardLetterColor(),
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
                    .clip(KeyboardChrome.keyShape)
                    .repeatBackspace(onVibrate, onBackspace),
                color = keyboardModifierColor(),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("⌫", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
            }

            Surface(
                modifier = Modifier
                    .weight(2f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(KeyboardChrome.keyShape)
                    .keySemantics(stringResource(I18nR.string.kbui_key_enter))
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

internal fun keyboardLetterCase(text: String, shifted: Boolean, locale: java.util.Locale): String =
    if (shifted) text.uppercase(locale) else text

@Composable
private fun Modifier.repeatBackspace(vibrate: () -> Unit, backspace: () -> Unit): Modifier {
    val state = TelosKeyboardState
    val generation = state.editorGeneration
    val privateMode = state.privateMode
    val latestAction by rememberUpdatedState {
        vibrate()
        backspace()
    }
    val action: () -> Unit = {
        if (state.editorGeneration == generation && state.privateMode == privateMode) {
            latestAction()
        }
    }
    val label = stringResource(I18nR.string.kbui_key_backspace)
    return keySemantics(label).semantics {
        onClick { action(); true }
    }.pointerInput(generation, privateMode) {
        coroutineScope {
            awaitEachGesture {
                awaitFirstDown().consume()
                var repeated = false
                val repeat = launch {
                    delay(380)
                    var interval = 105L
                    while (
                        state.editorGeneration == generation && state.privateMode == privateMode
                    ) {
                        repeated = true
                        action()
                        delay(interval)
                        interval = (interval - 9).coerceAtLeast(35)
                    }
                }
                try {
                    val release = waitForUpOrCancellation()
                    if (release != null) {
                        release.consume()
                        if (!repeated) action()
                    }
                } finally {
                    repeat.cancel()
                }
            }
        }
    }
}
