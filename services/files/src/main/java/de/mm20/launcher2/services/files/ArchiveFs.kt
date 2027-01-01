package de.mm20.launcher2.services.files


import android.net.Uri
import de.mm20.launcher2.helper.ArchiveFormats
import de.mm20.launcher2.helper.ArchiveKind
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.model.FileHeader
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.PasswordRequiredException
import org.apache.commons.compress.archivers.ArchiveEntry
import org.apache.commons.compress.archivers.ArchiveInputStream
import org.apache.commons.compress.archivers.ArchiveStreamFactory
import org.apache.commons.compress.archivers.cpio.CpioArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import org.apache.commons.compress.compressors.CompressorStreamFactory
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

/** The address of something inside an archive file: arc://<archive path, encoded>!/<path inside> */
object ArchivePath {
    private const val PREFIX = "arc://"
    fun isArchive(p: String) = p.startsWith(PREFIX)
    fun archiveOf(p: String): String = Uri.decode(p.removePrefix(PREFIX).substringBefore('!'))
    fun innerOf(p: String): String = "/" + p.substringAfter('!', "").trim('/')
    fun isRoot(p: String) = isArchive(p) && innerOf(p) == "/"
    fun build(archive: String, inner: String) = PREFIX + Uri.encode(archive) + "!/" + inner.trim('/')

    /** "photos.tar.gz" -> "photos", "my.report.zip" -> "my.report": the folder an archive is unpacked into */
    fun baseName(name: String): String = ArchiveFormats.baseName(name)

    /** Whether Telos can open this file as a folder */
    fun canOpen(name: String): Boolean {
        if (!ArchiveFormats.canOpen(name)) return false
        // RAR needs the reader of the "default" flavor; a later volume of a split RAR is not an archive on its own
        if (ArchiveFormats.kindOf(name) == ArchiveKind.Rar) return RarBackend.isAvailable && !ArchiveFormats.isRarContinuation(name)
        return true
    }
}

private class ArchiveItem(val path: String, val isDir: Boolean, val size: Long, val modified: Long, val encrypted: Boolean = false)

private fun SevenZArchiveEntry.isEncrypted7z(): Boolean =
    contentMethods?.any { it.method == SevenZMethod.AES256SHA256 } == true

/** An input stream that turns the errors of the library into the exceptions the UI understands */
private class GuardedStream(private val src: InputStream, private val map: (IOException) -> IOException, private val onClose: () -> Unit = {}) : InputStream() {
    override fun read(): Int = try { src.read() } catch (e: IOException) { throw map(e) }
    override fun read(b: ByteArray, off: Int, len: Int): Int = try { src.read(b, off, len) } catch (e: IOException) { throw map(e) }
    override fun available(): Int = try { src.available() } catch (e: IOException) { throw map(e) }
    override fun close() { runCatching { src.close() }; runCatching { onClose() } }
}

/** Reads the encrypted entries of a zip file (ZipCrypto and AES) with zip4j */
private class CryptZip(archive: File, password: CharArray, private val clean: (String) -> String?) : Closeable {
    private val zip = net.lingala.zip4j.ZipFile(archive, password.copyOf())
    private val headers: Map<String, FileHeader> by lazy {
        val found = LinkedHashMap<String, FileHeader>()
        for (h in zip.fileHeaders) { val name = clean(h.fileName) ?: continue; found[name] = h }
        found
    }

    private fun map(e: IOException, h: FileHeader): IOException {
        if (e is ArchiveCryptoException) return e
        if (e is ZipException) {
            if (e.type == ZipException.Type.WRONG_PASSWORD) return ArchiveWrongPasswordException()
            // ZipCrypto only has a one byte check: a wrong password may get through and fail at the checksum
            if (e.type == ZipException.Type.CHECKSUM_MISMATCH && h.encryptionMethod == EncryptionMethod.ZIP_STANDARD) return ArchiveWrongPasswordException()
            if (e.message?.contains("password", ignoreCase = true) == true) return ArchiveWrongPasswordException()
        }
        return e
    }

    fun open(name: String): InputStream {
        val h = headers[name] ?: throw IOException("Not found in the archive")
        val stream = try { zip.getInputStream(h) } catch (e: IOException) { throw map(e, h) }
        return GuardedStream(stream, { map(it, h) })
    }

