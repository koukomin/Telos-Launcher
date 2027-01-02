package de.mm20.launcher2.ui.assistant

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import de.mm20.launcher2.freeze.AppFreezeState
import de.mm20.launcher2.freeze.FreezeManager
import de.mm20.launcher2.freeze.RefreezeSessionManager
import de.mm20.launcher2.freeze.RefreezeSessionPolicy
import de.mm20.launcher2.i18n.R as I18nR
import de.mm20.launcher2.preferences.freeze.FreezeSettings
import de.mm20.launcher2.preferences.ui.AgentSettings
import de.mm20.launcher2.preferences.ui.PerformanceSettings
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.base.ProvideSettings
import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import de.mm20.launcher2.ui.component.frostedGlass
import de.mm20.launcher2.ui.overlays.OverlayHost
import de.mm20.launcher2.ui.theme.TelosAppSurface
import de.mm20.launcher2.ui.theme.TelosAppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.koin.compose.koinInject


/**
 * Assistant chooser: shown on long-press Home when Telos is the default assistant (via
 * [TelosVoiceInteractionService]), from the QS tile, the app shortcut, or ACTION_ASSIST.
 * Picking a frozen assistant unfreezes it, starts a refreeze session and launches it.
 * The chooser itself may show on the lock screen; launching requires unlock.
 */
open class AssistantChooserActivity : BaseActivity() {
    private val agentSettings: AgentSettings by inject()
    private val freezeSettings: FreezeSettings by inject()
    private val freezeManager: FreezeManager by inject()
    private val refreezeSessions: RefreezeSessionManager by inject()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sharedText = extractSharedText(intent)
        // Public ACTION_SEND / chooser entry points must never trigger automatic unfreezing.
        val forceChooser = this !is InternalAssistantChooserActivity ||
            intent?.getBooleanExtra(EXTRA_FORCE_CHOOSER, false) == true
        setContent {
            TelosAppTheme(surface = TelosAppSurface.WallpaperGlass) {
                ProvideSettings {
                    OverlayHost {
                        AssistantChooserScreen(
                            sharedText = sharedText,
                            forceChooser = forceChooser,
                            agentSettings = agentSettings,
                            freezeSettings = freezeSettings,
                            freezeManager = freezeManager,
                            refreezeSessions = refreezeSessions,
                            onLaunch = { entry, mode, includeText ->
                                launchAssistant(entry, mode, if (includeText) sharedText else null)
                            },
                            onTelosSearch = {
                                startActivity(
                                    Intent().setComponent(
                                        ComponentName(this@AssistantChooserActivity, AssistantActivity::class.java),
                                    ),
                                )
                                finish()
                            },
                            onClose = { finish() },
                        )
                    }
                }
            }
        }
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent == null) return null
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            ?: intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
        return text?.takeIf { it.isNotBlank() }
    }

    private fun launchAssistant(entry: AssistantEntry, mode: AssistantLaunchMode, text: String?) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard?.isKeyguardLocked == true) {
            // Chooser may show over the lock screen; the assistant itself may not launch locked.
            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = doLaunch(entry, mode, text)
            })
        } else {
            doLaunch(entry, mode, text)
        }
    }

    private fun doLaunch(entry: AssistantEntry, mode: AssistantLaunchMode, text: String?) {
        lifecycleScopeLaunch {
            val prior = withContext(Dispatchers.IO) { freezeManager.freezeState(entry.packageName) }
            if (prior != AppFreezeState.Normal) {
                val thawed = withContext(Dispatchers.IO) {
                    freezeManager.unfreezeForSession(entry.packageName)
                }
                if (!thawed) {
                    showLaunchError(entry)
                    return@lifecycleScopeLaunch
                }
                refreezeSessions.beginSession(entry.packageName, prior, reason = "assistant")
            }
            val started = tryLaunchIntents(entry.packageName, mode, text)
            if (started) {
                agentSettings.recordAssistantLaunch(entry.packageName, System.currentTimeMillis())
                finish()
            } else {
                showLaunchError(entry)
            }
        }
    }

    private fun lifecycleScopeLaunch(block: suspend () -> Unit) {
        lifecycleScope.launch { block() }
    }

    private fun showLaunchError(entry: AssistantEntry) {
        android.widget.Toast.makeText(
            this,
            getString(I18nR.string.assistant_launch_failed, entry.label),
            android.widget.Toast.LENGTH_LONG,
        ).show()
    }

    /** Try the mode's fallback chain; text is attached only with explicit per-launch consent. */
    private fun tryLaunchIntents(pkg: String, mode: AssistantLaunchMode, text: String?): Boolean {
        for (step in AssistantRanking.fallbackChain(mode)) {
            val intent = when (step) {
                AssistantLaunchMode.Voice -> Intent(Intent.ACTION_VOICE_COMMAND).setPackage(pkg)
                AssistantLaunchMode.Assist -> Intent(Intent.ACTION_ASSIST).setPackage(pkg)
                AssistantLaunchMode.App -> {
                    if (text != null) {
                        Intent(Intent.ACTION_SEND).setPackage(pkg)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, text)
                            .takeIf { it.resolveActivity(packageManager) != null }
                            ?: packageManager.getLaunchIntentForPackage(pkg)
                    } else {
                        packageManager.getLaunchIntentForPackage(pkg)
                    }
                }
            } ?: continue
            if (text != null && step != AssistantLaunchMode.App) {
                intent.putExtra(Intent.EXTRA_TEXT, text)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(packageManager) == null) continue
            val started = runCatching { startActivity(intent); true }.getOrDefault(false)
            if (started) return true
        }
        return false
    }

    companion object {
        const val EXTRA_FORCE_CHOOSER = "de.mm20.launcher2.assistant.FORCE_CHOOSER"

        fun intent(context: android.content.Context, forceChooser: Boolean = false): Intent =
            Intent(context, InternalAssistantChooserActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_FORCE_CHOOSER, forceChooser)
    }
}

