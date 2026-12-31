@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package de.mm20.launcher2.ui.keyboard


import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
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
) = KeyboardVisualTheme {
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
            var showTools by remember(suggestions.isEmpty(), state.keyboardMode) {
                mutableStateOf(suggestions.isEmpty())
            }

            Row(
                modifier = Modifier.fillMaxWidth().height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.isListeningVoice) {
                    KeyboardToolbar(onVibrate, onToggleIncognito, onSwitchLanguage, onPasteClipboardItem, onStartVoiceTyping)
                } else {
                    KeyboardRoundTool(
                        icon = if (showTools) BaseR.drawable.arrow_back_24px else BaseR.drawable.apps_24px,
                        label = stringResource(if (showTools) I18nR.string.hc_back else I18nR.string.hc_more),
                        selected = showTools,
                        onClick = { onVibrate(); showTools = !showTools },
                    )
                    Box(Modifier.weight(1f)) {
                        if (showTools) {
                            KeyboardToolbar(onVibrate, onToggleIncognito, onSwitchLanguage, onPasteClipboardItem, onStartVoiceTyping)
                        } else {
                            KeyboardCandidateStrip(suggestions) { word ->
                                onVibrate()
                                onSelectSuggestion(word)
                            }
                        }
                    }
                    KeyboardRoundTool(
                        icon = BaseR.drawable.mic_24px,
                        label = stringResource(I18nR.string.desktop_perm_microphone),
                        selected = false,
                        onClick = { onVibrate(); onStartVoiceTyping() },
                    )
                }
            }
            if (state.privateMode) {
                Text(
                    text = stringResource(I18nR.string.keyboard_incognito_title),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                )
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
                if (previewText != null && !state.privateMode) {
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
                OneHandedControls(side = oneHandedSide, onExpand = onExpand, onSwitchSide = onSwitchSide)
            }

            Box(modifier = Modifier.fillMaxWidth(0.85f)) {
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
private fun KeyPreviewBubble(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .clearAndSetSemantics {},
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

    val nonce = TelosKeyboardState.activeKeyPreviewNonce
    LaunchedEffect(text, nonce) {
        delay(180)
        TelosKeyboardState.activeKeyPreview = null
    }
}

fun keyPreviewFor(privateMode: Boolean, text: String): String? = if (privateMode) null else text
