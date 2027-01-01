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
            val lines = content.lineSequence().let { lines ->
                val all = lines.dropWhile { it.isBlank() }.toList()
                if (all.firstOrNull()?.trim()?.toIntOrNull() != null) all.drop(1) else all
            }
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
            val dictionary = words.joinToString(separator = "\n", postfix = "\n")
            if (words.isEmpty()) return@runCatching
            publishKeyboardDictionary(file, dictionary)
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


/** Publish only a complete sibling file. A failed rename never overwrites the last good copy. */
internal fun publishKeyboardDictionary(
    target: File,
    content: String,
    atomicMove: (File, File) -> Unit = { source, destination ->
        java.nio.file.Files.move(
            source.toPath(), destination.toPath(),
            java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
        )
    },
    rename: (File, File) -> Boolean = File::renameTo,
) {
    require(content.isNotBlank())
    val temporary = File.createTempFile("keyboard-dictionary-", ".tmp", target.absoluteFile.parentFile)
    try {
        java.io.FileOutputStream(temporary).use { output ->
            output.write(content.toByteArray(Charsets.UTF_8))
            output.fd.sync()
        }
        try {
            atomicMove(temporary, target)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            // Same-directory rename on the Android filesystems is atomic; never copy over target.
            if (!rename(temporary, target)) throw java.io.IOException("Could not publish keyboard dictionary")
        }
    } finally {
        temporary.delete()
    }
}
