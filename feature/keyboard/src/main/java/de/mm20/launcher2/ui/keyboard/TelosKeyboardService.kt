package de.mm20.launcher2.ui.keyboard

import de.mm20.launcher2.services.speech.OfflineSttModelManager
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.EditorInfo
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.mm20.launcher2.applock.AppLockManager
import de.mm20.launcher2.keepasstl.CredentialField
import de.mm20.launcher2.keepasstl.KeepassKeyboardBridge
import de.mm20.launcher2.keepasstl.credentialField
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import de.mm20.launcher2.comms.sms.OtpDetector
import de.mm20.launcher2.i18n.R as I18nR
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.koin.android.ext.android.getKoin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import de.mm20.launcher2.preferences.ui.SearchUiSettings
import de.mm20.launcher2.preferences.ui.theme.TelosThemePrefs
import de.mm20.launcher2.ui.theme.LauncherTheme
import de.mm20.launcher2.ui.theme.style.LocalTelosTheme
import de.mm20.launcher2.ui.theme.style.resolveTelosThemeTokens
import de.mm20.launcher2.services.speech.OfflineSpeechEngine
import de.mm20.launcher2.services.speech.SpeechRecognitionResult

/**
 * INVARIANT: Auto-detect private/incognito mode for password fields, IME_FLAG_NO_PERSONALIZED_LEARNING,
 * and sensitive app packages (Bitwarden, KeePass, Tutanota, Revolut, N26, ProtonMail, MetaMask, Exodus).
 * Immediately suspend dictionary word learning and clear/disable clipboard snippet auto-preview when in private mode.
 */