    override fun close() { runCatching { zip.close() } }
}

/** An archive or disc image shown as a folder. Zip can be edited and saved; ISO is read-only. */
class ArchiveFs(private val archive: File) : Fs {
    override val isRoot = false
    override val isRemote = true // copied by streaming, never as plain files
    private val iso: Iso9660? by lazy { if (kind == ArchiveKind.Iso) Iso9660(archive) else null }
    private val zipWritable: Boolean get() = kind == ArchiveKind.Zip && !splitZip

    private val items: List<ArchiveItem> by lazy { index() }
    private val splitZip: Boolean by lazy {
        kind == ArchiveKind.Zip && net.lingala.zip4j.ZipFile(archive).use { it.isSplitArchive }
    }
    private val stamp: Long = archive.lastModified() + archive.length()

    /** A password that is being tried, before it is kept for the session */
    private var candidate: CharArray? = null
    private val password: CharArray? get() = candidate ?: ArchiveSessions.get(archive.path)

    private val kind: ArchiveKind get() = ArchiveFormats.kindOf(archive.name) ?: ArchiveKind.Zip

    /** Whether some of the files in the archive are encrypted. A 7z with encrypted names throws [ArchivePasswordRequiredException] until the password is known. */
    val hasEncrypted: Boolean get() = (kind == ArchiveKind.Zip || kind == ArchiveKind.SevenZ) && items.any { it.encrypted }

    private fun clean(name: String): String? {
        val segments = name.split('/').filter { it.isNotEmpty() && it != "." }
        if (segments.any { it == ".." }) return null // never leaves the archive
        return segments.joinToString("/").ifEmpty { null }
    }

    private fun sequentialStream(): ArchiveInputStream<*> {
        val raw = BufferedInputStream(archive.inputStream())
        val decompressed: InputStream = when (kind) {
            ArchiveKind.TarGz -> CompressorStreamFactory().createCompressorInputStream(CompressorStreamFactory.GZIP, raw)
            ArchiveKind.TarBz2 -> CompressorStreamFactory().createCompressorInputStream(CompressorStreamFactory.BZIP2, raw)
            ArchiveKind.TarXz -> CompressorStreamFactory().createCompressorInputStream(CompressorStreamFactory.XZ, raw)
            ArchiveKind.TarLzma -> CompressorStreamFactory().createCompressorInputStream(CompressorStreamFactory.LZMA, raw)
            ArchiveKind.TarZ -> CompressorStreamFactory().createCompressorInputStream(CompressorStreamFactory.Z, raw)
            else -> raw
        }
        val format = when (kind) {
            ArchiveKind.Cpio -> ArchiveStreamFactory.CPIO
            ArchiveKind.Ar -> ArchiveStreamFactory.AR
            ArchiveKind.Arj -> ArchiveStreamFactory.ARJ
            else -> ArchiveStreamFactory.TAR
        }
        return ArchiveStreamFactory().createArchiveInputStream(format, BufferedInputStream(decompressed))
    }

    /** A gz, bz2, xz, lzma or Z file: the stream of its one file */
    private fun singleStream(): InputStream {
        val raw = BufferedInputStream(archive.inputStream())
        val name = when (kind) {
            ArchiveKind.Gz -> CompressorStreamFactory.GZIP
            ArchiveKind.Bz2 -> CompressorStreamFactory.BZIP2
            ArchiveKind.Xz -> CompressorStreamFactory.XZ
            ArchiveKind.Lzma -> CompressorStreamFactory.LZMA
            else -> CompressorStreamFactory.Z
        }
        return BufferedInputStream(CompressorStreamFactory().createCompressorInputStream(name, raw))
    }

    private fun singleName(): String = ArchiveFormats.baseName(archive.name).ifEmpty { archive.name }

    /** Opens a 7z. A missing or wrong password becomes the matching [ArchiveCryptoException]. */
    private fun sevenZ(): SevenZFile {
        val pw = password
        try {
            val builder = SevenZFile.builder().setFile(archive)
            if (pw != null) builder.setPassword(pw.copyOf())
            return builder.get()
        } catch (e: PasswordRequiredException) {
            throw ArchivePasswordRequiredException()
        } catch (e: ArchiveCryptoException) {
            throw e
        } catch (e: IOException) {
            // the names of an encrypted 7z are unreadable with a wrong key
            if (pw != null) throw ArchiveWrongPasswordException()
            throw e
        }
    }

