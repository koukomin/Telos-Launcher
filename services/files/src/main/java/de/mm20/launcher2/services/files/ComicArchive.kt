package de.mm20.launcher2.services.files

import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.Locale

/** Pages of a comic archive (CBZ zip, CBR rar, CBT tar, CB7 7z), as files in [outDir]. */
object ComicArchive {
    private val images = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "jxl")

    fun isComic(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("cbz", "cbr", "cbt", "cb7")

    /** First image of a comic, for Files thumbnails, without unpacking the whole archive. */
    fun firstImageBytes(file: File, name: String, maxBytes: Int): ByteArray? = runCatching {
        when (name.substringAfterLast('.', "").lowercase()) {
            "cbz" -> zipFirst(file, maxBytes)
            "cbr" -> rarFirst(file, maxBytes)
            "cbt" -> tarFirst(file, maxBytes)
            "cb7" -> sevenFirst(file, maxBytes)
            else -> null
        }
    }.getOrNull()

    fun extract(file: File, name: String, outDir: File, cancel: CancelFlag = CancelFlag()): List<File> =
        extract(file, name, outDir, ArchiveExtractionBudget(
            cancel, maxEntries = 10_000, maxFileBytes = 256L * 1024 * 1024,
            maxTotalBytes = 8L * 1024 * 1024 * 1024,
        ))

    internal fun extract(file: File, name: String, outDir: File, budget: ArchiveExtractionBudget): List<File> {
        val root = budget.begin(outDir)
        val pages = ArrayList<File>()
        try {
            when (name.substringAfterLast('.', "").lowercase()) {
                "cbz" -> zip(file, root, budget, pages)
                "cbr" -> rar(file, root, budget, pages)
                "cbt" -> tar(file, root, budget, pages)
                "cb7" -> seven(file, root, budget, pages)
            }
            return pages.sortedWith(compareBy(naturalName) { it.name })
        } catch (e: Exception) {
            pages.forEach { it.delete() } // only files created by this extraction
            throw e
        }
    }

    private fun zipFirst(file: File, maxBytes: Int): ByteArray? {
        ZipFile(file).use { z ->
            val entry = z.entries().toList().filter { !it.isDirectory && isImage(it.name) }
                .minWithOrNull(compareBy(naturalName) { it.name }) ?: return null
            if (entry.size > maxBytes) return null
            return z.getInputStream(entry).use { readLimited(it, maxBytes) }
        }
    }

    private fun rarFirst(file: File, maxBytes: Int): ByteArray? {
        if (!RarBackend.isAvailable) return null
        RarBackend.open(file).use { session ->
            while (true) {
                val e = session.next() ?: break
                if (e.isDir || e.isLink || e.encrypted || !isImage(e.path)) continue
                if (e.size > maxBytes) return null
                return session.openCurrent().use { readLimited(it, maxBytes) }
            }
        }
        return null
    }

    private fun tarFirst(file: File, maxBytes: Int): ByteArray? {
        TarArchiveInputStream(file.inputStream().buffered()).use { tar ->
            while (true) {
                val e = tar.nextEntry ?: break
                if (e.isDirectory || !isImage(e.name)) continue
                if (e.size > maxBytes) return null
                return readLimited(tar, maxBytes)
            }
        }
        return null
    }

    private fun sevenFirst(file: File, maxBytes: Int): ByteArray? {
        SevenZFile(file).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory || !isImage(e.name)) continue
                if (e.size > maxBytes) return null
                return z.getInputStream(e).use { readLimited(it, maxBytes) }
            }
        }
        return null
    }

    private val chunkRegex = Regex("(\\d+)|(\\D+)")

    // Numeric chunks compare by value without Int overflow: strip leading
    // zeros, then longer means larger, then lexicographic.
    internal val naturalName = Comparator<String> { a, b ->
        val ax = chunkRegex.findAll(a.lowercase(Locale.ROOT)).map { it.value }.toList()
        val ay = chunkRegex.findAll(b.lowercase(Locale.ROOT)).map { it.value }.toList()
        val n = minOf(ax.size, ay.size)
        for (i in 0 until n) {
            val x = ax[i]; val y = ay[i]
            val c = if (x[0].isDigit() && y[0].isDigit()) {
                val xs = x.trimStart('0'); val ys = y.trimStart('0')
                if (xs.length != ys.length) xs.length.compareTo(ys.length) else xs.compareTo(ys)
            } else x.compareTo(y)
            if (c != 0) return@Comparator c
        }
        ax.size.compareTo(ay.size)
    }

    /** Reads at most [maxBytes]; null when the entry is larger (its declared size may lie or be unknown). */
    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024).coerceAtLeast(1))
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    // Pages in different folders can share a basename; extraction flattens to
    // basenames, so later pages must not overwrite earlier ones.
    private fun uniqueDest(root: File, entryName: String, used: MutableSet<String>): File? {
        val first = slipSafeFile(root, entryName) ?: return null
        if (!first.exists() && used.add(first.name.lowercase(Locale.ROOT))) return first
        val dot = first.name.lastIndexOf('.')
        val base = if (dot > 0) first.name.substring(0, dot) else first.name
        val ext = if (dot > 0) first.name.substring(dot) else ""
        var i = 1
        while (true) {
            val candidate = File(root, "$base ($i)$ext")
            if (!candidate.exists() && used.add(candidate.name.lowercase(Locale.ROOT))) return candidate
            i++
        }
    }

    private fun zip(file: File, outDir: File, budget: ArchiveExtractionBudget, out: MutableList<File>) {
        val root = outDir.canonicalFile
        val used = HashSet<String>()
        ZipFile(file).use { z ->
            for (e in z.entries()) {
                budget.entry()
                if (e.isDirectory || !isImage(e.name)) continue
                val dest = uniqueDest(root, e.name, used) ?: continue
                z.getInputStream(e).use { input ->
                    budget.write(dest, e.size, replaceExisting = false) { input.read(it) }
                    out += dest
                }
            }
        }
    }

    private fun rar(file: File, outDir: File, budget: ArchiveExtractionBudget, out: MutableList<File>) {
        if (!RarBackend.isAvailable) throw ArchiveRarUnavailableException()
        val root = outDir.canonicalFile
        val used = HashSet<String>()
        RarBackend.open(file).use { session ->
            while (true) {
                budget.checkCancelled()
                val e = session.next() ?: break
                budget.entry()
                if (e.isDir || e.isLink || e.encrypted || !isImage(e.path)) continue
                val dest = uniqueDest(root, e.path, used) ?: continue
                session.readCurrent { input ->
                    budget.write(dest, e.size, replaceExisting = false) { input.read(it) }
                    out += dest
                }
            }
        }
    }

    private fun tar(file: File, outDir: File, budget: ArchiveExtractionBudget, out: MutableList<File>) {
        val root = outDir.canonicalFile
        val used = HashSet<String>()
        TarArchiveInputStream(file.inputStream().buffered()).use { tar ->
            while (true) {
                val e = tar.nextEntry ?: break
                budget.entry()
                if (e.isDirectory || e.isSymbolicLink || e.isLink || !isImage(e.name)) continue
                val dest = uniqueDest(root, e.name, used) ?: continue
                budget.write(dest, e.size, replaceExisting = false) { tar.read(it) }
                out += dest
            }
        }
    }

    private fun seven(file: File, outDir: File, budget: ArchiveExtractionBudget, out: MutableList<File>) {
        val root = outDir.canonicalFile
        val used = HashSet<String>()
        SevenZFile(file).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                budget.entry()
                if (e.isDirectory || !isImage(e.name)) continue
                val dest = uniqueDest(root, e.name, used) ?: continue
                z.getInputStream(e).use { input -> budget.write(dest, e.size, replaceExisting = false) { input.read(it) } }
                out += dest
            }
        }
    }

    private fun isImage(path: String) =
        path.substringAfterLast('.', "").lowercase(Locale.ROOT) in images && !path.startsWith(".") && !path.contains("/.")

    /**
     * Basename only, then canonical-path prefix so Zip Slip (`../`) cannot leave [root].
     * CodeQL models `canonicalPath.startsWith(root + separator)` as a sanitizer.
     */
    private fun slipSafeFile(root: File, entryName: String): File? {
        if (entryName.contains("..")) return null
        val baseName = File(entryName).name
        if (baseName.isEmpty() || baseName == "." || baseName == "..") return null
        val dest = File(root, baseName).canonicalFile
        val rootPath = root.canonicalPath
        val destPath = dest.canonicalPath
        if (destPath == rootPath) return null
        if (!destPath.startsWith(rootPath + File.separatorChar)) return null
        return dest
    }
}
