@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.mm20.launcher2.ui.keyboard


import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    onDeleteClipboardItem: ((ClipboardItem) -> Unit)? = null,
    onToggleClipboardPin: ((ClipboardItem) -> Unit)? = null,
    hasEditor: Boolean = true,
    hasSelection: Boolean = true,
    // Wiring (service): route to keyboard settings; null hides the toolbar
    // settings shortcut instead of showing a dead button.
    onOpenKeyboardSettings: (() -> Unit)? = null,
    // Wiring (service/dictionary): long-press a suggestion to forget it;
    // null disables the long press until a forget-word API exists.
    onRemoveSuggestion: ((String) -> Unit)? = null,
    onDeleteWord: (() -> Unit)? = null,
    floating: Boolean = false,
    onFloatingChange: ((Boolean) -> Unit)? = null,
    onFloatingBounds: ((Rect) -> Unit)? = null,
    onTopStripLayout: ((KeyboardTopStripLayout) -> Unit)? = null,
    onTopStripAccessibilityChanged: (() -> Unit)? = null,
) = KeyboardVisualTheme {
    val state = TelosKeyboardState
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLow

    val keyboardContent: @Composable () -> Unit = { OneHandedContainer(
        oneHandedSide = if (floating) OneHandedSide.Off else state.oneHandedSide,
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
            // Observe the current input even when the strip is showing tools.
            // A fresh word must invalidate the parent strip, not merely a
            // candidate child which does not yet exist.
            val typedWord = TelosKeyboardBuffer.currentWordBuffer
            val suggestions = if (state.keyboardMode == KeyboardMode.Letters && TelosKeyboardAppearance.suggestionsVisible(state.privateMode)) {
                TelosKeyboardBuffer.activeSuggestions.toList()
            } else emptyList()
            // Gboard strip behaviour: with no suggestions the strip is the
            // toolbar (emoji/clipboard/voice shortcuts); with suggestions the
            // apps button pins the toolbar over them until tapped back. The
            // pin survives suggestion changes instead of resetting whenever
            // the list empties or refills, and the strip is never blank.
            var toolsPinned by remember(state.editorGeneration) { mutableStateOf(false) }
            val showTools = suggestions.isEmpty() || toolsPinned
            val stripContent = when {
                state.isListeningVoice -> "voice"
                showTools -> "tools"
                else -> "candidates"
            }
            // The accessibility tree must be invalidated when the real strip
            // switches between tools and candidates (or the visible words
            // change). Ignore suggestions beyond the three displayed slots.
            // Private mode never supplies a candidate signature.
            val visibleCandidates = if (stripContent == "candidates") {
                visibleKeyboardCandidates(suggestions, typedWord)
            } else emptyList()
            val notifyAccessibility by rememberUpdatedState(onTopStripAccessibilityChanged)
            LaunchedEffect(stripContent, state.privateMode, visibleCandidates) {
                notifyAccessibility?.invoke()
            }
            var stripBounds by remember { mutableStateOf(Rect.Zero) }
            SideEffect {
                onTopStripLayout?.invoke(
                    KeyboardTopStripLayout(stripContent, suggestions.size, toolsPinned,
                        state.editorGeneration, stripBounds)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp)
                    .testTag("ime_top_strip_" + stripContent)
                    .onGloballyPositioned { stripBounds = it.boundsInWindow() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.isListeningVoice) {
                    KeyboardToolbar(
                        onVibrate, onToggleIncognito, onSwitchLanguage,
                        onPasteClipboardItem, onStartVoiceTyping,
                        onOpenKeyboardSettings = onOpenKeyboardSettings,
                    )
                } else {
                    val canShowSuggestions = toolsPinned && suggestions.isNotEmpty()
                    KeyboardRoundTool(
                        icon = if (canShowSuggestions) BaseR.drawable.arrow_back_24px else BaseR.drawable.apps_24px,
                        label = stringResource(
                            if (canShowSuggestions) I18nR.string.kbg_a_show_suggestions
                            else I18nR.string.kbg_a_show_tools
                        ),
                        selected = showTools,
                        // Nothing to go back to while the strip has no
                        // suggestions; the toolbar is already showing.
                        enabled = suggestions.isNotEmpty(),
                        onClick = { onVibrate(); toolsPinned = !toolsPinned },
                    )
                    if (state.privateMode) {
                        // Persistent incognito badge inside the strip (the
                        // toolbar lock can scroll out of sight, and a banner
                        // row would shift the keys when toggled).
                        val incognitoLabel = stringResource(I18nR.string.kbg_a_incognito_active)
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(MaterialTheme.colorScheme.errorContainer, CircleShape)
                                .semantics(mergeDescendants = true) {
                                    contentDescription = incognitoLabel
                                    liveRegion = LiveRegionMode.Polite
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painterResource(BaseR.drawable.lock_24px),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        if (showTools) {
                            KeyboardToolbar(
                                onVibrate, onToggleIncognito, onSwitchLanguage,
                                onPasteClipboardItem, onStartVoiceTyping,
                                onOpenKeyboardSettings = onOpenKeyboardSettings,
                            )
                        } else {
                            KeyboardCandidateStrip(
                                suggestions = suggestions,
                                typedWord = typedWord,
                                onRemoveSuggestion = onRemoveSuggestion?.let { remove ->
                                    { word: String -> onVibrate(); remove(word) }
                                },
                            ) { word ->
                                onVibrate()
                                onSelectSuggestion(word)
                            }
                        }
                    }
                    KeyboardRoundTool(
                        icon = BaseR.drawable.mic_24px,
                        label = stringResource(I18nR.string.kbg_a_voice_typing),
                        selected = false,
                        onClick = { onVibrate(); onStartVoiceTyping() },
                    )
                }
            }
            credentialStrip()
            if (state.keyboardMode == KeyboardMode.Layout) KeyboardResizeHandle()

            var gridOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
            var gridWidth by remember { mutableIntStateOf(0) }
            Box(modifier = Modifier.fillMaxWidth().onGloballyPositioned {
                gridOrigin = it.positionInRoot()
                gridWidth = it.size.width
            }) {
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
                            onDeleteWord = onDeleteWord,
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
                            onDeleteWord = onDeleteWord,
                            onMoveCursor = { steps -> repeat(kotlin.math.abs(steps)) { onTextEditingAction(if (steps < 0) "left" else "right") } },
                        )
                    KeyboardMode.Symbols ->
                        SymbolKeyboardGrid(
                            isSymbols = true,
                            onKeyTap = onKeyTap,
                            onBackspace = onBackspace,
                            onEnter = onEnter,
                            onSpace = onSpace,
                            onVibrate = onVibrate,
                            onDeleteWord = onDeleteWord,
                            onMoveCursor = { steps -> repeat(kotlin.math.abs(steps)) { onTextEditingAction(if (steps < 0) "left" else "right") } },
                        )
                    KeyboardMode.Emojis ->
                        EmojiKeyboardGrid(
                            height = TelosKeyboardAppearance.scaledKeyHeightDp().dp * 4 +
                                KeyboardChrome.verticalSpacing * 3 +
                                (if (TelosKeyboardAppearance.showNumberRow) {
                                    TelosKeyboardAppearance.scaledKeyHeightDp().dp + KeyboardChrome.verticalSpacing
                                } else 0.dp),
                            onSelectEmoji = { emoji ->
                                onVibrate()
                                onKeyTap(emoji)
                            },
                            onBackspace = { onVibrate(); onBackspace() },
                            onSpace = { onVibrate(); onSpace() },
                        )
                    KeyboardMode.Clipboard ->
                        ClipboardPanel(
                            items = if (state.privateMode) emptyList() else state.clipboardItems,
                            onDeleteItem = onDeleteClipboardItem.takeUnless { state.privateMode },
                            onTogglePin = onToggleClipboardPin.takeUnless { state.privateMode },
                            isPinned = { it.isPinned },
                            onPasteItem = { item ->
                                onVibrate()
                                onPasteClipboardItem(item)
                            }
                        )
                    KeyboardMode.TextEditing ->
                        TextEditingPanel(
                            hasEditor = hasEditor,
                            canCopyOrCut = hasSelection && !state.privateMode,
                            canPaste = !state.privateMode && state.lastClipboardItem != null,
                            onAction = { action ->
                                onVibrate()
                                onTextEditingAction(action)
                            }
                        )
                    KeyboardMode.Layout ->
                        Box(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                            KeyboardLayoutPanel(
                                floating = floating,
                                onFloatingChange = onFloatingChange,
                                onClose = { state.keyboardMode = KeyboardMode.Letters },
                            )
                        }
                    KeyboardMode.Numpad ->
                        NumpadGrid(
                            onKeyTap = onKeyTap,
                            onBackspace = onBackspace,
                            onEnter = onEnter,
                            onVibrate = onVibrate,
                            onDeleteWord = onDeleteWord,
                        )

                }

                // Visual Swipe Trail Overlay
                // Match the size measured from the real grid; a paint-only
                // overlay must never grow the IME window or squeeze the strip.
                GlideTypingTrailOverlay(Modifier.matchParentSize(), gridOrigin)

                // Floating Key Preview Bubble (Magnifier)
                val previewText = state.activeKeyPreview
                val keyBounds = state.activeKeyBounds
                if (previewText != null && keyBounds != null && !state.privateMode && TelosKeyboardAppearance.keyPreviewEnabled) {
                    val bubblePx = with(LocalDensity.current) { 54.dp.toPx() }
                    val x = (keyBounds.center.x - gridOrigin.x - bubblePx / 2)
                        .coerceIn(0f, (gridWidth - bubblePx).coerceAtLeast(0f))
                    val y = keyBounds.top - gridOrigin.y - bubblePx
                    KeyPreviewBubble(
                        text = previewText,
                        modifier = Modifier.absoluteOffset { IntOffset(x.roundToInt(), y.roundToInt()) },
                    )
                }
            }
        }
    }
    }
    if (floating) {
        FloatingKeyboardContainer(onFloatingBounds = onFloatingBounds, content = keyboardContent)
    } else keyboardContent()
}