    private fun map7z(encrypted: Boolean, pw: CharArray?): (IOException) -> IOException = { e ->
        when {
            e is ArchiveCryptoException -> e
            e is PasswordRequiredException -> ArchivePasswordRequiredException()
            encrypted && pw != null -> ArchiveWrongPasswordException()
            else -> e
        }
    }

    private fun index(): List<ArchiveItem> {
        val found = LinkedHashMap<String, ArchiveItem>()
        var count = 0
        fun checkIndexLimit() {
            if (found.size > 100_000 || ++count > 100_000) throw IOException("Archive has too many entries")
        }
        fun add(name: String, dir: Boolean, size: Long, time: Long, encrypted: Boolean = false) {
            checkIndexLimit()
            val path = clean(name) ?: return
            // the folders above a file exist even when the archive does not list them
            var parent = path.substringBeforeLast('/', "")
            while (parent.isNotEmpty()) {
                if (parent !in found) {
                    if (found.size >= 100_000) throw IOException("Archive has too many entries")
                    found[parent] = ArchiveItem(parent, true, -1, time)
                }
                parent = parent.substringBeforeLast('/', "")
            }
            if (path !in found && found.size >= 100_000) throw IOException("Archive has too many entries")
            found[path] = ArchiveItem(path, dir, if (dir) -1 else size, time, encrypted && !dir)
        }
        val k = kind
        when {
            k == ArchiveKind.SevenZ -> sevenZ().use { z ->
                for (e in z.entries) {
                    val name = e.name ?: continue
                    add(name, e.isDirectory, e.size, if (e.hasLastModifiedDate) e.lastModifiedDate.time else 0L, e.isEncrypted7z())
                }
            }
            k == ArchiveKind.Zip && splitZip -> net.lingala.zip4j.ZipFile(archive).use { z ->
                for (e in z.fileHeaders) add(e.fileName, e.isDirectory, e.uncompressedSize, e.lastModifiedTimeEpoch, e.isEncrypted)
            }
            k == ArchiveKind.Zip -> ZipFile.builder().setFile(archive).get().use { z ->
                for (e in z.entries) add(e.name, e.isDirectory, e.size, e.time, e.generalPurposeBit.usesEncryption())
            }
            k == ArchiveKind.Rar -> RarBackend.open(archive).use { r ->
                while (true) {
                    val e = r.next() ?: break
                    if (!e.isLink) add(e.path, e.isDir, e.size, e.modified, e.encrypted)
                }
            }
            k.isSingleFile -> add(singleName(), false, -1, archive.lastModified())
            k == ArchiveKind.Iso -> iso?.items?.forEach { add(it.path, it.isDir, it.size, it.modified) }
            else -> sequentialStream().use { s ->
                var e: ArchiveEntry? = s.nextEntry
                while (e != null) { add(e.name, e.isDirectory, e.size, e.lastModifiedDate?.time ?: 0); e = s.nextEntry }
            }
        }
        return found.values.toList()
    }

    private fun inner(path: String) = ArchivePath.innerOf(path).trim('/')

    override fun list(path: String): List<FsEntry> {
        val dir = inner(path)
        return items.filter { it.path.substringBeforeLast('/', "") == dir && it.path != dir }.map {
            FsEntry(ArchivePath.build(archive.path, it.path), it.path.substringAfterLast('/'), it.isDir, it.size, it.modified)
        }
    }