class TelosKeyboardService :
    InputMethodService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val mLifecycleRegistry = LifecycleRegistry(this)
    private val mSavedStateRegistryController = SavedStateRegistryController.create(this)
    private val mViewModelStore = ViewModelStore()

    override val lifecycle: Lifecycle
        get() = mLifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = mSavedStateRegistryController.savedStateRegistry

    override val viewModelStore: ViewModelStore
        get() = mViewModelStore

    private val vault: KeepassKeyboardBridge by inject()
    private val appLock: AppLockManager by inject()
    private val otp: OtpDetector? by kotlin.lazy { getKoin().getOrNull() }
    private val offlineSttManager: OfflineSttModelManager by inject()
    private val offlineSpeechEngine: OfflineSpeechEngine by inject()
    private val searchUiSettings: SearchUiSettings by inject()
    private var otpConnection: android.view.inputmethod.InputConnection? = null
    private var otpAvailable by mutableStateOf(false)
    private var otpJob: Job? = null
    private var credentialSuggestions by mutableStateOf(KeyboardVaultSuggestions())
    private var credentialJob: Job? = null
    private var focusedCredential: FocusedCredential? = null

    private class FocusedCredential(
        val packageName: String,
        val field: CredentialField,
        val connection: android.view.inputmethod.InputConnection,
    )

    private var lastSuggestion: KeyboardWordEdit? = null

    private var composeView: ComposeView? = null
    private var pendingTopStripAccessibilityRefresh: Runnable? = null

    /**
     * A focused IME's virtual accessibility nodes can remain cached when Compose
     * replaces the toolbar with candidates without changing its measured size.
     * Invalidate the actual Compose accessibility subtree after the next frame,
     * not the editor or all windows. Do not send the words or any other text.
     */
    private fun scheduleTopStripAccessibilityRefresh(host: ComposeView) {
        if (composeView !== host || !host.isAttachedToWindow || !host.isShown) return
        val accessibility = getSystemService(AccessibilityManager::class.java) ?: return
        if (!accessibility.isEnabled || pendingTopStripAccessibilityRefresh != null) return
        val refresh = Runnable {
            pendingTopStripAccessibilityRefresh = null
            if (composeView !== host || !host.isAttachedToWindow || !host.isShown ||
                !accessibility.isEnabled ||
                !mLifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)
            ) return@Runnable
            // The public child View hosts Compose's virtual accessibility nodes;
            // sending the subtree event from there also refreshes client caches.
            val accessibilityRoot = host.getChildAt(0) ?: return@Runnable
            @Suppress("DEPRECATION")
            val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
            event.contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
            accessibilityRoot.sendAccessibilityEventUnchecked(event)
        }
        pendingTopStripAccessibilityRefresh = refresh
        host.postOnAnimation(refresh)
    }

    private fun cancelTopStripAccessibilityRefresh() {
        pendingTopStripAccessibilityRefresh?.let { composeView?.removeCallbacks(it) }
        pendingTopStripAccessibilityRefresh = null
    }
    private var floatingKeyboard by mutableStateOf(false)
    private var floatingBounds: androidx.compose.ui.geometry.Rect? = null

    private fun updateFloatingKeyboard(enabled: Boolean) {
        if (floatingKeyboard == enabled) return
        floatingKeyboard = enabled
        floatingBounds = null
        window?.window?.decorView?.requestLayout()
    }

    private fun updateFloatingBounds(bounds: androidx.compose.ui.geometry.Rect) {
        if (!floatingKeyboard || floatingBounds == bounds) return
        floatingBounds = bounds
        window?.window?.decorView?.requestLayout()
    }

    private var vaultCollector: Job? = null
    private var otpCollector: Job? = null
    private var editorVisible by mutableStateOf(false)
    private var hasSelection by mutableStateOf(false)
    private val clipboardManager get() = getSystemService(ClipboardManager::class.java)
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (editorVisible && !TelosKeyboardState.privateMode) updateClipboardSnippet()
    }

    private fun stopEditorObservers() {
        vaultCollector?.cancel()
        vaultCollector = null
        otpCollector?.cancel()
        otpCollector = null
        if (editorVisible) clipboardManager?.removePrimaryClipChangedListener(clipboardListener)
        editorVisible = false
        hasSelection = false
    }

    private fun clearEditorState() {
        val state = TelosKeyboardState
        state.editorGeneration++
        state.activeKeyPreview = null
        state.activeKeyBounds = null
        state.emojiSearchQuery = ""
        state.isShifted = false
        state.isCapsLock = false
        lastSuggestion = null
        lastObservedClipboard = emptyList()
        clearClipboardPreview()
        TelosKeyboardBuffer.clear()
    }

    private var lastObservedClipboard: List<ClipboardItem> = emptyList()

    override fun onCreate() {
        super.onCreate()
        // Compose + SavedStateRegistry require attach before restore; skipping this
        // crashes the IME the first time the system binds Telos Keyboard.
        mSavedStateRegistryController.performAttach()
        mSavedStateRegistryController.performRestore(null)
        mLifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        KeyboardImeDiagnostics.hostLifecycle = mLifecycleRegistry.currentState.name
        TelosKeyboardAppearance.load(applicationContext, applyOneHandedDefault = true)
        TelosKeyboardDictionary.loadHiddenSuggestions(applicationContext)
        TelosKeyboardState.onIncognitoChanged = ::applyPrivateMode
        // Canonical private-keyboard setting (DataStore searchBar.privateKeyboard,
        // shared with Settings > Search): mirror it into the IME state so a
        // persisted ON is honoured after restart and both toggles agree.
        TelosKeyboardState.privatePreferenceLoaded = false
        TelosKeyboardState.pendingPrivateEnable = false
        lifecycleScope.launch {
            searchUiSettings.privateKeyboard.collect { enabled ->
                val state = TelosKeyboardState
                val wasIncognito = state.isIncognitoMode
                if (enabled) state.pendingPrivateEnable = false
                state.privatePreferenceLoaded = true
                // Clears transient state and notifies applyPrivateMode on change;
                // an unchanged emission (initial load) still needs the apply.
                state.updateIncognito(enabled)
                if (wasIncognito == enabled) applyPrivateMode()
            }
        }
        TelosSystemSuggestions.extra = { input, language ->
            TelosSystemSuggestions.fromUserDictionary(applicationContext, input, language)
        }
    }

    override fun onComputeInsets(outInsets: InputMethodService.Insets) {
        super.onComputeInsets(outInsets)
        val floating = floatingBounds.takeIf { floatingKeyboard }
        if (floating != null) {
            // Leave the app full-height and pass touches outside the floating panel through.
            val height = window?.window?.decorView?.height ?: return
            outInsets.contentTopInsets = height
            outInsets.visibleTopInsets = height
            outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
            outInsets.touchableRegion.set(
                kotlin.math.floor(floating.left).toInt(),
                kotlin.math.floor(floating.top).toInt(),
                kotlin.math.ceil(floating.right).toInt(),
                kotlin.math.ceil(floating.bottom).toInt(),
            )
            return
        }
        val nav =
            androidx.core.view.ViewCompat.getRootWindowInsets(window?.window?.decorView ?: return)
                ?.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
                ?.bottom ?: 0
        outInsets.contentTopInsets = outInsets.visibleTopInsets
        outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_CONTENT
        if (nav > 0 && outInsets.contentTopInsets > nav) {
            // Keep the reported IME height above the nav bar; keys already pad with navigationBarsPadding.
        }
    }

    override fun onCreateInputView(): View {
        // onCreateInputView can be called again after a config change; LifecycleRegistry
        // throws if START/RESUME are re-entered from an already-resumed state.
        advanceLifecycleToResumed()
        KeyboardImeDiagnostics.topStrip = null
        // The window recomposer looks up owners from the IME decor, not only its input view.
        window?.window?.decorView?.let(::installViewOwners)
        cancelTopStripAccessibilityRefresh()
        composeView?.let { old ->
            old.disposeComposition()
            (old.parent as? ViewGroup)?.removeView(old)
        }
        window?.window?.let { win ->
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(win, false)
        }
        val view =
            ComposeView(this).also { host ->
                installViewOwners(host)
                host.setViewCompositionStrategy(
                    ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
                )
                val keyboardContent: @Composable () -> Unit = {
                    TelosKeyboardView(
                        onKeyTap = ::handleKeyTap,
                        onBackspace = ::handleBackspace,
                        onEnter = ::handleEnter,
                        onSpace = ::handleSpace,
                        onToggleIncognito = ::toggleIncognito,
                        onSwitchLanguage = ::switchLanguage,
                        onSelectLanguage = ::selectLanguage,
                        onPickSystemKeyboard = {
                            getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                                ?.showInputMethodPicker()
                        },
                        onSelectSuggestion = ::handleSuggestion,
                        onRemoveSuggestion = ::removeSuggestion,
                        onDeleteWord = ::handleDeleteWord,
                        floating = floatingKeyboard,
                        onFloatingChange = ::updateFloatingKeyboard,
                        onFloatingBounds = ::updateFloatingBounds,
                        onTopStripLayout = { KeyboardImeDiagnostics.topStrip = it },
                        onTopStripAccessibilityChanged = { scheduleTopStripAccessibilityRefresh(host) },
                        onOpenKeyboardSettings = {
                            runCatching {
                                startActivity(de.mm20.launcher2.applock.SettingsDeepLinkContract.virtualAppIntent(
                                    this, de.mm20.launcher2.applock.SettingsDeepLinkContract.ROUTE_KEYBOARD,
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        },
                        onPasteClipboardItem = ::handlePasteClipboardItem,
                        onStartVoiceTyping = ::startVoiceTyping,
                        onTextEditingAction = ::handleTextEditingAction,
                        onVibrate = ::vibrateKey,
                        hasEditor = editorVisible,
                        hasSelection = hasSelection,
                        onDeleteClipboardItem = ::deleteClipboardItem,
                        onToggleClipboardPin = ::toggleClipboardPin,
                        credentialStrip = {
                            KeyboardVaultStrip(credentialSuggestions, ::openVault, ::commitCredential)
                            if (otpAvailable) {
                                de.mm20.launcher2.ui.component.TelosTechPill(
                                    text = androidx.compose.ui.res.stringResource(I18nR.string.keyboard_vault_fill_otp),
                                    isSelected = true, onClick = ::commitOtp, solidSelected = true,
                                )
                            }
                        },
                    )
                }
                host.setContent {
                    LauncherTheme(
                        wallpaperGlass = false,
                        loadingContent = {
                            // LegacyNeon loading gate only: Calm tokens for the
                            // system night mode instead of default M3 schemes.
                            val fallbackTokens = resolveTelosThemeTokens(
                                TelosThemePrefs(),
                                dark = isSystemInDarkTheme(),
                            )
                            androidx.compose.runtime.CompositionLocalProvider(
                                LocalTelosTheme provides fallbackTokens,
                            ) {
                                MaterialTheme(
                                    colorScheme = fallbackTokens.colorScheme,
                                    typography = fallbackTokens.typography,
                                    shapes = fallbackTokens.shapes,
                                ) {
                                    keyboardContent()
                                }
                            }
                        },
                    ) {
                        keyboardContent()
                    }
                }
                composeView = host
            }
        return view
    }

    private fun installViewOwners(view: View) {
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        advanceLifecycleToResumed()
        clearCredentialFocus()
        stopEditorObservers()
        val editor = info ?: return
        editorVisible = true
        hasSelection = editor.initialSelStart >= 0 && editor.initialSelEnd >= 0 &&
            editor.initialSelStart != editor.initialSelEnd
        clipboardManager?.addPrimaryClipChangedListener(clipboardListener)
        if (!TelosKeyboardState.privateMode) updateClipboardSnippet()
        vaultCollector = lifecycleScope.launch { vault.revision.collect { refreshCredentials() } }
        otpCollector = otp?.let { detector ->
            lifecycleScope.launch { detector.revision.collectLatest { refreshOtp() } }
        }
        val target = editor.packageName ?: return
        if (target == packageName) return
        val uid = currentInputBinding?.uid ?: return
        if (packageManager.getPackagesForUid(uid)?.contains(target) != true) return
        val field = credentialField(editor.inputType, editor.hintText)
        val hint = editor.hintText?.toString().orEmpty() + " " + editor.privateImeOptions.orEmpty()
        if (field != CredentialField.Password && OTP_HINT.containsMatchIn(hint)) {
            otpConnection = currentInputConnection
            refreshOtp()
        }
        if (field == null) return
        val connection = currentInputConnection ?: return
        focusedCredential = FocusedCredential(target, field, connection)
        refreshCredentials()
    }

    private fun refreshOtp() {
        otpJob?.cancel()
        if (otpConnection == null) return
        otpJob = lifecycleScope.launch {
            val enabled = withContext(Dispatchers.IO) {
                getSharedPreferences("telos_ui_navigation", Context.MODE_PRIVATE)
                    .getString("keyboard_suggest_otp", "1") == "1"
            }
            val remaining = otp?.remainingMillis() ?: 0L
            otpAvailable = enabled && remaining > 0
            if (otpAvailable) {
                delay(remaining)
                otpAvailable = false
            }
        }
    }

    private fun commitOtp() {
        val connection = otpConnection ?: return
        if (!otpAvailable || currentInputConnection !== connection) return
        val code = otp?.consume() ?: return
        otpAvailable = false
        TelosKeyboardBuffer.clear()
        runCatching { connection.commitText(code, 1) }
    }

    private fun clearCredentialFocus() {
        otpJob?.cancel()
        otpConnection = null
        otpAvailable = false
        credentialJob?.cancel()
        focusedCredential = null
        credentialSuggestions = KeyboardVaultSuggestions()
    }

    private fun refreshCredentials() {
        credentialJob?.cancel()
        val focused = focusedCredential ?: return
        credentialJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    if (!vault.enabled || !vault.hasConfiguredVault() || appLock.isLocked(focused.packageName)) {
                        KeyboardVaultSuggestions()
                    } else if (!vault.isUnlocked()) {
                        KeyboardVaultSuggestions(locked = true)
                    } else {
                        KeyboardVaultSuggestions(matches = vault.suggestions(focused.packageName, focused.field))
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    KeyboardVaultSuggestions()
                }
            }
            if (focusedCredential === focused) credentialSuggestions = result
        }
    }

    private fun openVault() {
        if (focusedCredential == null || !credentialSuggestions.locked) return
        runCatching {
            startActivity(
                Intent(this, KeepassKeyboardUnlockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS),
            )
        }
    }

    private fun commitCredential(id: UUID) {
        val focused = focusedCredential ?: return
        if (credentialSuggestions.matches.none { it.id == id }) return
        credentialSuggestions = KeyboardVaultSuggestions()
        credentialJob?.cancel()
        val revision = vault.revision.value
        credentialJob = lifecycleScope.launch {
            val locked = withContext(Dispatchers.IO) {
                try {
                    appLock.isLocked(focused.packageName)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    true
                }
            }
            if (locked || vault.revision.value != revision || focusedCredential !== focused ||
                currentInputConnection !== focused.connection) return@launch
            TelosKeyboardBuffer.clear()
            runCatching {
                vault.commit(focused.packageName, focused.field, id) { text ->
                    focused.connection.commitText(text, 1)
                }
            }
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        hasSelection = editorVisible && newSelStart >= 0 && newSelEnd >= 0 &&
            newSelStart != newSelEnd
    }

    override fun onWindowShown() {
        super.onWindowShown()
        advanceLifecycleToResumed()
    }

    override fun onWindowHidden() {
        cancelTopStripAccessibilityRefresh()
        updateFloatingKeyboard(false)
        stopEditorObservers()
        clearCredentialFocus()
        stopVoiceTyping()
        clearEditorState()
        super.onWindowHidden()
        pauseHostLifecycle()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        cancelTopStripAccessibilityRefresh()
        stopEditorObservers()
        clearEditorState()
        clearCredentialFocus()
        stopVoiceTyping()
        super.onFinishInputView(finishingInput)
        // The service reuses its ComposeView and window recomposer across
        // InputConnection restarts and hide/show. ON_STOP pauses the window
        // recomposer frame clock while the same view can remain attached and
        // touchable. Stop the editor jobs above, but keep the host STARTED
        // until its composition is disposed in onDestroy.
        pauseHostLifecycle()
    }

    private fun pauseHostLifecycle() {
        if (mLifecycleRegistry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mLifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        KeyboardImeDiagnostics.hostLifecycle = mLifecycleRegistry.currentState.name
    }

    private fun advanceLifecycleToResumed() {
        if (!mLifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            mLifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        }
        if (!mLifecycleRegistry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mLifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        KeyboardImeDiagnostics.hostLifecycle = mLifecycleRegistry.currentState.name
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        clearCredentialFocus()
        super.onStartInput(attribute, restarting)
        stopEditorObservers()
        stopVoiceTyping()
        clearEditorState()
        TelosKeyboardState.currentLanguage = KeyboardLanguagePreferences.active(this)
        TelosKeyboardState.alphabetExtras = false
        TelosKeyboardState.privateEditor = true
        val info = attribute ?: return
        TelosKeyboardState.imeAction = info.imeOptions and EditorInfo.IME_MASK_ACTION
        TelosKeyboardState.keyboardMode =
            when (info.inputType and EditorInfo.TYPE_MASK_CLASS) {
                EditorInfo.TYPE_CLASS_NUMBER,
                EditorInfo.TYPE_CLASS_PHONE,
                EditorInfo.TYPE_CLASS_DATETIME -> KeyboardMode.Numbers
                else -> KeyboardMode.Letters
            }
        val isPassword =
            (info.inputType and EditorInfo.TYPE_MASK_CLASS) == EditorInfo.TYPE_CLASS_TEXT &&
                ((info.inputType and EditorInfo.TYPE_MASK_VARIATION) ==
                    EditorInfo.TYPE_TEXT_VARIATION_PASSWORD ||
                    (info.inputType and EditorInfo.TYPE_MASK_VARIATION) ==
                        EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    (info.inputType and EditorInfo.TYPE_MASK_VARIATION) ==
                        EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD)

        val noLearning = (info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0

        val numericPassword =
            (info.inputType and EditorInfo.TYPE_MASK_CLASS) == EditorInfo.TYPE_CLASS_NUMBER &&
                (info.inputType and EditorInfo.TYPE_MASK_VARIATION) ==
                    EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD

        val sensitivePackages = java.util.Arrays.asList(
            "com.x8bit.bitwarden", "org.keepassdroid", "de.tutao.tutanota",
            "com.revolut.revolut", "de.number26.android", "ch.protonmail.android",
            "io.metamask", "exodusmovement.exodus"
        )
        val isSensitiveApp = info.packageName in sensitivePackages

        TelosKeyboardState.privateEditor = isPassword || numericPassword || noLearning || isSensitiveApp
        if (TelosKeyboardState.privateMode) {
            TelosKeyboardBuffer.clear()
            clearClipboardPreview()
        }
    }

    override fun onFinishInput() {
        stopEditorObservers()
        stopVoiceTyping()
        clearCredentialFocus()
        clearEditorState()
        TelosKeyboardState.privateEditor = true
        super.onFinishInput()
    }

    private fun handleKeyTap(char: String) {
        lastSuggestion = null
        val ic = currentInputConnection ?: return
        val textToInsert =
            when {
                TelosKeyboardState.isShifted || TelosKeyboardState.isCapsLock -> char.uppercase(TelosKeyboardState.currentLanguage.locale)
                else -> char
            }
        ic.commitText(textToInsert, 1)
        if (TelosKeyboardState.privateMode) TelosKeyboardBuffer.clear()
        else TelosKeyboardBuffer.appendChar(textToInsert, TelosKeyboardState.currentLanguage)

        if (TelosKeyboardState.isShifted && !TelosKeyboardState.isCapsLock) {
            TelosKeyboardState.isShifted = false
        }
    }

    private fun handleBackspace() {
        val ic = currentInputConnection ?: return
        val undo = lastSuggestion
        lastSuggestion = null
        if (undo != null && !TelosKeyboardState.privateMode && applyWordEdit(undo.reverse())) {
            TelosKeyboardBuffer.clear()
            return
        }
        val selectedText = ic.getSelectedText(0)
        if (!selectedText.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            if (!ic.deleteSurroundingTextInCodePoints(1, 0)) {
                val tail = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
                val count = if (tail.length == 2 && Character.isSurrogatePair(tail[0], tail[1])) 2 else 1
                ic.deleteSurroundingText(count, 0)
            }
        }
        TelosKeyboardBuffer.backspace(TelosKeyboardState.currentLanguage)
    }

    private fun handleDeleteWord() {
        lastSuggestion = null
        val ic = currentInputConnection ?: return
        // Never fetch surrounding text for a private editor; fall back to normal deletion.
        if (TelosKeyboardState.privateMode || !ic.getSelectedText(0).isNullOrEmpty()) {
            handleBackspace()
            return
        }
        val tail = ic.getTextBeforeCursor(256, 0)?.toString().orEmpty()
        if (tail.isEmpty()) return
        val count = keyboardPreviousWordLength(tail)
        if (count > 0) ic.deleteSurroundingText(count, 0)
        TelosKeyboardBuffer.clear()
    }

    private fun handleEnter() {
        lastSuggestion = null
        val ic = currentInputConnection ?: return
        TelosKeyboardBuffer.clear()
        val info = currentInputEditorInfo
        val action = keyboardEditorAction(info?.actionId ?: 0, info?.imeOptions ?: 0)
        if (action != 0) {
            ic.performEditorAction(action)
        } else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
    }

    private fun handleSpace() {
        lastSuggestion = null
        // Gboard-style autocorrect on space (opt-in, off by default): replace
        // the typed word before committing the space; backspace undoes via
        // lastSuggestion like a tapped suggestion.
        val typed = TelosKeyboardBuffer.currentWordBuffer
        val corrected = TelosAutoCorrect.correctionFor(
            typed, TelosKeyboardState.currentLanguage, TelosKeyboardState.privateMode,
        )
        if (corrected != null) {
            val edit = KeyboardWordEdit.suggestion(typed, corrected)
            if (edit != null && applyWordEdit(edit)) {
                lastSuggestion = edit
                TelosKeyboardDictionary.learnWord(
                    corrected, TelosKeyboardState.currentLanguage, isIncognito = false,
                )
                // KeyboardWordEdit.suggestion already includes the trailing space.
                TelosKeyboardBuffer.clear()
                return
            }
        }
        currentInputConnection?.commitText(" ", 1)
        if (TelosKeyboardBuffer.currentWordBuffer.isNotBlank()) {
            TelosKeyboardDictionary.learnWord(
                TelosKeyboardBuffer.currentWordBuffer,
                TelosKeyboardState.currentLanguage,
                TelosKeyboardState.privateMode,
            )
        }
        TelosKeyboardBuffer.clear()
    }

    private fun applyWordEdit(edit: KeyboardWordEdit): Boolean {
        val ic = currentInputConnection ?: return false
        if (!edit.matches(ic.getTextBeforeCursor(edit.before.length, 0), !ic.getSelectedText(0).isNullOrEmpty())) {
            return false
        }
        ic.beginBatchEdit()
        try {
            if (!ic.deleteSurroundingText(edit.before.length, 0)) return false
            if (ic.commitText(edit.after, 1)) return true
            ic.commitText(edit.before, 1)
            return false
        } finally {
            ic.endBatchEdit()
        }
    }

    private fun handleSuggestion(word: String) {
        if (TelosKeyboardState.privateMode) return
        val edit = KeyboardWordEdit.suggestion(TelosKeyboardBuffer.currentWordBuffer, word) ?: return
        lastSuggestion = if (applyWordEdit(edit)) edit else null
        if (lastSuggestion != null) {
            TelosKeyboardDictionary.learnWord(word, TelosKeyboardState.currentLanguage, isIncognito = false)
        }
        TelosKeyboardBuffer.clear()
    }

    private fun removeSuggestion(word: String) {
        if (!editorVisible || TelosKeyboardState.privateMode) return
        TelosKeyboardDictionary.forgetSuggestion(applicationContext, word, TelosKeyboardState.currentLanguage)
        TelosKeyboardBuffer.updateSuggestions(TelosKeyboardState.currentLanguage)
    }

    private fun toggleIncognito() {
        val state = TelosKeyboardState
        if (!state.privatePreferenceLoaded || state.pendingPrivateEnable) return
        val next = !state.isIncognitoMode
        // Enter privacy immediately; leaving it waits for confirmed storage.
        if (next) {
            state.pendingPrivateEnable = true
            applyPrivateMode()
        }
        searchUiSettings.setPrivateKeyboard(next)
    }

    /** Also used when the canonical setting changes outside the IME. */
    private fun applyPrivateMode() {
        lastSuggestion = null
        if (TelosKeyboardState.privateMode) {
            lastObservedClipboard = emptyList()
            TelosKeyboardState.activeKeyPreview = null
            TelosKeyboardState.activeKeyBounds = null
            stopVoiceTyping()
            TelosKeyboardBuffer.clear()
            clearClipboardPreview()
        } else {
            updateClipboardSnippet()
        }
    }

    private fun switchLanguage() {
        selectLanguage(KeyboardLanguagePreferences.previous(this))
    }

    private fun selectLanguage(language: KeyboardLanguage) {
        lastSuggestion = null
        TelosKeyboardBuffer.clear()
        TelosKeyboardState.alphabetExtras = false
        TelosKeyboardState.currentLanguage = language
        KeyboardLanguagePreferences.select(this, language)
        lifecycleScope.launch {
            TelosDictionaryManager.ensureDictionary(applicationContext, language)
        }
    }

    private var voiceJob: Job? = null

    private fun startVoiceTyping() {
        lastSuggestion = null
        if (androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            TelosKeyboardMicPermissionActivity.request(this)
            return
        }

        if (TelosKeyboardState.isListeningVoice) {
            stopVoiceTyping()
            return
        }

        val language = TelosKeyboardState.currentLanguage
        val langCode = language.locale.language
        TelosKeyboardState.voiceActiveLanguage = langCode.uppercase(java.util.Locale.ROOT)

        if (offlineSttManager.isModelInstalled(langCode)) {
            TelosKeyboardState.isListeningVoice = true
            voiceJob?.cancel()
            voiceJob = lifecycleScope.launch {
                offlineSpeechEngine.results.collect { result ->
                    when (result) {
                        is SpeechRecognitionResult.Partial -> {
                            TelosKeyboardState.voicePartialText = result.text
                            currentInputConnection?.setComposingText(result.text, 1)
                        }
                        is SpeechRecognitionResult.Final -> {
                            currentInputConnection?.commitText(result.text + " ", 1)
                            TelosKeyboardState.voicePartialText = ""
                            TelosKeyboardState.isListeningVoice = false
                            stopVoiceTyping()
                        }
                        is SpeechRecognitionResult.Error -> {
                            TelosKeyboardState.isListeningVoice = false
                            TelosKeyboardState.voicePartialText = ""
                            if (!TelosKeyboardState.privateMode) {
                                android.widget.Toast.makeText(this@TelosKeyboardService, result.message, android.widget.Toast.LENGTH_SHORT).show()
                            }
                            stopVoiceTyping()
                        }
                    }
                }
            }
            lifecycleScope.launch {
                offlineSpeechEngine.startListening(langCode, TelosKeyboardState.privateMode, lifecycleScope)
            }
            return
        }

        // The system recognizer may use a remote service; private fields never use it.
        if (TelosKeyboardState.privateMode) {
            lifecycleScope.launch { offlineSttManager.downloadModel(langCode) }
            android.widget.Toast.makeText(
                this,
                getString(I18nR.string.kbui_stt_downloading, langCode),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            return
        }

        // Fallback to system SpeechRecognizer if offline model is not installed yet
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            lifecycleScope.launch {
                offlineSttManager.downloadModel(langCode)
            }
            android.widget.Toast.makeText(this, getString(I18nR.string.keyboard_stt_download_language, langCode), android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        TelosKeyboardState.isListeningVoice = true
        runCatching {
            speechRecognizer?.destroy()
            val sr = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { TelosKeyboardState.isListeningVoice = false }
                override fun onError(error: Int) {
                    TelosKeyboardState.isListeningVoice = false
                    if (!TelosKeyboardState.privateMode) {
                        android.widget.Toast.makeText(
                            this@TelosKeyboardService,
                            I18nR.string.kbui_voice_error,
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
                override fun onResults(results: Bundle?) {
                    TelosKeyboardState.isListeningVoice = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (matches != null && matches.size > 0) {
                        currentInputConnection?.commitText(matches[0] + " ", 1)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
            sr.startListening(intent)
        }.onFailure {
            TelosKeyboardState.isListeningVoice = false
        }
    }

    private fun stopVoiceTyping() {
        TelosKeyboardState.isListeningVoice = false
        TelosKeyboardState.voicePartialText = ""
        voiceJob?.cancel()
        voiceJob = null
        offlineSpeechEngine.stopListening()
        speechRecognizer?.destroy()
        speechRecognizer = null
    }

    private var speechRecognizer: SpeechRecognizer? = null

    private fun handleTextEditingAction(action: String) {
        lastSuggestion = null
        TelosKeyboardBuffer.clear()
        if (!editorVisible) return
        if (action in setOf("copy", "cut", "paste") && TelosKeyboardState.privateMode) return
        if (action in setOf("copy", "cut") && !hasSelection) return
        val ic = currentInputConnection ?: return
        fun sendNavigationKey(code: Int) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
        when (action) {
            "left" -> sendNavigationKey(KeyEvent.KEYCODE_DPAD_LEFT)
            "right" -> sendNavigationKey(KeyEvent.KEYCODE_DPAD_RIGHT)
            "up" -> sendNavigationKey(KeyEvent.KEYCODE_DPAD_UP)
            "down" -> sendNavigationKey(KeyEvent.KEYCODE_DPAD_DOWN)
            "select_all" -> ic.performContextMenuAction(android.R.id.selectAll)
            "copy" -> ic.performContextMenuAction(android.R.id.copy)
            "cut" -> ic.performContextMenuAction(android.R.id.cut)
            "paste" -> ic.performContextMenuAction(android.R.id.paste)
            "home" -> sendNavigationKey(KeyEvent.KEYCODE_MOVE_HOME)
            "end" -> sendNavigationKey(KeyEvent.KEYCODE_MOVE_END)
        }
    }

    private fun handlePasteClipboardItem(item: ClipboardItem) {
        lastSuggestion = null
        TelosKeyboardBuffer.clear()
        if (!editorVisible || TelosKeyboardState.privateMode) return
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo ?: return

        if (item.imageUri != null) {
            runCatching {
                val inputContentInfo = InputContentInfoCompat(
                    item.imageUri,
                    ClipDescription("Image", arrayOf(item.mimeType)),
                    null
                )
                val flags = InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION
                InputConnectionCompat.commitContent(ic, info, inputContentInfo, flags, null)
            }.onFailure {
                if (!item.text.isNullOrBlank()) {
                    ic.commitText(item.text, 1)
                }
            }
        } else if (!item.text.isNullOrBlank()) {
            ic.commitText(item.text, 1)
        }
    }

    private fun clearClipboardPreview() {
        TelosKeyboardState.lastClipboardText = ""
        TelosKeyboardState.lastClipboardItem = null
        TelosKeyboardState.clipboardItems = emptyList()
    }

    private fun sameClipboardContent(left: ClipboardItem, right: ClipboardItem) =
        left.text == right.text && left.imageUri == right.imageUri && left.mimeType == right.mimeType

    private fun deleteClipboardItem(item: ClipboardItem) {
        if (!editorVisible || TelosKeyboardState.privateMode) return
        val state = TelosKeyboardState
        state.clipboardItems = state.clipboardItems.filterNot { it.id == item.id }
        if (state.lastClipboardItem?.id == item.id) {
            state.lastClipboardItem = null
            state.lastClipboardText = ""
        }
    }

    private fun toggleClipboardPin(item: ClipboardItem) {
        if (!editorVisible || TelosKeyboardState.privateMode) return
        val state = TelosKeyboardState
        state.clipboardItems = state.clipboardItems.map {
            if (it.id == item.id) it.copy(isPinned = !it.isPinned) else it
        }
    }

    private fun updateClipboardSnippet() {
        if (!editorVisible || TelosKeyboardState.privateMode) return
        val state = TelosKeyboardState
        runCatching {
            val cm = clipboardManager ?: return
            val clip = cm.primaryClip
            val description = clip?.description
            val sensitive = description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true
            val incoming: List<ClipboardItem> = if (clip == null || sensitive) emptyList() else buildList {
                repeat(minOf(clip.itemCount, 20)) { index ->
                    val item = clip.getItemAt(index)
                    val value = item.text?.toString()?.takeIf { it.isNotBlank() && it.length <= 16_384 }
                    if (value != null || item.uri != null) {
                        val candidate = ClipboardItem(
                            text = value, imageUri = item.uri,
                            mimeType = description?.getMimeType(0) ?: "image/png",
                        )
                        if (none { sameClipboardContent(it, candidate) }) add(candidate)
                    }
                }
            }
            if (incoming.size == lastObservedClipboard.size &&
                incoming.zip(lastObservedClipboard).all { (left, right) -> sameClipboardContent(left, right) }
            ) return
            lastObservedClipboard = incoming
            val old = state.clipboardItems
            val latest = incoming.map { item -> old.find { sameClipboardContent(it, item) } ?: item }
            val combined = latest + old.filterNot { item -> latest.any { it.id == item.id } }
            // INVARIANT: Clipboard history is bounded, editor-session memory only.
            state.clipboardItems = (combined.filter { it.isPinned } + combined.filterNot { it.isPinned }).take(20)
            state.lastClipboardItem = latest.firstOrNull()
            state.lastClipboardText = latest.firstOrNull()?.text.orEmpty()
        }
    }

    private fun vibrateKey() {
        runCatching {
            TelosKeyboardAppearance.keySoundVolumeOrNull()?.let { volume ->
                (getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager)
                    ?.playSoundEffect(android.media.AudioManager.FX_KEYPRESS_STANDARD, volume)
            }
            val duration = TelosKeyboardAppearance.hapticDurationMs()
            if (duration <= 0L) return@runCatching
            if (Build.VERSION.SDK_INT >= 26) {
                val vibrator = if (Build.VERSION.SDK_INT >= 31) {
                    (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                        ?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                vibrator?.vibrate(
                    VibrationEffect.createOneShot(
                        duration, TelosKeyboardAppearance.hapticAmplitude(),
                    )
                )
            } else {
                @Suppress("DEPRECATION")
                (getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.vibrate(duration)
            }
        }
    }

    private companion object {
        val OTP_HINT = Regex("(?i)\\botp\\b|one.?time|verification code|sms.?code")
    }

    override fun onDestroy() {
        cancelTopStripAccessibilityRefresh()
        TelosKeyboardState.onIncognitoChanged = null
        updateFloatingKeyboard(false)
        TelosKeyboardState.privatePreferenceLoaded = false
        TelosKeyboardState.pendingPrivateEnable = false
        stopEditorObservers()
        clearEditorState()
        stopVoiceTyping()
        offlineSpeechEngine.release()
        composeView?.disposeComposition()
        composeView = null
        TelosKeyboardBuffer.clear()
        clearClipboardPreview()
        if (mLifecycleRegistry.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mLifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        }
        if (mLifecycleRegistry.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            mLifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        }
        if (
            mLifecycleRegistry.currentState != Lifecycle.State.INITIALIZED &&
                mLifecycleRegistry.currentState != Lifecycle.State.DESTROYED
        ) {
            mLifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        mViewModelStore.clear()
        KeyboardImeDiagnostics.topStrip = null
        KeyboardImeDiagnostics.hostLifecycle = mLifecycleRegistry.currentState.name
        super.onDestroy()
    }
}