/** Offset within a bounded transparent IME area; only the panel is touchable. */
@Composable
private fun FloatingKeyboardContainer(
    onFloatingBounds: ((Rect) -> Unit)?,
    content: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = minOf(maxWidth * 0.84f, 440.dp)
        val travel = (maxWidth - width).coerceAtLeast(0.dp)
        var xFraction by remember { mutableFloatStateOf(0.5f) }
        var yDp by remember { mutableFloatStateOf(0f) }
        val density = LocalDensity.current
        val travelPx = with(density) { travel.toPx() }
        val shape = MaterialTheme.shapes.large
        Column {
            Column(
                Modifier.width(width)
                    .offset(x = travel * xFraction, y = yDp.dp)
                    .shadow(8.dp, shape)
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .onGloballyPositioned { onFloatingBounds?.invoke(it.boundsInWindow()) },
            ) {
                val label = stringResource(I18nR.string.kbui_gboard_b_layout_floating)
                Box(
                    Modifier.fillMaxWidth().height(28.dp)
                        .pointerInput(travelPx, density) {
                            detectDragGestures { change, amount ->
                                change.consume()
                                if (travelPx > 0) xFraction = (xFraction + amount.x / travelPx).coerceIn(0f, 1f)
                                yDp = (yDp + with(density) { amount.y.toDp().value }).coerceIn(0f, 96f)
                            }
                        }.semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(BaseR.drawable.drag_indicator_24px), contentDescription = null)
                }
                content()
            }
            Spacer(Modifier.height(96.dp))
        }
    }
}