    override fun mkdir(parent: String, name: String): Boolean {
        if (!zipWritable || !isPlainName(name)) return false
        val inner = (inner(parent).trim('/') + "/" + name).trim('/') + "/"
        return zipMutate { z ->
            val params = net.lingala.zip4j.model.ZipParameters()
            params.fileNameInZip = inner
            z.addStream(java.io.ByteArrayInputStream(ByteArray(0)), params)
            true
        }
    }
    override fun createFile(parent: String, name: String): Boolean {
        if (!zipWritable || !isPlainName(name)) return false
        val empty = File.createTempFile("arcw", ".bin")
        return try { zipPut((inner(parent).trim('/') + "/" + name).trim('/'), empty) }
        finally { empty.delete() }
    }
    override fun rename(path: String, newName: String): Boolean {
        if (!zipWritable || !isPlainName(newName)) return false
        val from = inner(path)
        val to = from.substringBeforeLast('/', "").let { p -> if (p.isEmpty()) newName else "$p/$newName" }
        return zipMutate { z -> z.renameFile(from, to); true }
    }
    override fun delete(path: String): Boolean {
        if (!zipWritable) return false
        val inner = inner(path)
        return zipMutate { z ->
            z.removeFile(inner)
            z.fileHeaders.filter { it.fileName.startsWith("$inner/") }.forEach { z.removeFile(it) }
            true
        }
    }
    override fun copy(src: String, dstDir: String, newName: String) = false
    override fun move(src: String, dstDir: String, newName: String): Boolean {
        if (!zipWritable || !isPlainName(newName)) return false
        val from = inner(src)
        val to = (inner(dstDir).trim('/') + "/" + newName).trim('/')
        return zipMutate { z -> z.renameFile(from, to); true }
    }
    override fun chmod(path: String, mode: String) = false

    private fun zipMutate(block: (net.lingala.zip4j.ZipFile) -> Boolean): Boolean {
        return runCatching {
            net.lingala.zip4j.ZipFile(archive).use { z -> block(z) }
        }.getOrDefault(false).also { if (it) forget(archive.path) }
    }

    // zip4j reads directly from the staged file; never load the whole entry into memory.
    private fun zipPut(inner: String, source: File): Boolean = zipMutate { z ->
        val params = net.lingala.zip4j.model.ZipParameters()
        params.fileNameInZip = inner
        z.addFile(source, params)
        true
    }
    override fun exists(path: String) = inner(path).isEmpty() || items.any { it.path == inner(path) }
    override fun totalSize(path: String): Long = items.filter { !it.isDir && (inner(path).isEmpty() || it.path == inner(path) || it.path.startsWith(inner(path) + "/")) }.sumOf { it.size.coerceAtLeast(0L) }
    override fun openWrite(path: String): OutputStream {
        if (!zipWritable) throw UnsupportedOperationException("This archive cannot be written")
        val inner = inner(path)
        val tmp = File.createTempFile("arcw", ".bin")
        val stream = try { tmp.outputStream() } catch (e: Exception) { tmp.delete(); throw e }
        return object : FilterOutputStream(stream) {
            private var closed = false
            private var failed = false
            private fun writing(block: () -> Unit) {
                if (closed) throw IOException("Archive output is closed")
                try { block() } catch (e: Exception) { failed = true; throw e }
            }
            override fun write(b: Int) = writing { out.write(b) }
            override fun write(b: ByteArray, off: Int, len: Int) = writing { out.write(b, off, len) }
            override fun flush() = writing { out.flush() }
            override fun close() {
                if (closed) return
                closed = true
                try {
                    out.close()
                    if (!failed && !zipPut(inner, tmp)) throw IOException("Could not save archive entry")
                } finally { tmp.delete() }
            }
        }
    }

    /**
     * Unpacks everything into [target] in one pass. Reading file by file through [openRead] would
     * decompress a tar or 7z archive from its start again for every single file.
     * Throws [ArchivePasswordRequiredException] / [ArchiveWrongPasswordException] for encrypted archives.
     */
    fun extractAll(target: File, cancel: CancelFlag, progress: (Long) -> Unit) =
        extractAll(target, ArchiveExtractionBudget(cancel), progress)

