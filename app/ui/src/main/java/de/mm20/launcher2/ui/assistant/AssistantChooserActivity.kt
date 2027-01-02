package de.mm20.launcher2.ui.assistant

import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.ClipData
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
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
import de.mm20.launcher2.ui.component.TelosSearchBar
import de.mm20.launcher2.ui.component.dialogs.TelosDialog
import de.mm20.launcher2.ui.component.dialogs.TelosDropdownMenu
import de.mm20.launcher2.ui.component.frostedGlass
import de.mm20.launcher2.ui.overlays.OverlayHost
import de.mm20.launcher2.ui.theme.TelosAppSurface
import de.mm20.launcher2.ui.theme.TelosAppTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.json.JSONArray
import org.json.JSONObject
import org.koin.compose.koinInject
import java.text.DateFormat
import java.util.Calendar
import java.util.Date


/**
 * Assistant chooser: shown on long-press Home when Telos is the default assistant (via
 * [TelosVoiceInteractionService]), from the QS tile, the app shortcut, or ACTION_ASSIST.
 * Picking a frozen assistant unfreezes it, starts a refreeze session and launches it.
 * Unlock before rendering interactive chooser content (clipboard, recent apps and config).
 */
open class AssistantChooserActivity : BaseActivity() {
    private val agentSettings: AgentSettings by inject()
    private val freezeSettings: FreezeSettings by inject()
    private val freezeManager: FreezeManager by inject()
    private val refreezeSessions: RefreezeSessionManager by inject()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard == null) {
            finish()
        } else if (keyguard.isKeyguardLocked) {
            // Authentication precedes clipboard access, configuration changes and file pickers.
            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    if (!isFinishing && !isDestroyed && !keyguard.isKeyguardLocked) showChooser()
                    else finish()
                }
                override fun onDismissCancelled() = finish()
                override fun onDismissError() = finish()
            })
        } else {
            showChooser()
        }
    }

    private fun showChooser() {
        // If the device is locked again, do not expose the chooser or its recent history.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(false)
        }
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
                            onQuickSend = { entry, text, uri ->
                                launchAssistant(entry, AssistantLaunchMode.App, text, uri)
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

    private var launchInFlight = false

    private fun launchAssistant(entry: AssistantEntry, mode: AssistantLaunchMode, text: String?, uri: Uri? = null) {
        if (launchInFlight || isFinishing || isDestroyed) return
        if (entry.packageName == packageName || (text != null && text.length > MAX_SHARED_TEXT_CHARS)) {
            showLaunchError(entry)
            return
        }
        val keyguard = getSystemService(KeyguardManager::class.java) ?: return
        launchInFlight = true
        if (keyguard.isKeyguardLocked) {
            // A re-lock while the chooser is open still blocks delivery.
            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    if (!isFinishing && !isDestroyed && !keyguard.isKeyguardLocked) doLaunch(entry, mode, text, uri)
                    else launchInFlight = false
                }
                override fun onDismissCancelled() { launchInFlight = false }
                override fun onDismissError() { launchInFlight = false }
            })
        } else {
            doLaunch(entry, mode, text, uri)
        }
    }

    private fun doLaunch(entry: AssistantEntry, mode: AssistantLaunchMode, text: String?, uri: Uri? = null) {
        lifecycleScopeLaunch {
            try {
                val keyguard = getSystemService(KeyguardManager::class.java) ?: return@lifecycleScopeLaunch
                if (keyguard.isKeyguardLocked || entry.packageName in agentSettings.assistantHidden.first()) {
                    return@lifecycleScopeLaunch
                }
                val prior = withContext(Dispatchers.IO) { freezeManager.freezeState(entry.packageName) }
                if (prior != AppFreezeState.Normal) {
                    val thawed = withContext(Dispatchers.IO) {
                        freezeManager.unfreezeForSession(entry.packageName)
                    }
                    if (!thawed) {
                        showLaunchError(entry)
                        return@lifecycleScopeLaunch
                    }
                    // Restore the prior frozen state even if the app subsequently rejects delivery.
                    refreezeSessions.beginSession(entry.packageName, prior, reason = "assistant")
                }
                val started = !keyguard.isKeyguardLocked &&
                    tryLaunchIntents(entry.packageName, mode, text, uri)
                if (started) {
                    agentSettings.recordAssistantLaunch(entry.packageName, System.currentTimeMillis())
                    finish()
                } else {
                    showLaunchError(entry)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showLaunchError(entry)
            } finally {
                launchInFlight = false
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
    private suspend fun tryLaunchIntents(pkg: String, mode: AssistantLaunchMode, text: String?, uri: Uri? = null): Boolean {
        if (uri != null) {
            // GET_CONTENT provides a transient content URI grant; forward only to the picked app.
            // No launch-only fallback: opening an app without its selected file is not delivery.
            if (uri.scheme != "content") return false
            val mime = withContext(Dispatchers.IO) {
                runCatching { contentResolver.getType(uri) }.getOrNull()
            } ?: "*/*"
            return runCatching {
                val send = Intent(Intent.ACTION_SEND).setPackage(pkg)
                    .setType(mime)
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .apply { clipData = ClipData.newRawUri(null, uri) }
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                if (getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false ||
                    send.resolveActivity(packageManager) == null
                ) return@runCatching false
                startActivity(send)
                true
            }.getOrDefault(false)
        }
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
        private const val MAX_SHARED_TEXT_CHARS = 128 * 1024
        const val EXTRA_FORCE_CHOOSER = "de.mm20.launcher2.assistant.FORCE_CHOOSER"

        fun intent(context: android.content.Context, forceChooser: Boolean = false): Intent =
            Intent(context, InternalAssistantChooserActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_FORCE_CHOOSER, forceChooser)
    }
}

/** Only in-app and system-bound voice-session code can request repeat-gesture direct launch. */
class InternalAssistantChooserActivity : AssistantChooserActivity()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AssistantChooserScreen(
    sharedText: String?,
    forceChooser: Boolean,
    agentSettings: AgentSettings,
    freezeSettings: FreezeSettings,
    freezeManager: FreezeManager,
    refreezeSessions: RefreezeSessionManager,
    onLaunch: (AssistantEntry, AssistantLaunchMode, Boolean) -> Unit,
    onQuickSend: (AssistantEntry, String?, Uri?) -> Unit,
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
    val custom by agentSettings.assistantCustomPackages.collectAsStateWithLifecycle(emptySet())
    val counts by agentSettings.assistantLaunchCounts.collectAsStateWithLifecycle(emptyMap())
    val recent by agentSettings.assistantRecentLaunches.collectAsStateWithLifecycle(emptyList())
    val directLast by agentSettings.assistantDirectLaunchLast.collectAsStateWithLifecycle(false)
    var query by remember { mutableStateOf("") }
    var quickAction by remember { mutableStateOf<String?>(null) }
    var textPromptFor by remember { mutableStateOf<AssistantEntry?>(null) }
    var promptText by remember { mutableStateOf("") }
    var showAddCustom by remember { mutableStateOf(false) }
    var launchable by remember { mutableStateOf<List<AssistantEntry>>(emptyList()) }
    var pendingFileFor by remember { mutableStateOf<AssistantEntry?>(null) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val entry = pendingFileFor
        pendingFileFor = null
        if (uri != null && entry != null) onQuickSend(entry, null, uri)
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val config = withContext(Dispatchers.IO) {
                        require(uri.scheme == "content")
                        requireNotNull(context.contentResolver.openInputStream(uri)).use {
                            AssistantConfigImport.read(it, context.packageName)
                        }
                    }
                    if (context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false) {
                        agentSettings.importAssistantConfig(
                            order = config.order, pinned = config.pinned, hidden = config.hidden,
                            modes = config.modes, custom = config.custom,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    Toast.makeText(context, I18nR.string.hc_failed_try_again, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    fun handleTap(entry: AssistantEntry, mode: AssistantLaunchMode) {
        if (context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false) return
        when (quickAction) {
            "voice" -> onLaunch(entry, AssistantLaunchMode.Voice, false)
            "text" -> { promptText = ""; textPromptFor = entry }
            "clipboard" -> {
                val clipboard = context.getSystemService(ClipboardManager::class.java)
                val clip = runCatching {
                    // Text only: coercion can open another provider's URI and read unbounded data.
                    clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)?.text?.toString()
                }.getOrNull()
                if (clip.isNullOrBlank()) {
                    Toast.makeText(
                        context, I18nR.string.assistant_clipboard_empty, Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    onQuickSend(entry, clip, null)
                }
            }
            "photo" -> { pendingFileFor = entry; filePicker.launch("image/*") }
            "file" -> { pendingFileFor = entry; filePicker.launch("*/*") }
            else -> onLaunch(entry, mode, includeText)
        }
    }

    LaunchedEffect(Unit) {
        detected = withContext(Dispatchers.IO) {
            val customNow = agentSettings.assistantCustomPackages.first()
            AssistantDetection.detect(context, customNow) { pkg ->
                freezeManager.freezeState(pkg).name
            }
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
    LaunchedEffect(custom, loaded) {
        if (loaded) {
            detected = withContext(Dispatchers.IO) {
                AssistantDetection.detect(context, custom) { pkg ->
                    freezeManager.freezeState(pkg).name
                }
            }
        }
    }
    val filtered = if (query.isBlank()) visible else visible.filter {
        it.label.contains(query, ignoreCase = true) ||
            it.packageName.contains(query, ignoreCase = true)
    }
    val hero = filtered.firstOrNull { it.packageName == lastPackage }
    val rest = if (hero != null) filtered.filter { it.packageName != hero.packageName } else filtered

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
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = scrimAlpha))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = stringResource(I18nR.string.assistant_chooser_title),
                ) { onClose() },
        )
        val sheetShape = BottomSheetDefaults.ExpandedShape
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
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
                    .clip(CircleShape)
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
            TelosSearchBar(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(I18nR.string.assistant_search_hint),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(
                    "voice" to I18nR.string.assistant_quick_voice,
                    "text" to I18nR.string.assistant_quick_text,
                    "clipboard" to I18nR.string.assistant_quick_clipboard,
                    "photo" to I18nR.string.assistant_quick_photo,
                    "file" to I18nR.string.assistant_quick_file,
                ).forEach { (id, labelRes) ->
                    FilterChip(
                        selected = quickAction == id,
                        onClick = { quickAction = if (quickAction == id) null else id },
                        label = { Text(stringResource(labelRes), maxLines = 1) },
                    )
                }
            }
            if (quickAction != null) {
                Text(
                    stringResource(I18nR.string.assistant_quick_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (sharedText != null) {
                    item(key = "consent") {
                        Surface(
                            shape = MaterialTheme.shapes.large,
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
                if (recent.isNotEmpty() && query.isBlank()) {
                    item(key = "recent") {
                        Column {
                            Text(
                                stringResource(I18nR.string.assistant_recent),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                            )
                            recent.take(5).forEach { record ->
                                val pkg = record.substringBefore('|')
                                val at = record.substringAfter('|', "0").toLongOrNull() ?: 0L
                                val entry = visible.firstOrNull { it.packageName == pkg }
                                if (entry != null) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(role = Role.Button) {
                                                handleTap(
                                                    entry,
                                                    AssistantLaunchMode.fromId(modes[pkg]),
                                                )
                                            }
                                            .padding(horizontal = 16.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            entry.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            DateFormat.getTimeInstance(DateFormat.SHORT)
                                                .format(Date(at)),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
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
                            count = counts[hero.packageName] ?: 0,
                            isCustom = hero.packageName in custom,
                            onLaunch = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                handleTap(hero, AssistantLaunchMode.fromId(modes[hero.packageName]))
                            },
                            onRemoveCustom = { agentSettings.setAssistantCustom(hero.packageName, false) },
                            onWake = { at -> scheduleWake(context, hero, at) },
                            onProfile = { minutes ->
                                freezeSettings.setRefreezeGraceMinutes(hero.packageName, minutes)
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
                        count = counts[entry.packageName] ?: 0,
                        isCustom = entry.packageName in custom,
                        onLaunch = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            handleTap(entry, mode)
                        },
                        onRemoveCustom = { agentSettings.setAssistantCustom(entry.packageName, false) },
                        onWake = { at -> scheduleWake(context, entry, at) },
                        onProfile = { minutes ->
                            freezeSettings.setRefreezeGraceMinutes(entry.packageName, minutes)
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
                item(key = "footer-actions") {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            showAddCustom = true
                            scope.launch {
                                launchable = withContext(Dispatchers.IO) {
                                    AssistantDetection.launchableApps(context)
                                }
                            }
                        }) { Text(stringResource(I18nR.string.assistant_add_custom)) }
                        TextButton(onClick = {
                            val json = JSONObject()
                                .put("order", JSONArray(order))
                                .put("pinned", JSONArray(pinned.toList()))
                                .put("hidden", JSONArray(hidden.toList()))
                                .put("custom", JSONArray(custom.toList()))
                                .put("modes", JSONObject(modes))
                                .put("directLaunchLast", directLast)
                            val send = Intent(Intent.ACTION_SEND)
                                .setType("application/json")
                                .putExtra(Intent.EXTRA_TEXT, json.toString(2))
                            context.startActivity(Intent.createChooser(send, null))
                        }) { Text(stringResource(I18nR.string.assistant_export)) }
                        TextButton(onClick = { importPicker.launch("*/*") }) {
                            Text(stringResource(I18nR.string.assistant_import))
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(I18nR.string.preference_assistant_direct_launch),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = directLast,
                            onCheckedChange = { agentSettings.setAssistantDirectLaunchLast(it) },
                        )
                    }
                }
                item(key = "telos-search") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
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
                                            shape = MaterialTheme.shapes.large,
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

    textPromptFor?.let { entry ->
        TelosDialog(
            onDismissRequest = { textPromptFor = null },
            title = { Text(stringResource(I18nR.string.assistant_text_prompt)) },
            text = {
                OutlinedTextField(
                    value = promptText,
                    onValueChange = { promptText = it },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = promptText.isNotBlank(),
                    onClick = {
                        val text = promptText
                        textPromptFor = null
                        onQuickSend(entry, text, null)
                    },
                ) { Text(entry.label) }
            },
            dismissButton = {
                TextButton(onClick = { textPromptFor = null }) { Text("✕") }
            },
        )
    }
    if (showAddCustom) {
        var addQuery by remember { mutableStateOf("") }
        TelosDialog(
            onDismissRequest = { showAddCustom = false },
            title = { Text(stringResource(I18nR.string.assistant_add_custom)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = addQuery,
                        onValueChange = { addQuery = it },
                        placeholder = { Text(stringResource(I18nR.string.assistant_search_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        itemsIndexed(
                            launchable.filter {
                                addQuery.isBlank() ||
                                    it.label.contains(addQuery, ignoreCase = true)
                            }.take(60),
                            key = { _, it -> it.packageName },
                        ) { _, app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(role = Role.Button) {
                                        agentSettings.setAssistantCustom(app.packageName, true)
                                        showAddCustom = false
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    app.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (app.packageName in custom) {
                                    Text("✓", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddCustom = false }) { Text("✕") }
            },
        )
    }
}

private fun scheduleWake(context: android.content.Context, entry: AssistantEntry, atEpochMs: Long) {
    val scheduled = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false &&
        AssistantWakeReceiver.schedule(context, entry.packageName, atEpochMs)
    Toast.makeText(
        context,
        if (scheduled) context.getString(I18nR.string.assistant_wake_scheduled, entry.label)
        else context.getString(I18nR.string.hc_failed_try_again),
        Toast.LENGTH_SHORT,
    ).show()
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
    count: Int = 0,
    isCustom: Boolean = false,
    onLaunch: () -> Unit,
    onRemoveCustom: () -> Unit = {},
    onWake: (Long) -> Unit = {},
    onProfile: (Int) -> Unit = {},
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

    val swipeState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> onTogglePin()
                SwipeToDismissBoxValue.EndToStart -> onHide()
                SwipeToDismissBoxValue.Settled -> Unit
            }
            false
        },
    )
    SwipeToDismissBox(
        state = swipeState,
        backgroundContent = {
            val direction = swipeState.dismissDirection
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(if (hero) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.large)
                    .background(
                        if (direction == SwipeToDismissBoxValue.StartToEnd) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                    )
                    .padding(horizontal = 20.dp),
                contentAlignment = if (direction == SwipeToDismissBoxValue.StartToEnd) {
                    Alignment.CenterStart
                } else {
                    Alignment.CenterEnd
                },
            ) {
                Text(
                    stringResource(
                        if (direction == SwipeToDismissBoxValue.StartToEnd) {
                            if (pinned) I18nR.string.assistant_unpin else I18nR.string.assistant_pin
                        } else {
                            I18nR.string.assistant_hide
                        },
                    ),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    ) {
    Surface(
        shape = if (hero) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.large,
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
                    .clip(if (hero) MaterialTheme.shapes.medium else MaterialTheme.shapes.small),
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
                    if (count > 0) {
                        ChooserPill("×$count", hero)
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
                        text = { Text(stringResource(I18nR.string.assistant_wake_15)) },
                        onClick = {
                            menuOpen = false
                            onWake(System.currentTimeMillis() + 15 * 60_000L)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.assistant_wake_60)) },
                        onClick = {
                            menuOpen = false
                            onWake(System.currentTimeMillis() + 60 * 60_000L)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.assistant_wake_morning)) },
                        onClick = {
                            menuOpen = false
                            val cal = Calendar.getInstance().apply {
                                add(Calendar.DAY_OF_YEAR, 1)
                                set(Calendar.HOUR_OF_DAY, 8)
                                set(Calendar.MINUTE, 0)
                                set(Calendar.SECOND, 0)
                            }
                            onWake(cal.timeInMillis)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.assistant_profile_work)) },
                        onClick = { menuOpen = false; onProfile(120) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.assistant_profile_night)) },
                        onClick = { menuOpen = false; onProfile(480) },
                    )
                    if (isCustom) {
                        DropdownMenuItem(
                            text = { Text(stringResource(I18nR.string.assistant_remove_custom)) },
                            onClick = { menuOpen = false; onRemoveCustom() },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(I18nR.string.assistant_hide)) },
                        onClick = { menuOpen = false; onHide() },
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun ChooserPill(text: String, hero: Boolean) {
    Surface(
        shape = CircleShape,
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
