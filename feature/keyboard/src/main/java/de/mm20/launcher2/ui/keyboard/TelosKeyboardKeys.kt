@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.mm20.launcher2.ui.keyboard

import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import de.mm20.launcher2.base.R as BaseR
import de.mm20.launcher2.i18n.R as I18nR
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gboard-parity key layer (batch B).
 *
 * Behaviour notes vs. the previous implementation:
 *  - Key preview is shown on press-down (not after the tap commits) and the
 *    pressed key itself highlights, like Gboard.
 *  - Long-press alternates are a horizontal strip above the key with
 *    slide-to-select and release-to-commit (was a vertical dropdown menu).
 *    The base character is the default selection, so releasing without
 *    sliding inserts the base character.
 *  - The symbols "=\\<" key switches pages instead of inserting the literal
 *    three characters; backspace moved into the third symbol row and the
 *    bottom symbol row gained comma / period / enter, matching Gboard.
 *  - Digits and symbols have long-press alternates; the top letter row's
 *    digit hint is reachable by long-press when hints are shown.
 *  - Shift: double-tap (or long-press) for caps lock, single tap toggles.
 *  - Spacebar drag moves the cursor with a haptic tick per step, a visual
 *    affordance while dragging, and no space inserted after a drag.
 *  - Backspace: swipe left deletes by word when [onDeleteWord] is wired
 *    (see wiring note in the batch report); without it, swipe deletes
 *    characters proportional to the swipe distance. Hold-to-repeat kept.
 *  - Key borders (when enabled in appearance) now apply to modifier,
 *    space and numpad keys too, not only letter keys.
 */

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
    onDeleteWord: (() -> Unit)? = null,
) {
    val state = TelosKeyboardState
    val look = TelosKeyboardAppearance

    val language = state.currentLanguage
    val letterRows = if (state.alphabetExtras) language.extraPage else language.rows
    val activeLetters = remember(language) { language.rows.flatten().toSet() }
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
                    // Sliding in the long-press alternates strip also looks
                    // like a glide; never turn it into a glide-typed word.
                    val alternatesGesture =
                        System.currentTimeMillis() - lastAlternatesGestureAt < 600L
                    if (dragging && completed && !alternatesGesture) {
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
        // Dedicated number row (if enabled). Long-press gives the
        // superscript / fraction alternates Gboard offers on digits.
        if (look.showNumberRow) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KeyboardChrome.horizontalSpacing)) {
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").forEach { num ->
                    KeyboardKey(
                        text = num,
                        modifier = Modifier.weight(1f),
                        alternateLetters = digitAlternates(num),
                        onSelectAlternate = { onVibrate(); onKeyTap(it) },
                        onLongPressFeedback = onVibrate,
                    ) {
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
                    // Gboard: long-pressing a top-row key inserts its hinted
                    // digit. Accents come first, the digit last.
                    val alternates = language.accents(char) + listOfNotNull(hint)
                    KeyboardKey(
                        text = char,
                        subLabel = hint,
                        modifier = Modifier.weight(1f),
                        alternateLetters = alternates.distinct(),
                        onSelectAlternate = { onVibrate(); onKeyTap(it) },
                        tracksSwipe = !state.alphabetExtras,
                        onLongPressFeedback = onVibrate,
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
            ShiftKey(modifier = Modifier.weight(1.3f), onVibrate = onVibrate)

            letterRows.lastOrNull().orEmpty().forEach { char ->
                KeyboardKey(
                    text = char,
                    modifier = Modifier.weight(1f),
                    alternateLetters = language.accents(char),
                    onSelectAlternate = { onVibrate(); onKeyTap(it) },
                    tracksSwipe = !state.alphabetExtras,
                    onLongPressFeedback = onVibrate,
                ) {
                    onVibrate()
                    onKeyTap(char)
                }
            }

            BackspaceKey(
                modifier = Modifier.weight(1.3f),
                onVibrate = onVibrate,
                onBackspace = onBackspace,
                onDeleteWord = onDeleteWord,
            )
        }

        // Bottom control row (Gboard style)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(KeyboardChrome.horizontalSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val numbersSource = remember { MutableInteractionSource() }
            val numbersPressed by numbersSource.collectIsPressedAsState()
            Surface(
                modifier = Modifier
                    .weight(1.4f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(KeyboardChrome.actionShape)
                    .keySemantics(stringResource(I18nR.string.kbui_key_numbers))
                    .clickable(interactionSource = numbersSource, indication = null) {
                        onVibrate()
                        state.keyboardMode = KeyboardMode.Numbers
                    },
                color = if (numbersPressed) MaterialTheme.colorScheme.primaryContainer else keyboardModifierColor(),
                border = keyboardKeyBorder(),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("?123", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            KeyboardKey(
                text = ",",
                subLabel = "☺",
                modifier = Modifier.weight(1f),
                onSecondaryAction = { onVibrate(); state.keyboardMode = KeyboardMode.Emojis },
                onLongPressFeedback = onVibrate,
            ) {
                onVibrate()
                onKeyTap(",")
            }

            Box(Modifier.weight(1f)) {
                val languageSource = remember { MutableInteractionSource() }
                val languagePressed by languageSource.collectIsPressedAsState()
                Surface(
                    modifier = Modifier.fillMaxWidth()
                        .height(look.scaledKeyHeightDp().dp)
                        .clip(KeyboardChrome.keyShape)
                        .combinedClickable(
                            interactionSource = languageSource,
                            indication = null,
                            onLongClickLabel = stringResource(I18nR.string.preference_language),
                            onLongClick = { onVibrate(); languageMenuOpen = true },
                            onClick = { onVibrate(); onSwitchLanguage() },
                        ),
                    color = if (languagePressed) MaterialTheme.colorScheme.primaryContainer else keyboardModifierColor(),
                    border = keyboardKeyBorder(),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painterResource(BaseR.drawable.language_24px),
                            stringResource(I18nR.string.preference_language),
                            modifier = Modifier.size(18.dp),
                        )
                    }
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
                ) { onVibrate(); state.alphabetExtras = !state.alphabetExtras }
            }

            // Spacebar: tap = space, drag = move cursor (Gboard), long-press
            // opens the language picker like Gboard's spacebar.
            SpaceBarKey(
                label = language.label,
                modifier = Modifier.weight(4.2f),
                onSpace = onSpace,
                onVibrate = onVibrate,
                onMoveCursor = { steps -> moveCursor(steps) },
                onLongPress = { languageMenuOpen = true },
            )

            KeyboardKey(
                text = ".",
                modifier = Modifier.weight(1f),
                alternateLetters = listOf("…", "!", "?", ";", ":"),
                onSelectAlternate = { onVibrate(); onKeyTap(it) },
                onLongPressFeedback = onVibrate,
            ) {
                onVibrate()
                onKeyTap(".")
            }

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

/**
 * Shift with Gboard semantics: tap toggles one-shot shift, double-tap or
 * long-press engages caps lock, tapping while caps-locked releases it.
 * One-shot shift and caps lock are visually distinct (container colour +
 * ⇧ vs. filled primary + ⇪) and announced via stateDescription.
 */
@Composable
private fun ShiftKey(modifier: Modifier, onVibrate: () -> Unit) {
    val state = TelosKeyboardState
    val look = TelosKeyboardAppearance
    val shiftLabel = stringResource(I18nR.string.kbui_key_shift)
    val capsLabel = stringResource(I18nR.string.kbui_gboard_b_key_caps_lock)
    val shiftState = when {
        state.isCapsLock -> stringResource(I18nR.string.kbui_key_caps_lock_on)
        state.isShifted -> stringResource(I18nR.string.kbui_key_shift_on)
        else -> ""
    }
    var lastTapAt by remember { mutableLongStateOf(0L) }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()

    Surface(
        modifier = modifier
            .height(look.scaledKeyHeightDp().dp)
            .clip(KeyboardChrome.keyShape)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = shiftLabel
                stateDescription = shiftState
            }
            .combinedClickable(
                interactionSource = source,
                indication = null,
                onLongClickLabel = capsLabel,
                onLongClick = {
                    onVibrate()
                    state.isShifted = true
                    state.isCapsLock = true
                },
                onClick = {
                    onVibrate()
                    val now = System.currentTimeMillis()
                    when {
                        state.isCapsLock -> {
                            state.isCapsLock = false
                            state.isShifted = false
                        }
                        state.isShifted && now - lastTapAt < 350L -> state.isCapsLock = true
                        state.isShifted -> state.isShifted = false
                        else -> state.isShifted = true
                    }
                    lastTapAt = now
                },
            ),
        color = when {
            state.isCapsLock -> MaterialTheme.colorScheme.primary
            pressed || state.isShifted -> MaterialTheme.colorScheme.primaryContainer
            else -> keyboardModifierColor()
        },
        border = keyboardKeyBorder(),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (state.isCapsLock) "⇪" else "⇧",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (state.isCapsLock) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                if (state.isShifted && !state.isCapsLock) {
                    Box(
                        Modifier.size(width = 14.dp, height = 2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
    }
}

/**
 * Backspace: tap deletes one character, hold repeats with acceleration,
 * swipe left deletes by word ([onDeleteWord]) or, until that is wired in
 * the service, characters proportional to the swipe distance. A swipe or
 * repeat never also fires the single tap delete on release.
 */
@Composable
private fun BackspaceKey(
    modifier: Modifier,
    onVibrate: () -> Unit,
    onBackspace: () -> Unit,
    onDeleteWord: (() -> Unit)?,
    fontSizeSp: Float = 18f,
) {
    val state = TelosKeyboardState
    val look = TelosKeyboardAppearance
    val generation = state.editorGeneration
    val privateMode = state.privateMode
    val latestBackspace by rememberUpdatedState(onBackspace)
    val latestDeleteWord by rememberUpdatedState(onDeleteWord)
    val latestVibrate by rememberUpdatedState(onVibrate)
    var pressed by remember { mutableStateOf(false) }
    var swiping by remember { mutableStateOf(false) }
    val label = stringResource(I18nR.string.kbui_key_backspace)
    val deleteWordLabel = stringResource(I18nR.string.kbui_gboard_b_key_delete_word)

    fun guarded(action: () -> Unit) {
        if (state.editorGeneration == generation && state.privateMode == privateMode) action()
    }

    Surface(
        modifier = modifier
            .height(look.scaledKeyHeightDp().dp)
            .clip(KeyboardChrome.keyShape)
            .keySemantics(label)
            .semantics {
                onClick { guarded { latestVibrate(); latestBackspace() }; true }
                if (onDeleteWord != null) {
                    customActions = listOf(
                        CustomAccessibilityAction(deleteWordLabel) {
                            guarded { latestVibrate(); latestDeleteWord?.invoke() }
                            true
                        }
                    )
                }
            }
            .pointerInput(generation, privateMode, onDeleteWord != null) {
                coroutineScope {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        pressed = true
                        swiping = false
                        var repeated = false
                        var wordSteps = 0
                        val swipeThresholdPx = 40.dp.toPx()
                        val stepPx = if (latestDeleteWord != null) 52.dp.toPx() else 14.dp.toPx()
                        val repeat = launch {
                            delay(380)
                            var interval = 105L
                            while (state.editorGeneration == generation && state.privateMode == privateMode) {
                                if (!swiping) {
                                    repeated = true
                                    guarded { latestVibrate(); latestBackspace() }
                                }
                                delay(interval)
                                interval = (interval - 9).coerceAtLeast(35)
                            }
                        }
                        try {
                            var up = false
                            while (!up) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                // Android cancellation and competing pointer handlers mark changes
                                // consumed. Check before consuming this event ourselves.
                                if (change.isConsumed) break
                                val dx = change.position.x - down.position.x
                                if (dx < -swipeThresholdPx) {
                                    if (!swiping) {
                                        swiping = true
                                        guarded { latestVibrate() }
                                    }
                                    val steps = ((-dx - swipeThresholdPx) / stepPx).toInt() + 1
                                    while (wordSteps < steps) {
                                        wordSteps++
                                        guarded {
                                            latestVibrate()
                                            val deleteWord = latestDeleteWord
                                            if (deleteWord != null) deleteWord() else latestBackspace()
                                        }
                                    }
                                }
                                if (change.changedToUpIgnoreConsumed()) {
                                    change.consume()
                                    up = true
                                    if (!repeated && !swiping) {
                                        guarded { latestVibrate(); latestBackspace() }
                                    }
                                } else if (swiping) {
                                    change.consume()
                                }
                            }
                        } finally {
                            repeat.cancel()
                            pressed = false
                            swiping = false
                        }
                    }
                }
            },
        color = if (pressed) MaterialTheme.colorScheme.primaryContainer else keyboardModifierColor(),
        border = keyboardKeyBorder(),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                if (swiping) "‹⌫" else "⌫",
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * Spacebar with Gboard cursor control: horizontal drag moves the cursor
 * one step per 12dp with a haptic tick, shows ◀ ▶ while dragging, and
 * suppresses the space that a plain tap would insert. Long-press opens
 * the language picker when [onLongPress] is provided.
 */
@Composable
private fun SpaceBarKey(
    label: String,
    modifier: Modifier,
    onSpace: () -> Unit,
    onVibrate: () -> Unit,
    onMoveCursor: ((Int) -> Unit)?,
    onLongPress: (() -> Unit)? = null,
) {
    val look = TelosKeyboardAppearance
    val cursorStep = with(LocalDensity.current) { 12.dp.toPx() }
    val moveCursor by rememberUpdatedState(onMoveCursor)
    val vibrate by rememberUpdatedState(onVibrate)
    var dragging by remember { mutableStateOf(false) }
    var lastDragEndAt by remember { mutableLongStateOf(0L) }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val spaceLabel = stringResource(I18nR.string.kbui_key_space)
    val moveLeftLabel = stringResource(I18nR.string.kbui_panel_move_left)
    val moveRightLabel = stringResource(I18nR.string.kbui_panel_move_right)

    Surface(
        modifier = modifier
            .height(look.scaledKeyHeightDp().dp)
            .pointerInput(cursorStep, onMoveCursor != null) {
                if (moveCursor == null) return@pointerInput
                var remaining = 0f
                detectHorizontalDragGestures(
                    onDragStart = { remaining = 0f; dragging = true },
                    onDragEnd = { dragging = false; lastDragEndAt = System.currentTimeMillis() },
                    onDragCancel = { dragging = false; lastDragEndAt = System.currentTimeMillis() },
                    onHorizontalDrag = { change, distance ->
                        change.consume()
                        remaining += distance
                        val steps = (remaining / cursorStep).toInt()
                        if (steps != 0) {
                            remaining -= steps * cursorStep
                            vibrate()
                            moveCursor?.invoke(steps.coerceIn(-16, 16))
                        }
                    },
                )
            }
            .clip(KeyboardChrome.keyShape)
            .keySemantics(spaceLabel)
            .semantics {
                if (onMoveCursor != null) {
                    customActions = listOf(
                        CustomAccessibilityAction(moveLeftLabel) { moveCursor?.invoke(-1); true },
                        CustomAccessibilityAction(moveRightLabel) { moveCursor?.invoke(1); true },
                    )
                }
            }
            .combinedClickable(
                interactionSource = source,
                indication = null,
                onLongClickLabel = if (onLongPress != null) {
                    stringResource(I18nR.string.preference_language)
                } else null,
                onLongClick = onLongPress?.let { action -> { onVibrate(); action() } },
                onClick = {
                    // A cursor drag must not also insert a space on release.
                    if (System.currentTimeMillis() - lastDragEndAt > 250L) {
                        onVibrate()
                        onSpace()
                    }
                },
            ),
        color = if (pressed || dragging) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            keyboardLetterColor()
        },
        border = keyboardKeyBorder(),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                if (dragging) "◀  $label  ▶" else label,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Surface(
        modifier = modifier
            .clip(KeyboardChrome.actionShape)
            .keySemantics(stringResource(I18nR.string.kbui_key_enter))
            .clickable(interactionSource = source, indication = null) { onClick() },
        color = if (pressed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.primary,
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (imeAction) {
                EditorInfo.IME_ACTION_SEARCH ->
                    Icon(
                        painter = painterResource(BaseR.drawable.search_24px),
                        contentDescription = stringResource(I18nR.string.hc_search),
                        tint = if (pressed) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        },
                        modifier = Modifier.size(20.dp)
                    )
                EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT ->
                    Icon(
                        painter = painterResource(BaseR.drawable.arrow_forward_24px),
                        contentDescription = stringResource(I18nR.string.hc_next),
                        tint = if (pressed) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        },
                        modifier = Modifier.size(20.dp)
                    )
                EditorInfo.IME_ACTION_DONE ->
                    Icon(
                        painter = painterResource(BaseR.drawable.check_24px),
                        contentDescription = stringResource(I18nR.string.hc_done),
                        tint = if (pressed) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        },
                        modifier = Modifier.size(20.dp)
                    )
                else ->
                    Text(
                        "↵",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (pressed) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        },
                    )
            }
        }
    }
}

/**
 * A single character key.
 *
 * Press-down shows the floating preview (via [TelosKeyboardState]) and
 * highlights the key; release inside the key commits. Long-press with
 * [alternateLetters] opens the Gboard-style horizontal strip above the
 * key: slide to choose, release to commit, slide far up/down or cancel
 * to abort. Long-press without alternates fires [onSecondaryAction]
 * (e.g. comma → emoji). Moving beyond touch slop before the long-press
 * timeout hands the gesture to glide typing and commits nothing.
 *
 * Accessibility: the key is one button; every alternate is also exposed
 * as a custom accessibility action, and the secondary action as the
 * long-click action, so TalkBack users do not need the slide gesture.
 */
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
    fontSizeSp: Float? = null,
    onLongPressFeedback: () -> Unit = {},
    onClick: () -> Unit,
) {
    val state = TelosKeyboardState
    val look = TelosKeyboardAppearance
    val shifted = state.isShifted || state.isCapsLock
    val displayText = keyboardLetterCase(text, shifted, state.currentLanguage.locale)
    var keyBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var pressed by remember { mutableStateOf(false) }
    var alternatesOpen by remember(text) { mutableStateOf(false) }
    var selectedAlternate by remember(text) { mutableIntStateOf(0) }

    val latestClick by rememberUpdatedState(onClick)
    val latestSelect by rememberUpdatedState(onSelectAlternate)
    val latestSecondary by rememberUpdatedState(onSecondaryAction)
    val latestFeedback by rememberUpdatedState(onLongPressFeedback)
    val latestDisplay by rememberUpdatedState(displayText)
    val viewConfiguration = LocalViewConfiguration.current
    val alternatesLabel = stringResource(I18nR.string.kbui_key_alternates)
    val emojiLabel = stringResource(I18nR.string.kbui_gboard_b_key_emoji)

    // Base character first: it is the default selection in the strip.
    val stripItems = remember(text, alternateLetters) {
        (listOf(text) + alternateLetters).distinct()
    }

    fun showPreview() {
        val shown = latestDisplay
        if (shown.length == 1) {
            state.activeKeyPreview = keyPreviewFor(state.privateMode, shown)
            state.activeKeyBounds = keyBounds.takeUnless { state.privateMode }
            state.activeKeyPreviewNonce++
        }
    }

    fun clearPreview() {
        if (state.activeKeyPreview == latestDisplay) state.activeKeyPreview = null
    }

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
            .graphicsLayer {
                val scale = if (pressed) 0.96f else 1f
                scaleX = scale
                scaleY = scale
            }
            .clip(KeyboardChrome.keyShape)
            .keySemantics(contentDescription ?: displayText)
            .semantics {
                onClick { latestClick(); true }
                if (alternateLetters.isNotEmpty()) {
                    customActions = alternateLetters.map { alternate ->
                        val cased = keyboardLetterCase(
                            alternate, shifted, state.currentLanguage.locale
                        )
                        CustomAccessibilityAction("$alternatesLabel: $cased") {
                            latestSelect(cased)
                            true
                        }
                    }
                }
                if (onSecondaryAction != null) {
                    onLongClick(emojiLabel) { latestSecondary?.invoke(); true }
                }
            }
            .pointerInput(text, alternateLetters, onSecondaryAction != null) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    showPreview()
                    try {
                        val longPressMillis = viewConfiguration.longPressTimeoutMillis
                        // One timeout around the whole wait: a stream of move
                        // events must not keep pushing the long-press back.
                        // Returns (upChange, movedBeyondSlop); null = long-press.
                        val outcome = withTimeoutOrNull(longPressMillis) {
                            var result: Pair<
                                androidx.compose.ui.input.pointer.PointerInputChange?,
                                Boolean,
                                >? = null
                            while (result == null) {
                                val event = awaitPointerEvent()
                                val change = event.changes
                                    .firstOrNull { it.id == down.id }
                                result = when {
                                    change == null || change.isConsumed -> null to true
                                    change.changedToUpIgnoreConsumed() -> change to false
                                    (change.position - down.position).getDistance() >
                                        viewConfiguration.touchSlop -> null to true
                                    else -> null
                                }
                            }
                            result
                        }
                        val upChange = outcome?.first
                        val movedBeyondSlop = outcome?.second == true
                        val longPressed = outcome == null

                        when {
                            upChange != null -> {
                                val up = upChange
                                if (!up.isConsumed &&
                                    up.position.x in 0f..size.width.toFloat() &&
                                    up.position.y in 0f..size.height.toFloat()
                                ) {
                                    up.consume()
                                    showPreview() // restart the preview tail timer
                                    latestClick()
                                } else {
                                    clearPreview()
                                }
                            }
                            movedBeyondSlop -> {
                                // Glide typing (parent) owns this gesture now;
                                // do not consume the up or its drag() aborts.
                                clearPreview()
                                waitForUpOrCancellationCompat(down.id, consumeUp = false)
                            }
                            longPressed && alternateLetters.isNotEmpty() -> {
                                clearPreview()
                                selectedAlternate = 0
                                alternatesOpen = true
                                lastAlternatesGestureAt = System.currentTimeMillis()
                                latestFeedback()
                                val chipWidthPx = 48.dp.toPx()
                                var committed: String? = null
                                var done = false
                                while (!done) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes
                                        .firstOrNull { it.id == down.id } ?: break
                                    if (change.isConsumed) break
                                    val dx = change.position.x - down.position.x
                                    val dy = change.position.y - down.position.y
                                    val index = (dx / chipWidthPx).roundToInt()
                                        .coerceIn(0, stripItems.lastIndex)
                                    if (index != selectedAlternate) {
                                        selectedAlternate = index
                                        latestFeedback()
                                    }
                                    if (change.changedToUpIgnoreConsumed()) {
                                        change.consume()
                                        // Sliding well above/below the strip aborts,
                                        // like Gboard.
                                        if (dy > -140.dp.toPx() &&
                                            dy < 90.dp.toPx()
                                        ) {
                                            committed = stripItems[selectedAlternate]
                                        }
                                        done = true
                                    } else {
                                        change.consume()
                                    }
                                }
                                alternatesOpen = false
                                lastAlternatesGestureAt = System.currentTimeMillis()
                                committed?.let { chosen ->
                                    latestSelect(
                                        keyboardLetterCase(
                                            chosen,
                                            TelosKeyboardState.isShifted ||
                                                TelosKeyboardState.isCapsLock,
                                            TelosKeyboardState.currentLanguage.locale,
                                        )
                                    )
                                }
                            }
                            longPressed && latestSecondary != null -> {
                                clearPreview()
                                latestFeedback()
                                latestSecondary?.invoke()
                                waitForUpOrCancellationCompat(down.id)
                            }
                            else -> {
                                // Held with nothing to show: still a tap on release.
                                val up = waitForUpOrCancellationCompat(down.id)
                                if (up != null) {
                                    showPreview()
                                    latestClick()
                                } else {
                                    clearPreview()
                                }
                            }
                        }
                    } finally {
                        pressed = false
                        alternatesOpen = false
                    }
                }
            },
        color = if (pressed) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            keyboardLetterColor()
        },
        border = keyboardKeyBorder(),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = displayText,
                fontSize = (fontSizeSp ?: look.scaledFontSp()).sp,
                fontWeight = if (TelosKeyboardAppearance.theme == KeyboardTheme.Telos) FontWeight.Medium else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
            )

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

            if (alternatesOpen) {
                AlternatesStrip(
                    items = stripItems.map {
                        keyboardLetterCase(it, shifted, state.currentLanguage.locale)
                    },
                    selectedIndex = selectedAlternate,
                    keyBounds = keyBounds,
                )
            }
        }
    }
}

