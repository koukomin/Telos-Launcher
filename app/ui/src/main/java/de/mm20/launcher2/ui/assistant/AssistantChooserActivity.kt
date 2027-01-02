package de.mm20.launcher2.ui.assistant

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import de.mm20.launcher2.ui.base.BaseActivity
import de.mm20.launcher2.ui.base.ProvideSettings
import de.mm20.launcher2.ui.component.scaffold.TelosAppScaffold
import de.mm20.launcher2.ui.overlays.OverlayHost
import de.mm20.launcher2.ui.theme.TelosAppSurface
import de.mm20.launcher2.ui.theme.TelosAppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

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
    var detected by remember { mutableStateOf<List<AssistantEntry>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var includeText by remember { mutableStateOf(false) }
    var showHidden by remember { mutableStateOf(false) }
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
        // Repeat-gesture direct launch (opt-in, default off): skip the chooser for the
        // last assistant when invoked again inside the window. Tile/shortcut force the chooser.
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

    TelosAppScaffold(
        title = stringResource(I18nR.string.assistant_chooser_title),
        showBackButton = true,
        onBack = onClose,
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding)) {
            if (sharedText != null) {
                item(key = "consent") {
                    ListItem(
                        headlineContent = { Text(stringResource(I18nR.string.assistant_share_text)) },
                        supportingContent = {
                            Text(
                                stringResource(I18nR.string.assistant_share_text_summary),
                                maxLines = 2,
                            )
                        },
                        trailingContent = {
                            Switch(checked = includeText, onCheckedChange = { includeText = it })
                        },
                    )
                }
            }
            if (loaded && visible.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(I18nR.string.assistant_chooser_empty),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            items(visible, key = { it.packageName }) { entry ->
                val mode = AssistantLaunchMode.fromId(modes[entry.packageName])
                Column {
                    ListItem(
                        headlineContent = { Text(entry.label) },
                        supportingContent = {
                            Text(
                                when {
                                    entry.frozen -> stringResource(
                                        I18nR.string.assistant_frozen_badge, entry.freezeState,
                                    )
                                    entry.packageName == lastPackage ->
                                        stringResource(I18nR.string.assistant_last_used)
                                    else -> entry.packageName
                                },
                            )
                        },
                        leadingContent = {
                            val icon = remember(entry.packageName) {
                                AssistantDetection.icon(context, entry.packageName)
                            }
                            AndroidView(
                                factory = { ctx -> ImageView(ctx) },
                                update = { view -> view.setImageDrawable(icon) },
                                modifier = Modifier.size(40.dp),
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onLaunch(entry, mode, includeText) },
                    )
                    Row(modifier = Modifier.padding(start = 16.dp)) {
                        TextButton(onClick = {
                            agentSettings.setAssistantPinned(
                                entry.packageName, entry.packageName !in pinned,
                            )
                        }) {
                            Text(
                                stringResource(
                                    if (entry.packageName in pinned) I18nR.string.assistant_unpin
                                    else I18nR.string.assistant_pin,
                                ),
                            )
                        }
                        TextButton(onClick = {
                            agentSettings.setAssistantOrder(
                                AssistantRanking.movedOrder(
                                    visible.map { it.packageName }, entry.packageName, -1,
                                ),
                            )
                        }) { Text(stringResource(I18nR.string.assistant_move_up)) }
                        TextButton(onClick = {
                            agentSettings.setAssistantOrder(
                                AssistantRanking.movedOrder(
                                    visible.map { it.packageName }, entry.packageName, 1,
                                ),
                            )
                        }) { Text(stringResource(I18nR.string.assistant_move_down)) }
                        TextButton(onClick = {
                            val next = when (mode) {
                                AssistantLaunchMode.Assist -> AssistantLaunchMode.Voice
                                AssistantLaunchMode.Voice -> AssistantLaunchMode.App
                                AssistantLaunchMode.App -> AssistantLaunchMode.Assist
                            }
                            agentSettings.setAssistantLaunchMode(entry.packageName, next.id)
                        }) {
                            Text(
                                stringResource(
                                    when (mode) {
                                        AssistantLaunchMode.Voice -> I18nR.string.assistant_mode_voice
                                        AssistantLaunchMode.Assist -> I18nR.string.assistant_mode_assist
                                        AssistantLaunchMode.App -> I18nR.string.assistant_mode_app
                                    },
                                ),
                            )
                        }
                        TextButton(onClick = {
                            agentSettings.setAssistantHidden(entry.packageName, true)
                        }) { Text(stringResource(I18nR.string.assistant_hide)) }
                    }
                }
            }
            item(key = "telos-search") {
                ListItem(
                    headlineContent = { Text(stringResource(I18nR.string.assistant_telos_search)) },
                    supportingContent = {
                        Text(stringResource(I18nR.string.assistant_telos_search_summary))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onTelosSearch() },
                )
            }
            if (hiddenEntries.isNotEmpty()) {
                item(key = "hidden-toggle") {
                    TextButton(onClick = { showHidden = !showHidden }) {
                        Text(
                            stringResource(
                                I18nR.string.assistant_hidden_count, hiddenEntries.size,
                            ),
                        )
                    }
                }
                if (showHidden) {
                    items(hiddenEntries, key = { "hidden-${it.packageName}" }) { entry ->
                        ListItem(
                            headlineContent = { Text(entry.label) },
                            trailingContent = {
                                TextButton(onClick = {
                                    agentSettings.setAssistantHidden(entry.packageName, false)
                                }) { Text(stringResource(I18nR.string.assistant_unhide)) }
                            },
                        )
                    }
                }
            }
            if (sessions.isNotEmpty()) {
                item(key = "sessions-title") {
                    Text(
                        stringResource(I18nR.string.refreeze_session_card_title),
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                items(sessions.values.toList(), key = { "session-${it.packageName}" }) { record ->
                    val remaining = RefreezeSessionPolicy.remainingMinutes(
                        record, System.currentTimeMillis(),
                    )
                    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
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