    internal fun extractAll(target: File, budget: ArchiveExtractionBudget, progress: (Long) -> Unit) {
        val root = budget.begin(target)
        val rootPath = root.canonicalPath.trimEnd(File.separatorChar) + File.separator
        val pw = password
        fun destination(name: String): File? {
            val f = File(root, clean(name) ?: return null)
            return if (f.canonicalPath.startsWith(rootPath)) f else null // zip-slip guard on top of clean()
        }
        fun write(dest: File, declaredSize: Long, read: (ByteArray) -> Int) {
            budget.write(dest, declaredSize, progress = progress, read = read)
        }
        val k = kind
        when {
            k == ArchiveKind.Zip && splitZip -> {
                CryptZip(archive, pw ?: charArrayOf(), this::clean).use { reader ->
                    net.lingala.zip4j.ZipFile(archive).use { zip ->
                        for (entry in zip.fileHeaders) {
                            budget.entry()
                            val dest = destination(entry.fileName) ?: continue
                            if (entry.isDirectory) budget.directory(dest)
                            else {
                                if (entry.isEncrypted && pw == null) throw ArchivePasswordRequiredException()
                                reader.open(clean(entry.fileName) ?: continue).use { input -> write(dest, entry.uncompressedSize) { input.read(it) } }
                            }
                        }
                    }
                }
            }
            k == ArchiveKind.Zip -> {
                var crypt: CryptZip? = null
                try {
                    ZipFile.builder().setFile(archive).get().use { z ->
                        for (e in z.entries) {
                            budget.entry()
                            val dest = destination(e.name) ?: continue
                            if (e.isDirectory) {
                                budget.directory(dest)
                            } else if (e.generalPurposeBit.usesEncryption()) {
                                if (pw == null) throw ArchivePasswordRequiredException()
                                val opened = crypt ?: CryptZip(archive, pw, this::clean).also { crypt = it }
                                opened.open(clean(e.name) ?: continue).use { input -> write(dest, e.size) { input.read(it) } }
                            } else {
                                z.getInputStream(e).use { input -> write(dest, e.size) { input.read(it) } }
                            }
                        }
                    }
                } finally {
                    crypt?.close()
                }
            }
            k == ArchiveKind.SevenZ -> sevenZ().use { z ->
                var e: SevenZArchiveEntry? = z.nextEntry
                while (e != null) {
                    budget.entry()
                    val encrypted = e.isEncrypted7z()
                    if (encrypted && pw == null) throw ArchivePasswordRequiredException()
                    val guard = map7z(encrypted, pw)
                    val dest = destination(e.name)
                    if (dest != null) {
                        if (e.isDirectory) budget.directory(dest) else write(dest, e.size) { buf -> try { z.read(buf) } catch (x: IOException) { throw guard(x) } }
                    }
                    e = try { z.nextEntry } catch (x: IOException) { throw guard(x) }
                }
            }
            k == ArchiveKind.Rar -> RarBackend.open(archive).use { r ->
                while (true) {
                    budget.checkCancelled()
                    val e = r.next() ?: break
                    budget.entry()
                    if (e.isLink) continue // links and special files are never unpacked
                    val dest = destination(e.path) ?: continue
                    if (e.isDir) { budget.directory(dest); continue }
                    if (e.encrypted) throw ArchiveRarEncryptedException()
                    r.readCurrent { input -> write(dest, e.size) { input.read(it) } }
                }
            }
            k == ArchiveKind.Iso -> {
                val image = iso ?: throw IOException("Not an ISO image")
                image.items.forEach { item ->
                    budget.entry()
                    val dest = destination(item.path) ?: return@forEach
                    if (item.isDir) budget.directory(dest) else image.open(item.path).use { input -> write(dest, item.size) { input.read(it) } }
                }
            }
            k.isSingleFile -> {
                budget.entry()
                val dest = destination(singleName())
                if (dest != null) singleStream().use { input -> write(dest, -1) { input.read(it) } }
            }
            else -> sequentialStream().use { s ->
                var e: ArchiveEntry? = s.nextEntry
                while (e != null) {
                    budget.entry()
                    val link = (e as? TarArchiveEntry)?.let { it.isSymbolicLink || it.isLink } == true ||
                        (e as? CpioArchiveEntry)?.isSymbolicLink == true
                    val dest = if (link) null else destination(e.name)
                    if (dest != null) { if (e.isDirectory) budget.directory(dest) else write(dest, e.size) { s.read(it) } }
                    e = s.nextEntry
                }
            }
        }
    }

    override fun openRead(path: String): InputStream = openInner(inner(path))