/** Waits for the tracked pointer to lift; returns its up change, if any. */
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope
    .waitForUpOrCancellationCompat(
    pointerId: androidx.compose.ui.input.pointer.PointerId,
    consumeUp: Boolean = true,
): androidx.compose.ui.input.pointer.PointerInputChange? {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == pointerId } ?: return null
        if (change.isConsumed) return null
        if (change.changedToUpIgnoreConsumed()) {
            if (consumeUp) change.consume()
            return change
        }
    }
}

/** Last time a long-press alternates slide ran; glide typing ignores it. */
private var lastAlternatesGestureAt: Long = 0L

/**
 * The long-press alternates strip: a horizontal row of 48dp chips above
 * the key, clamped to the screen width, selected chip filled. Paint-only
 * for accessibility (the key's custom actions cover TalkBack).
 */
@Composable
private fun AlternatesStrip(
    items: List<String>,
    selectedIndex: Int,
    keyBounds: androidx.compose.ui.geometry.Rect?,
) {
    val density = LocalDensity.current
    val screenWidthPx = with(density) {
        LocalConfiguration.current.screenWidthDp.dp.toPx()
    }
    val chipPx = with(density) { 48.dp.toPx() }
    val stripWidthPx = chipPx * items.size
    // Popup TopCenter centres the strip on the key; shift it back on-screen
    // for keys near either edge.
    val shiftPx = if (keyBounds != null) {
        val desiredLeft = keyBounds.center.x - stripWidthPx / 2f
        val clampedLeft = desiredLeft.coerceIn(
            4f,
            (screenWidthPx - stripWidthPx - 4f).coerceAtLeast(4f),
        )
        clampedLeft - desiredLeft
    } else {
        0f
    }
    val yOffsetPx = with(density) { -(62.dp.toPx()) }

    Popup(
        alignment = Alignment.TopCenter,
        offset = IntOffset(shiftPx.roundToInt(), yOffsetPx.roundToInt()),
        properties = PopupProperties(focusable = false),
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shadowElevation = 6.dp,
            modifier = Modifier.clearAndSetSemantics {},
        ) {
            Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                items.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    Box(
                        modifier = Modifier
                            .size(width = 46.dp, height = 54.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    Color.Transparent
                                }
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            item,
                            fontSize = 22.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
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

/** Key outline when the user enabled key borders; shared by every key type. */
@Composable
private fun keyboardKeyBorder(): BorderStroke? =
    if (TelosKeyboardAppearance.showKeyBorders) {
        BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
    } else {
        null
    }

/** Long-press alternates for digits (superscripts and common fractions). */
internal fun digitAlternates(digit: String): List<String> = when (digit) {
    "1" -> listOf("¹", "½", "⅓", "¼")
    "2" -> listOf("²", "⅔")
    "3" -> listOf("³", "¾")
    "4" -> listOf("⁴")
    "5" -> listOf("⁵")
    "6" -> listOf("⁶")
    "7" -> listOf("⁷")
    "8" -> listOf("⁸")
    "9" -> listOf("⁹")
    "0" -> listOf("⁰", "°", "∅")
    else -> emptyList()
}

/** Long-press alternates for symbols, following Gboard's groupings. */
internal fun symbolAlternates(symbol: String): List<String> = when (symbol) {
    "$" -> listOf("€", "£", "¥", "¢", "₹")
    "€" -> listOf("£", "¥", "$", "¢")
    "£" -> listOf("€", "¥", "$")
    "-" -> listOf("–", "—", "•", "_")
    "_" -> listOf("–", "—")
    "/" -> listOf("\\", "÷")
    "\\" -> listOf("/", "|")
    "'" -> listOf("’", "‘", "‚", "`")
    "\"" -> listOf("”", "“", "„", "«", "»")
    "." -> listOf("…", "!", "?")
    "," -> listOf(";", ":")
    "!" -> listOf("¡")
    "?" -> listOf("¿")
    "(" -> listOf("[", "{", "<")
    ")" -> listOf("]", "}", ">")
    "[" -> listOf("(", "{")
    "]" -> listOf(")", "}")
    "{" -> listOf("(", "[")
    "}" -> listOf(")", "]")
    "<" -> listOf("≤", "«", "‹")
    ">" -> listOf("≥", "»", "›")
    "=" -> listOf("≠", "≈", "≤", "≥")
    "*" -> listOf("†", "‡", "★")
    "%" -> listOf("‰", "§")
    "&" -> listOf("§", "¶")
    "#" -> listOf("№", "♯")
    "+" -> listOf("±", "†")
    "@" -> listOf("©", "®")
    "~" -> listOf("≈", "∼")
    "^" -> listOf("°", "ˆ")
    "|" -> listOf("¦", "‖")
    "•" -> listOf("·", "●", "○")
    "×" -> listOf("÷", "✕")
    "÷" -> listOf("×", "/")
    "°" -> listOf("℃", "℉")
    "©" -> listOf("®", "™")
    "®" -> listOf("©", "™")
    "™" -> listOf("©", "®")
    "✓" -> listOf("✔", "✗", "✘")
    ":" -> listOf(";", "·")
    ";" -> listOf(":", "·")
    else -> digitAlternates(symbol)
}

/**
 * Numbers / symbols pages in Gboard's arrangement: three symbol rows with
 * backspace in the third row next to the page toggle ("=\\<" / "123"),
 * and a bottom row of ABC, comma, space, period, enter. The page toggle
 * switches pages; it never inserts text.
 */
@Composable
fun SymbolKeyboardGrid(
    isSymbols: Boolean,
    onKeyTap: (String) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit,
    onSpace: () -> Unit,
    onVibrate: () -> Unit,
    onMoveCursor: ((Int) -> Unit)? = null,
    onDeleteWord: (() -> Unit)? = null,
) {
    val state = TelosKeyboardState
    val look = TelosKeyboardAppearance

    val rows = if (!isSymbols) {
        listOf(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/"),
            listOf("*", "\"", "'", ":", ";", "!", "?"),
        )
    } else {
        listOf(
            listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"),
            listOf("£", "¥", "€", "¢", "^", "°", "=", "{", "}", "\\"),
            listOf("%", "©", "®", "™", "✓", "[", "]", "<", ">"),
        )
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 3.dp),
        verticalArrangement = Arrangement.spacedBy(KeyboardChrome.verticalSpacing),
    ) {
        rows.forEachIndexed { rowIndex, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KeyboardChrome.horizontalSpacing)) {
                if (rowIndex == rows.lastIndex) {
                    // Page toggle: "=\\<" to the second page, "123" back.
                    val toggleSource = remember { MutableInteractionSource() }
                    val togglePressed by toggleSource.collectIsPressedAsState()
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
                            .clickable(interactionSource = toggleSource, indication = null) {
                                onVibrate()
                                state.keyboardMode =
                                    if (isSymbols) KeyboardMode.Numbers else KeyboardMode.Symbols
                            },
                        color = if (togglePressed) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            keyboardModifierColor()
                        },
                        border = keyboardKeyBorder(),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                if (isSymbols) "123" else "=\\<",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                row.forEach { sym ->
                    KeyboardKey(
                        text = sym,
                        modifier = Modifier.weight(1f),
                        alternateLetters = symbolAlternates(sym),
                        onSelectAlternate = { onVibrate(); onKeyTap(it) },
                        onLongPressFeedback = onVibrate,
                    ) {
                        onVibrate()
                        onKeyTap(sym)
                    }
                }
                if (rowIndex == rows.lastIndex) {
                    BackspaceKey(
                        modifier = Modifier.weight(1.5f),
                        onVibrate = onVibrate,
                        onBackspace = onBackspace,
                        onDeleteWord = onDeleteWord,
                    )
                }
            }
        }

        // Bottom row: ABC, comma, space, period, enter (Gboard).
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(KeyboardChrome.horizontalSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val abcSource = remember { MutableInteractionSource() }
            val abcPressed by abcSource.collectIsPressedAsState()
            Surface(
                modifier = Modifier
                    .weight(1.5f)
                    .height(look.scaledKeyHeightDp().dp)
                    .clip(KeyboardChrome.actionShape)
                    .keySemantics(stringResource(I18nR.string.kbui_key_letters))
                    .clickable(interactionSource = abcSource, indication = null) {
                        onVibrate()
                        state.keyboardMode = KeyboardMode.Letters
                    },
                color = if (abcPressed) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    keyboardModifierColor()
                },
                border = keyboardKeyBorder(),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("ABC", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            KeyboardKey(
                text = ",",
                subLabel = "☺",
                modifier = Modifier.weight(1f),
                onSecondaryAction = { onVibrate(); state.keyboardMode = KeyboardMode.Emojis },
                onLongPressFeedback = onVibrate,
            ) {
                onVibrate()
                onKeyTap(",")
            }

            SpaceBarKey(
                label = stringResource(I18nR.string.kbui_key_space),
                modifier = Modifier.weight(3.4f),
                onSpace = onSpace,
                onVibrate = onVibrate,
                onMoveCursor = onMoveCursor,
            )

            KeyboardKey(
                text = ".",
                modifier = Modifier.weight(1f),
                alternateLetters = listOf("…", "!", "?", ";", ":"),
                onSelectAlternate = { onVibrate(); onKeyTap(it) },
                onLongPressFeedback = onVibrate,
            ) {
                onVibrate()
                onKeyTap(".")
            }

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
    onVibrate: () -> Unit,
    onDeleteWord: (() -> Unit)? = null,
) {
    val look = TelosKeyboardAppearance
    val numpadRows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("-", "0", ".")
    )
    // Phone-pad style long-press alternates.
    val numpadAlternates = mapOf(
        "0" to listOf("+"),
        "1" to listOf("."),
        "2" to listOf(","),
        "3" to listOf("-"),
        "4" to listOf("("),
        "5" to listOf(")"),
        "6" to listOf("/"),
        "7" to listOf("*"),
        "8" to listOf("#"),
        "9" to listOf("%"),
        "-" to listOf("+", "–"),
        "." to listOf(","),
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
                    KeyboardKey(
                        text = digit,
                        modifier = Modifier.weight(1f),
                        alternateLetters = numpadAlternates[digit].orEmpty(),
                        onSelectAlternate = { onVibrate(); onKeyTap(it) },
                        fontSizeSp = 22f,
                        onLongPressFeedback = onVibrate,
                    ) {
                        onVibrate()
                        onKeyTap(digit)
                    }
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BackspaceKey(
                modifier = Modifier.weight(1f),
                onVibrate = onVibrate,
                onBackspace = onBackspace,
                onDeleteWord = onDeleteWord,
                fontSizeSp = 22f,
            )

            KeyboardEnterKey(
                imeAction = TelosKeyboardState.imeAction,
                modifier = Modifier
                    .weight(2f)
                    .height(look.scaledKeyHeightDp().dp),
                onClick = {
                    onVibrate()
                    onEnter()
                }
            )
        }
    }
}

internal fun keyboardLetterCase(text: String, shifted: Boolean, locale: java.util.Locale): String =
    if (shifted) text.uppercase(locale) else text