/** Only in-app and system-bound voice-session code can request repeat-gesture direct launch. */
class InternalAssistantChooserActivity : AssistantChooserActivity()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssistantChooserScreen(
    sharedText: String?,
    forceChooser: Boolean,
    agentSettings: AgentSettings,
    freezeSettings: FreezeSettings,
    freezeManager: FreezeManager,
    refreezeSessions: RefreezeSessionManager,
    onLaunch: (AssistantEntry, AssistantLaunchMode, Boolean) -> Unit,
    onTelosSearch: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val performanceSettings: PerformanceSettings = koinInject()
    val reduceMotion by remember(performanceSettings) {
        performanceSettings.reduceAnimations
    }.collectAsStateWithLifecycle(false)
    var detected by remember { mutableStateOf<List<AssistantEntry>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var includeText by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
    var showSessions by remember { mutableStateOf(true) }
    val lastPackage by agentSettings.assistantLastPackage.collectAsStateWithLifecycle("")
    val pinned by agentSettings.assistantPinned.collectAsStateWithLifecycle(emptySet())
    val hidden by agentSettings.assistantHidden.collectAsStateWithLifecycle(emptySet())
    val order by agentSettings.assistantOrder.collectAsStateWithLifecycle(emptyList())
    val modes by agentSettings.assistantLaunchModes.collectAsStateWithLifecycle(emptyMap())
    val sessions by freezeSettings.refreezeSessions.collectAsStateWithLifecycle(emptyMap())

    LaunchedEffect(Unit) {
        detected = withContext(Dispatchers.IO) {
            AssistantDetection.detect(context) { pkg -> freezeManager.freezeState(pkg).name }
        }
        loaded = true
        if (!forceChooser && sharedText == null) {
            val enabled = agentSettings.assistantDirectLaunchLast.first()
            val last = agentSettings.assistantLastPackage.first()
            val at = agentSettings.assistantLastLaunchAt.first()
            if (AssistantRanking.shouldDirectLaunch(enabled, last, at, System.currentTimeMillis())) {
                val hiddenPackages = agentSettings.assistantHidden.first()
                detected.firstOrNull {
                    it.packageName == last && it.packageName != context.packageName &&
                        it.packageName !in hiddenPackages
                }?.let { entry ->
                    onLaunch(entry, AssistantLaunchMode.fromId(agentSettings.assistantLaunchModes.first()[last]), false)
                }
            }
        }
    }

    val visible = remember(detected, lastPackage, pinned, hidden, order) {
        AssistantRanking.rank(detected, context.packageName, lastPackage, pinned, hidden, order)
    }
    val hiddenEntries = remember(detected, hidden) { detected.filter { it.packageName in hidden } }
    val hero = visible.firstOrNull { it.packageName == lastPackage }
    val rest = if (hero != null) visible.filter { it.packageName != hero.packageName } else visible

    // Entrance: scrim fades in, sheet springs up; reduced motion gets a plain fade.
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val scrimAlpha by animateFloatAsState(
        targetValue = if (entered) 0.45f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 220),
        label = "chooserScrim",
    )
    val sheetOffset by animateFloatAsState(
        targetValue = if (entered) 0f else 1f,
        animationSpec = if (reduceMotion) tween(0) else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "chooserSheet",
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sheetMaxHeight = (maxHeight * 0.88f).coerceAtLeast(240.dp)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = stringResource(I18nR.string.assistant_chooser_title),
                ) { onClose() },
        )
        val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 640.dp)
                .heightIn(max = sheetMaxHeight)
                .graphicsLayer {
                    translationY = sheetOffset * size.height * 0.6f
                    alpha = 1f - sheetOffset * 0.4f
                }
                .frostedGlass(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                    shape = sheetShape,
                    fallbackColor = MaterialTheme.colorScheme.surface,
                )
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    shape = sheetShape,
                )
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            // Drag handle + title
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(I18nR.string.assistant_chooser_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onClose) {
                    Text("✕", style = MaterialTheme.typography.titleMedium)
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (sharedText != null) {
                    item(key = "consent") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.75f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        stringResource(I18nR.string.assistant_share_text),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        stringResource(I18nR.string.assistant_share_text_summary),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Switch(checked = includeText, onCheckedChange = { includeText = it })
                            }
                        }
                    }
                }
                if (!loaded) {
                    item(key = "loading") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator() }
                    }
                } else if (visible.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            stringResource(I18nR.string.assistant_chooser_empty),
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (hero != null) {
                    item(key = "hero-${hero.packageName}") {
                        AssistantRow(
                            entry = hero,
                            hero = true,
                            pinned = hero.packageName in pinned,
                            lastUsed = true,
                            mode = AssistantLaunchMode.fromId(modes[hero.packageName]),
                            index = 0,
                            reduceMotion = reduceMotion,
                            onLaunch = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onLaunch(hero, AssistantLaunchMode.fromId(modes[hero.packageName]), includeText)
                            },
                            onTogglePin = {
                                agentSettings.setAssistantPinned(hero.packageName, hero.packageName !in pinned)
                            },
                            onMove = { delta ->
                                agentSettings.setAssistantOrder(
                                    AssistantRanking.movedOrder(visible.map { it.packageName }, hero.packageName, delta),
                                )
                            },
                            onCycleMode = {
                                agentSettings.setAssistantLaunchMode(
                                    hero.packageName,
                                    nextMode(AssistantLaunchMode.fromId(modes[hero.packageName])).id,
                                )
                            },
                            onHide = { agentSettings.setAssistantHidden(hero.packageName, true) },
                        )
                    }
                }
                itemsIndexed(rest, key = { _, it -> it.packageName }) { index, entry ->
                    val mode = AssistantLaunchMode.fromId(modes[entry.packageName])
                    AssistantRow(
                        entry = entry,
                        hero = false,
                        pinned = entry.packageName in pinned,
                        lastUsed = entry.packageName == lastPackage,
                        mode = mode,
                        index = index + 1,
                        reduceMotion = reduceMotion,
                        onLaunch = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onLaunch(entry, mode, includeText)
                        },
                        onTogglePin = {
                            agentSettings.setAssistantPinned(entry.packageName, entry.packageName !in pinned)
                        },
                        onMove = { delta ->
                            agentSettings.setAssistantOrder(
                                AssistantRanking.movedOrder(visible.map { it.packageName }, entry.packageName, delta),
                            )
                        },
                        onCycleMode = {
                            agentSettings.setAssistantLaunchMode(entry.packageName, nextMode(mode).id)
                        },
                        onHide = { agentSettings.setAssistantHidden(entry.packageName, true) },
                    )
                }
                item(key = "telos-search") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(role = Role.Button) { onTelosSearch() },
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(
                                stringResource(I18nR.string.assistant_telos_search),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                stringResource(I18nR.string.assistant_telos_search_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (hiddenEntries.isNotEmpty()) {
                    item(key = "hidden-toggle") {
                        TextButton(onClick = { showHidden = !showHidden }) {
                            Text(
                                stringResource(I18nR.string.assistant_hidden_count, hiddenEntries.size) +
                                    if (showHidden) "  ▴" else "  ▾",
                            )
                        }
                    }
                    item(key = "hidden-list") {
                        AnimatedVisibility(
                            visible = showHidden,
                            enter = if (reduceMotion) fadeIn(tween(0)) else expandVertically() + fadeIn(),
                            exit = if (reduceMotion) fadeOut(tween(0)) else shrinkVertically() + fadeOut(),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                hiddenEntries.forEach { entry ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            entry.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = {
                                            agentSettings.setAssistantHidden(entry.packageName, false)
                                        }) { Text(stringResource(I18nR.string.assistant_unhide)) }
                                    }
                                }
                            }
                        }
                    }
                }
                if (sessions.isNotEmpty()) {
                    item(key = "sessions") {
                        Column {
                            TextButton(onClick = { showSessions = !showSessions }) {
                                Text(
                                    stringResource(I18nR.string.refreeze_session_card_title) +
                                        if (showSessions) "  ▴" else "  ▾",
                                )
                            }
                            AnimatedVisibility(
                                visible = showSessions,
                                enter = if (reduceMotion) fadeIn(tween(0)) else expandVertically() + fadeIn(),
                                exit = if (reduceMotion) fadeOut(tween(0)) else shrinkVertically() + fadeOut(),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    sessions.values.forEach { record ->
                                        val remaining = RefreezeSessionPolicy.remainingMinutes(
                                            record, System.currentTimeMillis(),
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(20.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.75f),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                                Text(
                                                    if (remaining == null) {
                                                        stringResource(
                                                            I18nR.string.refreeze_session_never, record.packageName,
                                                        )
                                                    } else {
                                                        stringResource(
                                                            I18nR.string.refreeze_session_countdown,
                                                            record.packageName, remaining,
                                                        )
                                                    },
                                                    style = MaterialTheme.typography.bodyMedium,
                                                )
                                                if (RefreezeSessionPolicy.batteryWarning(record.graceMinutes)) {
                                                    Text(
                                                        stringResource(I18nR.string.refreeze_session_battery_warning),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.error,
                                                    )
                                                }
                                                Row {
                                                    TextButton(onClick = {
                                                        scope.launch { refreezeSessions.extend(record.packageName, 15) }
                                                    }) { Text(stringResource(I18nR.string.refreeze_session_extend_15)) }
                                                    TextButton(onClick = {
                                                        scope.launch { refreezeSessions.extend(record.packageName, 60) }
                                                    }) { Text(stringResource(I18nR.string.refreeze_session_extend_60)) }
                                                    TextButton(onClick = {
                                                        scope.launch { refreezeSessions.freezeNow(record.packageName) }
                                                    }) { Text(stringResource(I18nR.string.refreeze_session_freeze_now)) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun nextMode(mode: AssistantLaunchMode): AssistantLaunchMode = when (mode) {
    AssistantLaunchMode.Assist -> AssistantLaunchMode.Voice
    AssistantLaunchMode.Voice -> AssistantLaunchMode.App
    AssistantLaunchMode.App -> AssistantLaunchMode.Assist
}

@Composable
private fun AssistantRow(
    entry: AssistantEntry,
    hero: Boolean,
    pinned: Boolean,
    lastUsed: Boolean,
    mode: AssistantLaunchMode,
    index: Int,
    reduceMotion: Boolean,
    onLaunch: () -> Unit,
    onTogglePin: () -> Unit,
    onMove: (Int) -> Unit,
    onCycleMode: () -> Unit,
    onHide: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }
    // Staggered entrance, capped so long lists do not crawl; skipped with reduced motion.
    var shown by remember { mutableStateOf(reduceMotion) }
    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            delay((index.coerceAtMost(8) * 35).toLong())
            shown = true
        }
    }
    val entrance by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = if (reduceMotion) tween(0) else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "assistantRowEntrance",
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) 0.97f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "assistantRowPress",
    )
    val frozenLabel = if (entry.frozen) {
        stringResource(I18nR.string.assistant_frozen_badge, entry.freezeState)
    } else {
        null
    }
    val lastLabel = if (lastUsed) stringResource(I18nR.string.assistant_last_used) else null
    val description = listOfNotNull(entry.label, lastLabel, frozenLabel).joinToString(", ")

    Surface(
        shape = RoundedCornerShape(if (hero) 24.dp else 20.dp),
        color = if (hero) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.75f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = entrance
                translationY = (1f - entrance) * 24f
                scaleX = pressScale
                scaleY = pressScale
            }
            .semantics { contentDescription = description }
            .clickable(
                interactionSource = interaction,
                indication = ripple(),
                role = Role.Button,
                onClickLabel = entry.label,
            ) { onLaunch() },
    ) {
        Row(
            modifier = Modifier.padding(
                start = 16.dp, end = 4.dp,
                top = if (hero) 16.dp else 10.dp,
                bottom = if (hero) 16.dp else 10.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val icon = remember(entry.packageName) {
                AssistantDetection.icon(context, entry.packageName)
            }
            AndroidView(
                factory = { ctx -> ImageView(ctx) },
                update = { view -> view.setImageDrawable(icon) },
                modifier = Modifier
                    .size(if (hero) 56.dp else 44.dp)
                    .clip(RoundedCornerShape(if (hero) 16.dp else 12.dp)),
            )
            Spacer(Modifier.size(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    entry.label,
                    style = if (hero) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    fontWeight = if (hero) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 3.dp),
                ) {
                    if (lastLabel != null) {
                        ChooserPill(lastLabel, hero)
                    }
                    if (pinned) {
                        ChooserPill(stringResource(I18nR.string.assistant_pin), hero)
                    }
                    if (frozenLabel != null) {
                        ChooserPill(frozenLabel, hero)
                    }
                    if (lastLabel == null && !pinned && frozenLabel == null) {
                        Text(
                            entry.packageName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Box {
                TextButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        menuOpen = true
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = "${entry.label} ⋯" },
                ) {
                    Text("⋯", style = MaterialTheme.typography.titleLarge)
                }
                TelosDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (pinned) I18nR.string.assistant_unpin
                                    else I18nR.string.assistant_pin,
                                ),
                            )
                        },
                        onClick = { menuOpen = false; onTogglePin() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.assistant_move_up)) },
                        onClick = { menuOpen = false; onMove(-1) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.assistant_move_down)) },
                        onClick = { menuOpen = false; onMove(1) },
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    when (mode) {
                                        AssistantLaunchMode.Voice -> I18nR.string.assistant_mode_voice
                                        AssistantLaunchMode.Assist -> I18nR.string.assistant_mode_assist
                                        AssistantLaunchMode.App -> I18nR.string.assistant_mode_app
                                    },
                                ),
                            )
                        },
                        onClick = { menuOpen = false; onCycleMode() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.assistant_hide)) },
                        onClick = { menuOpen = false; onHide() },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChooserPill(text: String, hero: Boolean) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (hero) {
            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f)
        } else {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f)
        },
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