    private fun openInner(wanted: String): InputStream {
        val k = kind
        val pw = password
        when {
            k == ArchiveKind.Zip -> {
                val encrypted = items.firstOrNull { it.path == wanted }?.encrypted == true
                if (splitZip || encrypted) {
                    if (encrypted && pw == null) throw ArchivePasswordRequiredException()
                    val crypt = CryptZip(archive, pw ?: charArrayOf(), this::clean)
                    return try {
                        val stream = crypt.open(wanted)
                        GuardedStream(stream, { it }, { crypt.close() })
                    } catch (e: IOException) {
                        crypt.close(); throw e
                    }
                }
                val zip = ZipFile.builder().setFile(archive).get()
                val entry = zip.entries.asSequence().firstOrNull { clean(it.name) == wanted } ?: run { zip.close(); throw IOException("Not found in the archive") }
                val stream = zip.getInputStream(entry)
                return object : java.io.FilterInputStream(stream) { override fun close() { runCatching { super.close() }; runCatching { zip.close() } } }
            }
            k == ArchiveKind.SevenZ -> {
                val z = sevenZ()
                val guardNext = map7z(items.any { it.encrypted }, pw)
                fun next(): SevenZArchiveEntry? = try { z.nextEntry } catch (x: IOException) { z.close(); throw guardNext(x) }
                var e: SevenZArchiveEntry? = next()
                while (e != null && clean(e.name ?: "") != wanted) e = next()
                if (e == null) { z.close(); throw IOException("Not found in the archive") }
                val encrypted = e.isEncrypted7z()
                if (encrypted && pw == null) { z.close(); throw ArchivePasswordRequiredException() }
                val raw = object : InputStream() {
                    override fun read(): Int = z.read()
                    override fun read(b: ByteArray, off: Int, len: Int): Int = z.read(b, off, len)
                    override fun close() { z.close() }
                }
                return GuardedStream(raw, map7z(encrypted, pw))
            }
            k == ArchiveKind.Rar -> return openRar(wanted)
            k == ArchiveKind.Iso -> return iso?.open(wanted) ?: throw IOException("Not an ISO image")
            k.isSingleFile -> {
                if (wanted != singleName()) throw IOException("Not found in the archive")
                return singleStream()
            }
            else -> {
                val s = sequentialStream()
                var e: ArchiveEntry? = s.nextEntry
                while (e != null && clean(e.name) != wanted) e = s.nextEntry
                if (e == null) { s.close(); throw IOException("Not found in the archive") }
                return object : java.io.FilterInputStream(s) { override fun close() { s.close() } }
            }
        }
    }

    /** The data of one file of a RAR: reads the archive up to that file. The stream closes the reader. */
    private fun openRar(wanted: String): InputStream {
        val r = RarBackend.open(archive)
        var found: InputStream? = null
        try {
            var e = r.next()
            while (e != null) {
                if (!e.isLink && !e.isDir && clean(e.path) == wanted) {
                    if (e.encrypted) throw ArchiveRarEncryptedException()
                    found = r.openCurrent()
                    break
                }
                e = r.next()
            }
        } catch (x: Throwable) {
            r.close(); throw x
        }
        if (found == null) { r.close(); throw IOException("Not found in the archive") }
        return found
    }

    /**
     * Tries [pw] on this archive: reads the start of the first encrypted file. Throws
     * [ArchiveWrongPasswordException] or [ArchivePasswordRequiredException]; returns when the password works
     * (or the archive has nothing encrypted that could be checked).
     */
    private fun check(pw: CharArray) {
        candidate = pw
        try {
            val probe = items.firstOrNull { it.encrypted && !it.isDir && it.size != 0L } ?: return
            val limit = 16L * 1024 * 1024
            openInner(probe.path).use { s ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (total < limit) {
                    val n = s.read(buffer)
                    if (n < 0) break
                    total += n
                }
            }
        } finally {
            candidate = null
        }
    }

    companion object {
        private val cache = ConcurrentHashMap<String, ArchiveFs>()
        fun of(archive: String): ArchiveFs {
            val file = File(archive)
            val cached = cache[archive]
            // the index is read once: a changed archive file needs a new one
            if (cached != null && cached.stamp == file.lastModified() + file.length()) return cached
            return ArchiveFs(file).also { cache[archive] = it }
        }
        fun forget(archive: String) { cache.remove(archive) }

        /** Checks [password] against [archive] without keeping it. Throws [ArchiveCryptoException] when it does not open the archive. */
        fun checkPassword(archive: File, password: CharArray) {
            ArchiveFs(archive).check(password)
        }
    }
}
