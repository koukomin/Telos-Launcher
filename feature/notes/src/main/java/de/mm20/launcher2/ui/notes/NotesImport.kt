package de.mm20.launcher2.ui.notes

import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.util.zip.ZipInputStream

/**
 * Reads notes from the exports of other apps: Google Keep (Takeout, .json or the .zip), Evernote (.enex),
 * Markdown and text files (Obsidian, Notion export, Joplin export, Standard Notes ...) and zip archives
 * of those.
 */
object NotesImport {

    fun read(context: Context, uris: List<Uri>): List<Note> {
        val out = mutableListOf<Note>()
        val budget = ImportBudget()
        if (uris.size > MAX_URIS) throw ImportLimitExceeded()
        for (uri in uris) {
            if (budget.exhausted) throw ImportLimitExceeded()
            val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment.orEmpty()
            val input = context.contentResolver.openInputStream(uri) ?: continue
            input.use {
                if (name.endsWith(".zip", true)) {
                    out += readArchive(it, budget)
                } else {
                    out += readEntry(name, it, budget)
                }
            }
        }
        return out
    }

    /** Stop the entire import on a limit, before any notes are saved. An
     * oversized ZIP member must never reach getNextEntry(), which would drain
     * its remaining decompressed bytes (unbounded work) before moving on. */
    internal fun readArchive(input: java.io.InputStream, budget: ImportBudget): List<Note> {
        val out = mutableListOf<Note>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                budget.claimEntry()
                // Archive names are never filesystem destinations; normalize and
                // reject traversal/absolute member names before deriving titles.
                val name = entry.name.replace('\\', '/')
                val path = java.nio.file.Paths.get(name).normalize()
                require(!path.isAbsolute && !path.startsWith("..") && !Regex("^[A-Za-z]:").containsMatchIn(name) &&
                    name.split('/').none { it == ".." }) { "Invalid archive member name" }
                if (entry.isDirectory) {
                    // Even malformed directory entries can contain compressed data.
                    val b = readLimited(zip, 0) ?: throw ImportLimitExceeded()
                    check(b.isEmpty())
                } else {
                    out += readEntry(path.fileName.toString(), zip, budget)
                }
            }
        }
        return out
    }

    private fun readEntry(name: String, input: java.io.InputStream, budget: ImportBudget): List<Note> {
        if (budget.exhausted) throw ImportLimitExceeded()
        val cap = minOf(MAX_FILE_BYTES.toLong(), budget.remainingBytes).toInt()
        val bytes = readLimited(input, cap) ?: throw ImportLimitExceeded()
        if (!budget.tryConsume(bytes.size)) throw ImportLimitExceeded()
        return budget.takeNotes(readFile(name, bytes.toString(Charsets.UTF_8), budget.remainingNotes))
    }

    internal class ImportLimitExceeded : IllegalStateException("Note import limit exceeded")

    private const val MAX_FILE_BYTES = 32 * 1024 * 1024
    internal const val MAX_TOTAL_BYTES = 128L * 1024 * 1024
    internal const val MAX_NOTES = 10_000
    private const val MAX_URIS = 100
    private const val MAX_ZIP_ENTRIES = 20_000

    /** Total bytes/notes an import may retain, across all files and zip entries. */
    internal class ImportBudget(
        maxBytes: Long = MAX_TOTAL_BYTES,
        maxNotes: Int = MAX_NOTES,
        maxEntries: Int = MAX_ZIP_ENTRIES,
    ) {
        var remainingBytes: Long = maxBytes
            private set
        var remainingNotes: Int = maxNotes
            private set
        private var remainingEntries = maxEntries

        fun claimEntry() {
            if (remainingEntries <= 0) throw ImportLimitExceeded()
            remainingEntries--
        }

        val exhausted: Boolean
            get() = remainingBytes <= 0 || remainingNotes <= 0

        fun tryConsume(bytes: Int): Boolean {
            if (bytes < 0 || bytes > remainingBytes || remainingNotes <= 0) return false
            remainingBytes -= bytes
            return true
        }

        fun takeNotes(notes: List<Note>): List<Note> {
            val taken = notes.take(remainingNotes.coerceAtLeast(0))
            remainingNotes -= taken.size
            return taken
        }
    }

    /** All bytes of [input], or null if there are more than [max] (protects against huge files and zip bombs). */
    fun readLimited(input: java.io.InputStream, max: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val r = input.read(buf)
            if (r < 0) break
            if (out.size() + r > max) return null
            out.write(buf, 0, r)
        }
        return out.toByteArray()
    }

    fun readFile(name: String, text: String, maxNotes: Int = MAX_NOTES): List<Note> = try {
        when {
            name.endsWith(".json", true) -> listOfNotNull(keep(text))
            name.endsWith(".enex", true) -> enex(text, maxNotes)
            name.endsWith(".md", true) || name.endsWith(".markdown", true) || name.endsWith(".txt", true) ->
                listOf(parseMarkdown(name.substringBeforeLast('.'), text))
            else -> emptyList()
        }
    } catch (e: ImportLimitExceeded) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    /** Markdown with an optional front matter block (`title`, `pinned`, `tags`). */
    fun parseMarkdown(fallbackTitle: String, text: String): Note {
        var body = text.replace("\r\n", "\n")
        var title = fallbackTitle
        var pinned = false
        val labels = mutableListOf<String>()
        if (body.startsWith("---\n")) {
            val end = body.indexOf("\n---", 3)
            if (end > 0) {
                body.substring(minOf(4, end), end).lines().forEach { l ->
                    val k = l.substringBefore(':').trim()
                    val v = l.substringAfter(':', "").trim()
                    when (k) {
                        "title" -> if (v.isNotEmpty()) title = v.trim('"')
                        "pinned" -> pinned = v == "true"
                        "tags", "labels" -> labels += v.trim('[', ']').split(',').map { it.trim().trim('"', '#') }.filter { it.isNotEmpty() }
                    }
                }
                body = body.substring(end + 4).trimStart('\n')
            }
        }
        return Note(title = title, body = body, pinned = pinned, labels = labels)
    }

    private fun keep(text: String): Note? {
        val o = JSONObject(text)
        if (!o.has("textContent") && !o.has("listContent")) return null
        val body = StringBuilder(o.optString("textContent"))
        o.optJSONArray("listContent")?.let { a ->
            for (i in 0 until a.length()) {
                val item = a.getJSONObject(i)
                body.append(if (item.optBoolean("isChecked")) "- [x] " else "- [ ] ").append(item.optString("text")).append('\n')
            }
        }
        val labels = o.optJSONArray("labels")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).optString("name") } }.orEmpty()
        val color = when (o.optString("color")) {
            "RED" -> 1; "ORANGE" -> 2; "YELLOW" -> 3; "GREEN" -> 4; "TEAL" -> 5; "BLUE" -> 6
            "CERULEAN" -> 7; "PURPLE" -> 8; "PINK" -> 9; else -> 0
        }
        val created = o.optLong("createdTimestampUsec") / 1000
        val edited = o.optLong("userEditedTimestampUsec") / 1000
        return Note(
            title = o.optString("title"), body = body.toString().trimEnd(), color = color,
            pinned = o.optBoolean("isPinned"), archived = o.optBoolean("isArchived"), trashed = o.optBoolean("isTrashed"),
            labels = labels, createdAt = if (created > 0) created else System.currentTimeMillis(),
            modifiedAt = if (edited > 0) edited else System.currentTimeMillis(),
        )
    }

    private fun enex(text: String, maxNotes: Int): List<Note> {
        val notes = mutableListOf<Note>()
        Regex("<note>(.*?)</note>", RegexOption.DOT_MATCHES_ALL).findAll(text).forEach { m ->
            if (notes.size >= maxNotes) throw ImportLimitExceeded()
            val s = m.groupValues[1]
            val title = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL).find(s)?.groupValues?.get(1).orEmpty()
            val content = Regex("<content>\\s*<!\\[CDATA\\[(.*?)]]>\\s*</content>", RegexOption.DOT_MATCHES_ALL).find(s)?.groupValues?.get(1).orEmpty()
            val plain = content.replace(Regex("<br\\s*/?>|</div>|</p>|</li>"), "\n").replace(Regex("<[^>]+>"), "")
                .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace(Regex("\n{3,}"), "\n\n").trim()
            val tags = Regex("<tag>(.*?)</tag>").findAll(s).map { it.groupValues[1] }.toList()
            notes += Note(title = title.trim(), body = plain, labels = tags)
        }
        return notes
    }

    /** Markdown with front matter, the file format used by the folder sync. */
    fun toMarkdown(n: Note): String = buildString {
        append("---\n")
        append("title: \"").append(n.title.replace("\"", "'").replace('\n', ' ').replace('\r', ' ')).append("\"\n")
        if (n.pinned) append("pinned: true\n")
        if (n.labels.isNotEmpty()) append("tags: [").append(n.labels.joinToString(", ")).append("]\n")
        append("---\n")
        append(n.body)
        if (!n.body.endsWith("\n")) append('\n')
    }
}
