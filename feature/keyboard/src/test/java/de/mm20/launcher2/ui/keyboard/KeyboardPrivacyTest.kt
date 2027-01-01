package de.mm20.launcher2.ui.keyboard

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class KeyboardPrivacyTest {
    @Test
    fun settingsIncognitoClearsTransientStateAndNotifiesService() {
        val state = TelosKeyboardState
        val old = state.isIncognitoMode
        val previous = state.onIncognitoChanged
        var notifications = 0
        try {
            state.onIncognitoChanged = { notifications++ }
            state.updateIncognito(false)
            notifications = 0
            state.lastClipboardText = "example"
            state.lastClipboardItem = ClipboardItem(text = "example")
            state.clipboardItems = listOf(state.lastClipboardItem!!)
            TelosKeyboardBuffer.currentWordBuffer = "hello"
            TelosKeyboardBuffer.activeSuggestions.add("hello")
            state.updateIncognito(true)
            assertTrue(state.privateMode)
            assertEquals("", state.lastClipboardText)
            assertNull(state.lastClipboardItem)
            assertTrue(state.clipboardItems.isEmpty())
            assertEquals("", TelosKeyboardBuffer.currentWordBuffer)
            assertTrue(TelosKeyboardBuffer.activeSuggestions.isEmpty())
            assertEquals(1, notifications)
        } finally {
            state.onIncognitoChanged = previous
            state.updateIncognito(old)
        }
    }

    @Test
    fun removedSuggestionStaysHiddenAfterReload() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("telos_keyboard_hidden_suggestions", Context.MODE_PRIVATE)
        val old = TelosSystemSuggestions.extra
        try {
            prefs.edit().clear().commit()
            TelosKeyboardDictionary.loadHiddenSuggestions(context)
            TelosSystemSuggestions.extra = { _, _ -> listOf("hello") }
            assertTrue(TelosKeyboardDictionary.suggestions("hel", KeyboardLanguage.English).contains("hello"))
            TelosKeyboardDictionary.forgetSuggestion(context, "HELLO", KeyboardLanguage.English)
            TelosKeyboardDictionary.loadHiddenSuggestions(context)
            assertFalse(TelosKeyboardDictionary.suggestions("hel", KeyboardLanguage.English).contains("hello"))
        } finally {
            prefs.edit().clear().commit()
            TelosKeyboardDictionary.loadHiddenSuggestions(context)
            TelosSystemSuggestions.extra = old
        }
    }

    @Test
    fun greekPrefixStillPutsCommonCompletionFirst() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("telos_keyboard_hidden_suggestions", Context.MODE_PRIVATE)
        val old = TelosSystemSuggestions.extra
        try {
            prefs.edit().clear().commit()
            TelosKeyboardDictionary.loadHiddenSuggestions(context)
            TelosSystemSuggestions.extra = { _, _ -> emptyList() }
            TelosKeyboardBuffer.clear()
            for (letter in "καλ") TelosKeyboardBuffer.appendChar(letter.toString(), KeyboardLanguage.Greek)
            assertEquals("καλ", TelosKeyboardBuffer.currentWordBuffer)
            assertEquals("καλημέρα", TelosKeyboardBuffer.activeSuggestions.first())
        } finally {
            TelosKeyboardBuffer.clear()
            prefs.edit().clear().commit()
            TelosKeyboardDictionary.loadHiddenSuggestions(context)
            TelosSystemSuggestions.extra = old
        }
    }
}
