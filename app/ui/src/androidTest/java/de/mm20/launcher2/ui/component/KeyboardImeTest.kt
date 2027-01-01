package de.mm20.launcher2.ui.component

import android.content.ComponentName
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import de.mm20.launcher2.database.databaseModule
import de.mm20.launcher2.preferences.preferencesModule
import de.mm20.launcher2.themes.themesModule
import de.mm20.launcher2.ui.keyboard.*
import org.junit.Assert.*
import org.junit.Test
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin

/** Select and bind the production IME, show its actual window and type through InputConnection. */
class KeyboardImeTest {
    @Test
    fun firstImeWindowOpensAndTypesAgainAfterHideAndShow() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val automation = instrumentation.uiAutomation
        val context = instrumentation.targetContext
        // UiAutomation uses Runtime.exec, not a shell: quotes would become part of the IME ID.
        fun argument(value: String): String {
            require(value.isNotEmpty() && value.none { it.isWhitespace() || it == '\u0000' })
            return value
        }
        fun shell(command: String) =
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
                .bufferedReader()
                .use { it.readText().trim() }
        // Compose exposes virtual accessibility children, not provider text-search results.
        fun findKey(root: android.view.accessibility.AccessibilityNodeInfo?, label: String): Rect? {
            val nodes = java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>()
            root?.let(nodes::add)
            var visited = 0
            while (nodes.isNotEmpty() && visited++ < 512) {
                val node = nodes.removeFirst()
                // AccessibilityNodeInfo is a snapshot; refresh the actual virtual
                // node before querying its labels/children instead of reusing
                // the previous toolbar's cached hierarchy. A removed node must
                // not remain a valid tap target.
                if (!node.refresh()) continue
                if (
                    node.text?.toString() == label || node.contentDescription?.toString() == label
                ) {
                    val bounds = Rect().also(node::getBoundsInScreen)
                    if (node.isVisibleToUser && !bounds.isEmpty) return bounds
                }
                for (index in 0 until node.childCount) node.getChild(index)?.let(nodes::add)
            }
            return null
        }
        val ime = ComponentName(context, TelosKeyboardService::class.java).flattenToShortString()
        val previous = shell("settings get secure default_input_method")
        val hardwareSetting = shell("settings get secure show_ime_with_hard_keyboard")
        val ownedKoin = GlobalContext.getOrNull() == null
        if (ownedKoin)
            startKoin {
                androidContext(context.applicationContext)
                modules(
                    preferencesModule,
                    databaseModule,
                    themesModule,
                    de.mm20.launcher2.keepasstl.keepassKeyboardModule,
                    keyboardModule,
                )
            }
        TelosKeyboardState.currentLanguage = KeyboardLanguage.Greek
        TelosKeyboardState.isShifted = false
        TelosKeyboardState.isCapsLock = false
        val oldInfo = automation.serviceInfo
        val oldFlags = oldInfo.flags
        oldInfo.flags =
            oldFlags or
                android.accessibilityservice.AccessibilityServiceInfo
                    .FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        automation.serviceInfo = oldInfo
        var scenario: ActivityScenario<ComponentActivity>? = null
        val isEmulator = shell("getprop ro.boot.qemu").trim() == "1" ||
            shell("getprop ro.kernel.qemu").trim() == "1"
        var closedPixelLauncherAnr = false
        try {
            shell("input keyevent KEYCODE_WAKEUP")
            shell("wm dismiss-keyguard")
            val registered = shell("ime list -a -s")
            assertTrue(
                "Production IME is missing from the test APK: $registered",
                registered.lines().any { it.trim() == ime },
            )
            val enabled = shell("ime enable ${argument(ime)}")
            val selected = shell("ime set ${argument(ime)}")
            assertEquals(
                "$enabled; $selected",
                ime,
                shell("settings get secure default_input_method"),
            )
            shell("settings put secure show_ime_with_hard_keyboard 1")
            val active = ActivityScenario.launch(ComponentActivity::class.java)
            scenario = active
            lateinit var editor: EditText
            active.onActivity { activity ->
                editor =
                    EditText(activity).apply {
                        inputType = android.text.InputType.TYPE_CLASS_TEXT
                        showSoftInputOnFocus = true
                    }
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.setContentView(editor)
                activity.window.setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                )
                editor.requestFocus()
                editor.post {
                    activity
                        .getSystemService(InputMethodManager::class.java)
                        .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT)
                }
            }
            fun tapKey(label: String) {
                val until = SystemClock.uptimeMillis() + 15000
                var bounds: Rect? = null
                var nextShow = 0L
                while (bounds == null && SystemClock.uptimeMillis() < until) {
                    if (SystemClock.uptimeMillis() >= nextShow) {
                        active.onActivity { activity ->
                            editor.requestFocus()
                            activity
                                .getSystemService(InputMethodManager::class.java)
                                .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT)
                        }
                        nextShow = SystemClock.uptimeMillis() + 500
                    }
                    val windows = automation.windows
                    if (isEmulator && !closedPixelLauncherAnr && windows.any {
                            it.type == AccessibilityWindowInfo.TYPE_SYSTEM &&
                                it.title?.toString() == "Pixel Launcher isn't responding"
                        }) {
                        // Only the emulator's unrelated home-app ANR; do not hide Telos failures.
                        shell("am force-stop com.google.android.apps.nexuslauncher")
                        closedPixelLauncherAnr = true
                        nextShow = 0L
                        SystemClock.sleep(100)
                        continue
                    }
                    for (window in windows) {
                        if (window.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
                        findKey(window.root, label)?.let { bounds = it }
                    }
                    if (bounds == null) SystemClock.sleep(100)
                }
                val target = requireNotNull(bounds) { "Production IME did not show key $label" }
                val downTime = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event =
                        MotionEvent.obtain(
                            downTime,
                            SystemClock.uptimeMillis(),
                            action,
                            target.exactCenterX(),
                            target.exactCenterY(),
                            0,
                        )
                    event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                    try {
                        assertTrue(automation.injectInputEvent(event, true))
                    } finally {
                        event.recycle()
                    }
                    SystemClock.sleep(30)
                }
                instrumentation.waitForIdleSync()
            }
            fun awaitTopStrip(content: String, minCandidates: Int = 0) {
                val deadline = SystemClock.uptimeMillis() + 5000
                var layout: KeyboardTopStripLayout? = null
                while (SystemClock.uptimeMillis() < deadline) {
                    layout = KeyboardImeDiagnostics.topStrip
                    val rendered = layout
                    if (rendered != null && rendered.content == content &&
                        rendered.candidateCount >= minCandidates &&
                        rendered.boundsInWindow.width > 0 && rendered.boundsInWindow.height > 0 &&
                        KeyboardImeDiagnostics.hostLifecycle in setOf("STARTED", "RESUMED")) {
                        return
                    }
                    SystemClock.sleep(50)
                }
                fail("IME did not compose a measured $content strip: layout=$layout hostLifecycle=${KeyboardImeDiagnostics.hostLifecycle}")
            }

            fun awaitText(expected: String) {
                val deadline = SystemClock.uptimeMillis() + 5000
                var actual = ""
                while (SystemClock.uptimeMillis() < deadline) {
                    active.onActivity { actual = editor.text.toString() }
                    if (actual == expected) return
                    SystemClock.sleep(50)
                }
                assertEquals(expected, actual)
            }
            tapKey("α")
            awaitText("α")
            active.onActivity { activity ->
                activity
                    .getSystemService(InputMethodManager::class.java)
                    .hideSoftInputFromWindow(editor.windowToken, 0)
            }
            SystemClock.sleep(300)
            active.onActivity { activity ->
                activity
                    .getSystemService(InputMethodManager::class.java)
                    .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT)
            }
            tapKey("σ")
            awaitText("ασ")

            active.onActivity { activity ->
                editor.setText("")
                activity.getSystemService(InputMethodManager::class.java).restartInput(editor)
            }
            tapKey("κ")
            tapKey("α")
            tapKey("λ")
            awaitText("καλ")
            // Prove the actual IME re-rendered after hide/show and InputConnection
            // restart, not merely that the dictionary generated candidates.
            awaitTopStrip("candidates", minCandidates = 1)
            tapKey("καλημέρα")
            awaitText("καλημέρα ")
            tapKey("⌫")
            awaitText("καλ")
        } catch (failure: Throwable) {
            val crashes = shell("logcat -d -b crash -t 60")
            val state =
                shell("dumpsys input_method")
                    .lineSequence()
                    .filter { line ->
                        listOf(
                                "mCurMethod",
                                "mInputShown",
                                "mShowRequested",
                                "mInputView",
                                "mWindow",
                                "mShowInput",
                                "mInputStarted",
                                "mInputEditorInfo",
                                "mServed",
                                "mCurClient",
                                "mCurFocused",
                                "mImeWindow",
                                "mFocusedWindow",
                            )
                            .any(line::contains)
                    }
                    .joinToString("\n")
            // Diagnostics are for this synthetic test editor only. Keep the
            // real physical tap assertion, but distinguish absent predictions
            // from accessibility/layout omissions in the next CI failure.
            fun imeLabels(root: android.view.accessibility.AccessibilityNodeInfo?): String {
                val nodes = java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>()
                root?.let(nodes::add)
                val labels = mutableListOf<String>()
                var visited = 0
                while (nodes.isNotEmpty() && visited++ < 512) {
                    val node = nodes.removeFirst()
                    if (node.isVisibleToUser) {
                        val label = node.contentDescription?.toString() ?: node.text?.toString()
                        if (!label.isNullOrBlank()) {
                            val bounds = Rect().also(node::getBoundsInScreen)
                            labels += "$label@$bounds"
                        }
                    }
                    for (index in 0 until node.childCount) node.getChild(index)?.let(nodes::add)
                }
                return labels.joinToString(" | ")
            }
            val windows =
                automation.windows.joinToString("\n") { window ->
                    val root = window.root
                    val labels = if (window.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) imeLabels(root) else ""
                    "window type=${window.type} title=${window.title} children=${root?.childCount} alpha=${findKey(root, "α")} q=${findKey(root, "q")} labels=$labels"
                }
            var predictions = ""
            instrumentation.runOnMainSync {
                predictions = "mode=${TelosKeyboardState.keyboardMode} private=${TelosKeyboardState.privateMode} suggestionsEnabled=${TelosKeyboardAppearance.suggestionsEnabled} buffer=${TelosKeyboardBuffer.currentWordBuffer} candidates=${TelosKeyboardBuffer.activeSuggestions.toList()}"
            }
            val render = "hostLifecycle=${KeyboardImeDiagnostics.hostLifecycle} topStrip=${KeyboardImeDiagnostics.topStrip}"
            throw AssertionError(
                "${failure.message}\nPredictions: $predictions\nRender: $render\nIME state:\n$state\nWindows:\n$windows\nIME crash diagnostics:\n$crashes",
                failure,
            )
        } finally {
            scenario?.close()
            if (previous.isNotBlank() && previous != "null" && previous != ime)
                shell("ime set ${argument(previous)}")
            if (previous != ime) shell("ime disable ${argument(ime)}")
            if (hardwareSetting == "null")
                shell("settings delete secure show_ime_with_hard_keyboard")
            else
                shell(
                    "settings put secure show_ime_with_hard_keyboard ${argument(hardwareSetting)}"
                )
            val info = automation.serviceInfo
            info.flags = oldFlags
            automation.serviceInfo = info
            instrumentation.waitForIdleSync()
            if (ownedKoin) stopKoin()
        }
    }
}
