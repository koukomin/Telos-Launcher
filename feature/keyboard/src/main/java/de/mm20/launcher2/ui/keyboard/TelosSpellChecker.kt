package de.mm20.launcher2.ui.keyboard

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.mm20.launcher2.search.GreekFold
import java.io.File
import java.text.Normalizer

object TelosSystemSuggestions {
    @Volatile var extra: (String, KeyboardLanguage) -> List<String> = { _, _ -> emptyList() }

    fun current(input: String, lang: KeyboardLanguage): List<String> =
        runCatching { extra(input, lang) }.getOrDefault(emptyList())

    fun fromUserDictionary(context: android.content.Context, prefix: String, language: KeyboardLanguage): List<String> {
        if (prefix.length < 2) return emptyList()
        return runCatching {
            val uri = android.provider.UserDictionary.Words.CONTENT_URI
            context.contentResolver.query(
                uri,
                arrayOf(android.provider.UserDictionary.Words.WORD),
                "${android.provider.UserDictionary.Words.WORD} LIKE ? AND " +
                    "(${android.provider.UserDictionary.Words.LOCALE} IS NULL OR " +
                    "${android.provider.UserDictionary.Words.LOCALE} = ? OR ${android.provider.UserDictionary.Words.LOCALE} LIKE ?)",
                arrayOf("$prefix%", language.locale.toString(), "${language.locale.language}%"),
                null,
            )?.use { cursor ->
                val col = cursor.getColumnIndex(android.provider.UserDictionary.Words.WORD)
                if (col < 0) return@use emptyList()
                buildList {
                    while (cursor.moveToNext() && size < 5) add(cursor.getString(col))
                }
            }.orEmpty()
        }.getOrDefault(emptyList())
    }
}

object TelosKeyboardDictionary {
    private val greekWords = listOf(
        "καλημέρα", "καλησπέρα", "καληνύχτα", "γεια", "ευχαριστώ", "παρακαλώ", "ναι", "όχι",
        "σήμερα", "αύριο", "χθες", "σπίτι", "εργασία", "δουλειά", "τηλέφωνο", "μήνυμα", "κλήση",
        "σύστημα", "εφαρμογή", "ελληνικά", "τηλεόραση", "ραδιόφωνο", "μουσική", "βίντεο", "αρχείο",
        "σημείωση", "ημερολόγιο", "λήψεις", "δίκτυο", "καιρός", "ρολόι", "φακός", "υπολογιστής",
        "τι κάνεις", "όλα καλά", "εντάξει", "συγγνώμη", "παρακαλώ πολύ", "πολύ καλά", "καλή συνέχεια"
    )

    private val englishWords = listOf(
        "hello", "thanks", "thank you", "please", "yes", "no", "today", "tomorrow", "yesterday",
        "home", "work", "phone", "message", "call", "system", "app", "application", "keyboard",
        "television", "radio", "music", "video", "file", "note", "calendar", "downloads", "network",
        "weather", "clock", "flashlight", "calculator", "how are you", "sounds good", "okay", "sorry"
    )

    private val downloadedWords = java.util.concurrent.ConcurrentHashMap<KeyboardLanguage, List<String>>()
    private val learnedWords = mutableMapOf<String, MutableSet<String>>()
    private val hiddenWords = mutableMapOf<String, Set<String>>()
    private const val HIDDEN_PREFS = "telos_keyboard_hidden_suggestions"

    private fun fold(word: String, lang: KeyboardLanguage): String {
        val lower = word.lowercase(lang.locale)
        return if (lang == KeyboardLanguage.Greek) GreekFold.fold(lower)
        else Normalizer.normalize(lower, Normalizer.Form.NFC)
    }

    fun loadHiddenSuggestions(context: android.content.Context) {
        val prefs = context.getSharedPreferences(HIDDEN_PREFS, android.content.Context.MODE_PRIVATE)
        hiddenWords.clear()
        for (language in KeyboardLanguage.entries) {
            hiddenWords[language.tag] = prefs.getStringSet(language.tag, emptySet()).orEmpty().toSet()
        }
    }

    /** Hide this candidate from all Telos sources without modifying Android's shared dictionary. */
    fun forgetSuggestion(context: android.content.Context, word: String, lang: KeyboardLanguage) {
        val key = fold(word.trim(), lang)
        if (key.isEmpty()) return
        learnedWords[lang.tag]?.removeAll { fold(it, lang) == key }
        val updated = hiddenWords[lang.tag].orEmpty() + key
        hiddenWords[lang.tag] = updated
        context.getSharedPreferences(HIDDEN_PREFS, android.content.Context.MODE_PRIVATE)
            .edit().putStringSet(lang.tag, updated).apply()
    }

    fun loadDownloadedDictionary(lang: KeyboardLanguage, file: File) {
        runCatching {
            val lines = java.util.ArrayList<String>()
            val br = java.io.BufferedReader(java.io.FileReader(file))
            var line: String? = br.readLine()
            while (line != null) {
                if (line.trim().length > 0) lines.add(line.trim())
                line = br.readLine()
            }
            br.close()
            downloadedWords.put(lang, lines)
        }
    }

    fun unloadDownloadedDictionary(lang: KeyboardLanguage) {
        downloadedWords.remove(lang)
    }

    fun suggestions(input: String, lang: KeyboardLanguage, privateMode: Boolean = false): List<String> {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return emptyList()
        val foldedInput = fold(trimmed, lang)

        val staticPool = when (lang.locale.language) {
            "el" -> greekWords
            "en" -> englishWords
            else -> emptyList()
        }
        val downloaded = downloadedWords[lang] ?: emptyList()
        val pool = staticPool + downloaded + if (privateMode) emptyList() else learnedWords[lang.tag].orEmpty()

        val system = if (privateMode) emptyList() else TelosSystemSuggestions.current(trimmed, lang)
        val exactPrefixes = pool.filter {
            fold(it, lang).startsWith(foldedInput)
        }

        val fuzzyMatches = if (exactPrefixes.size < 3) {
            pool.filter {
                fold(it, lang).contains(foldedInput) && it !in exactPrefixes
            }
        } else emptyList()

        return listOf(system, exactPrefixes, fuzzyMatches).flatten()
            .filterNot { fold(it, lang) in hiddenWords[lang.tag].orEmpty() }.distinct().take(5)
    }

    fun learnWord(word: String, lang: KeyboardLanguage, isIncognito: Boolean) {
        if (isIncognito || word.isBlank() || word.length < 3) return
        learnedWords.getOrPut(lang.tag) { mutableSetOf() }.add(word.trim())
    }
}

object TelosKeyboardBuffer {
    var currentWordBuffer by mutableStateOf("")
    val activeSuggestions = mutableStateListOf<String>()

    fun appendChar(char: String, lang: KeyboardLanguage) {
        if (char.none(Char::isLetter) && char.none { Character.getType(it) in setOf(
            Character.NON_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
        ) }) {
            clear()
            return
        }
        currentWordBuffer += char
        updateSuggestions(lang)
    }

    fun backspace(lang: KeyboardLanguage) {
        if (currentWordBuffer.length > 0) {
            currentWordBuffer = (currentWordBuffer as java.lang.String).substring(0, currentWordBuffer.length - 1)
            updateSuggestions(lang)
        }
    }

    fun clear() {
        currentWordBuffer = ""
        activeSuggestions.clear()
    }

    fun updateSuggestions(lang: KeyboardLanguage) {
        activeSuggestions.clear()
        if (currentWordBuffer.length > 0) {
            activeSuggestions.addAll(TelosKeyboardDictionary.suggestions(currentWordBuffer, lang))
        }
    }
}