@Composable
private fun GlideTypingTrailOverlay(modifier: Modifier, gridOrigin: androidx.compose.ui.geometry.Offset) {
    val pathColor = TelosKeyboardAppearance.accent
    val pts = TelosGlideTyping.trailPoints()
    if (pts.size > 1) {
        Canvas(modifier = modifier.clearAndSetSemantics {}) {
            val p = Path()
            val start = pts[0] - gridOrigin
            p.moveTo(start.x, start.y)
            var i = 1
            while (i < pts.size) {
                val pt = pts[i] - gridOrigin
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
                OneHandedControls(side = oneHandedSide, onExpand = onExpand, onSwitchSide = onSwitchSide)
            }

            // Reserve the controls before measuring the keyboard; a percentage
            // width plus a fixed control column can overflow narrow windows.
            Box(modifier = Modifier.weight(1f)) {
                content()
            }

            if (oneHandedSide == OneHandedSide.Left) {
                OneHandedControls(side = oneHandedSide, onExpand = onExpand, onSwitchSide = onSwitchSide)
            }
        }
    }
}

@Composable
private fun OneHandedControls(side: OneHandedSide, onExpand: () -> Unit, onSwitchSide: () -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Arrows point the way the keyboard will grow / move for the current side.
        IconButton(onClick = onExpand) {
            Icon(
                painterResource(
                    if (side == OneHandedSide.Right) BaseR.drawable.arrow_back_24px
                    else BaseR.drawable.arrow_forward_24px
                ),
                contentDescription = stringResource(I18nR.string.kbui_one_handed_expand),
            )
        }
        IconButton(onClick = onSwitchSide) {
            Icon(
                painterResource(
                    if (side == OneHandedSide.Right) BaseR.drawable.arrow_forward_24px
                    else BaseR.drawable.arrow_back_24px
                ),
                contentDescription = stringResource(I18nR.string.kbui_one_handed_switch),
            )
        }
    }
}

@Composable
private fun KeyPreviewBubble(text: String, modifier: Modifier) {
    // Surface installs a pointer-input handler even without an onClick. A
    // preview floats over other keys, so it must be paint-only and let those
    // keys receive real touch events while the preview is still visible.
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .size(54.dp)
            .shadow(6.dp, shape)
            .background(MaterialTheme.colorScheme.primaryContainer, shape)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }

    val nonce = TelosKeyboardState.activeKeyPreviewNonce
    LaunchedEffect(text, nonce) {
        delay(180)
        TelosKeyboardState.activeKeyPreview = null
    }
}

fun keyPreviewFor(privateMode: Boolean, text: String): String? = if (privateMode) null else text
