package de.mm20.launcher2.ui.keyboard

import android.net.Uri
import android.view.inputmethod.EditorInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class KeyboardMode {
    Letters,
    Numbers,
    Symbols,
    Emojis,
    Clipboard,
    TextEditing,
    Numpad,
    Layout,
}

enum class OneHandedSide {
    Off,
    Left,
    Right,
}

data class ClipboardItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val text: String? = null,
    val imageUri: Uri? = null,
    val mimeType: String = "image/png",
    val timestamp: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false
)

/**
 * What the real IME actually composed and measured, distinct from the
 * prediction buffer. No editor text, candidate strings, clipboard content,
 * or package names are retained.
 */
data class KeyboardTopStripLayout(
    val content: String,
    val candidateCount: Int,
    val toolsPinned: Boolean,
    val editorGeneration: Int,
    val boundsInWindow: androidx.compose.ui.geometry.Rect,
)

object KeyboardImeDiagnostics {
    @Volatile
    var topStrip: KeyboardTopStripLayout? = null
        internal set
    @Volatile
    var hostLifecycle: String = "not created"
        internal set
}

object TelosKeyboardState {
    var isIncognitoMode by mutableStateOf(false)
        private set
    internal var onIncognitoChanged: (() -> Unit)? = null

    /** Both the settings switch and IME toolbar use the same privacy boundary. */
    fun updateIncognito(enabled: Boolean) {
        if (isIncognitoMode == enabled) return
        isIncognitoMode = enabled
        if (privateMode) {
            activeKeyPreview = null
            activeKeyBounds = null
            lastClipboardText = ""
            lastClipboardItem = null
            clipboardItems = emptyList()
            emojiSearchQuery = ""
            TelosKeyboardBuffer.clear()
        }
        onIncognitoChanged?.invoke()
    }
    internal var privateEditor by mutableStateOf(false)
    val privateMode: Boolean
        get() = isIncognitoMode || privateEditor

    var currentLanguage by mutableStateOf(KeyboardLanguage.Greek)
    var alphabetExtras by mutableStateOf(false)
    var keyboardMode by mutableStateOf(KeyboardMode.Letters)
    var isShifted by mutableStateOf(false)
    var isCapsLock by mutableStateOf(false)
    var lastClipboardText by mutableStateOf("")

    var clipboardItems by mutableStateOf<List<ClipboardItem>>(kotlin.collections.emptyList())
    var lastClipboardItem by mutableStateOf<ClipboardItem?>(null)

    var imeAction by mutableIntStateOf(EditorInfo.IME_ACTION_UNSPECIFIED)
    internal var editorGeneration by mutableIntStateOf(0)
    internal var activeKeyBounds by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    var activeKeyPreview by mutableStateOf<String?>(null)
    /** Bumped per key press so the preview timer restarts even for a repeated key. */
    var activeKeyPreviewNonce by mutableIntStateOf(0)

    var oneHandedSide by mutableStateOf(OneHandedSide.Off)
    var emojiSearchQuery by mutableStateOf("")
    var isListeningVoice by mutableStateOf(false)
    var voiceActiveLanguage by mutableStateOf("el")
    var voicePartialText by mutableStateOf("")
}
