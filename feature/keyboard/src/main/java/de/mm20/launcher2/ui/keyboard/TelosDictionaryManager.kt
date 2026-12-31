package de.mm20.launcher2.ui.keyboard

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL

object TelosDictionaryManager {
    private const val BASE_URL = "https://cdn.jsdelivr.net/gh/wooorm/dictionaries@main/dictionaries"

    fun getDictionaryFile(context: Context, lang: KeyboardLanguage): File {
        val code = lang.locale.language
        val dir = File(context.filesDir, "dictionaries")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "$code.txt")
    }

    suspend fun ensureDictionary(context: Context, lang: KeyboardLanguage) = withContext(Dispatchers.IO) {
        // These are the only existing Telos dictionary downloads. Other layouts use Android
        // dictionary entries when available rather than guessing unverified URLs.
        if (lang.locale.language !in setOf("el", "en")) return@withContext
        val file = getDictionaryFile(context, lang)
        if (file.exists() && file.length() > 0) {
            TelosKeyboardDictionary.loadDownloadedDictionary(lang, file)
            return@withContext
        }
        val code = lang.locale.language
        val dicUrl = "$BASE_URL/$code/index.dic"
        runCatching {
            val connection = URL(dicUrl).openConnection().apply {
                connectTimeout = 15_000
                readTimeout = 30_000
            }
            val content = connection.getInputStream().bufferedReader(Charsets.UTF_8).use { it.readText() }
            val lines = content.lines()
            val words = java.util.LinkedHashSet<String>()
            var i = 0
            while (i < lines.size) {
                val line = lines[i]
                val word = line.split('/')[0].trim()
                if (word.length in 2..28 && !word.startsWith("#")) {
                    words.add(word)
                }
                i++
            }
            val sb = StringBuilder()
            var j = 0
            while (j < words.size) {
                sb.append(words[j]).append("\n")
                j++
            }
            // Atomic publish: a partial download must not look like a valid dictionary.
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(sb.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
            TelosKeyboardDictionary.loadDownloadedDictionary(lang, file)
        }
    }

    suspend fun removeDictionary(context: Context, lang: KeyboardLanguage) = withContext(Dispatchers.IO) {
        val file = getDictionaryFile(context, lang)
        if (file.exists()) {
            file.delete()
        }
        TelosKeyboardDictionary.unloadDownloadedDictionary(lang)
    }
}
