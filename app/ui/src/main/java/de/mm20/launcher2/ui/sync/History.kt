package de.mm20.launcher2.ui.sync

import java.io.File
import java.io.InputStream
import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONObject

@Serializable
internal data class Batch(val job: SyncJob, val root: String, val time: Long, val expiresAt: Long?, val override: Boolean) {
    val stamp get() = timestamp(time)
    val folder get() = job.archive(root, job.versioningEnabled) + "/$stamp"
}

@Serializable
internal data class HistoryItem(
    val jobId: String, val jobName: String, val original: String, val stored: String, val size: Long,
    val deletedAt: Long, val expiresAt: Long?, val override: Boolean, val manual: Boolean, val version: Boolean,
) {
    val cloud get() = !original.startsWith('/')
}

internal fun SyncJob.batch(root: String, now: Long, global: Retention?, defaultDays: Int) =
    Batch(this, root, now, (retention ?: global ?: Retention(defaultDays)).expires(now), retention != null || global != null)

internal fun SyncJob.prune(items: List<HistoryItem>, now: Long): Set<HistoryItem> = buildSet {
    val mine = items.filter { it.jobId == id }.sortedBy { it.deletedAt }
    val bin = mine.filterNot { it.version }
    addAll(bin.filter { it.expiresAt != null && now > it.expiresAt })
    quotaMb?.let { quota ->
        val kept = bin.filterNot { it in this }
        var bytes = kept.sumOf { it.size }
        for (item in kept) {
            if (bytes <= quota * 1048576) break
            add(item)
            bytes -= item.size
        }
    }
    mine.filter { it.version }.groupBy { it.original }.values.forEach { versions ->
        addAll(versions.dropLast(maxVersions))
        maxAgeDays?.let { days -> addAll(versions.filter { now > it.deletedAt + days * 86400000L }) }
    }
}

internal fun SyncJob.protectFolders(cli: Cli? = null) {
    sides.plus(local).distinct().filter { it.startsWith('/') }.forEach { root ->
        for (versions in listOf(false, true)) {
            val parent = File(File(root).parentFile, if (versions) ".telos_versions" else ".telos_kados")
            val marker = File(parent, ".nomedia")
            if (marker.isFile) continue
            if (runCatching { parent.mkdirs(); marker.createNewFile() || marker.isFile }.getOrDefault(false)) continue
            requireNotNull(cli).call("touch", marker.path).checked()
        }
    }
}

internal data class Output(val code: Int, val text: String) {
    fun checked(): String {
        if (code != 0) throw SyncProblem(if (code == 3 || code == 4) SyncFailure.FOLDER else SyncFailure.GENERIC)
        return text
    }
}
internal fun interface Cli {
    fun run(args: List<String>, log: (String) -> Unit): Output
}
internal fun Cli.call(vararg args: String) = run(args.toList()) {}
internal fun Cli.checkConnection(root: String) {
    call("lsjson", root, "--max-depth=1", "--dirs-only", "--no-modtime", "--no-mimetype", "--contimeout=10s", "--timeout=30s").checked()
}
internal fun readBoundedUtf8(input: InputStream, limit: Int): String {
    require(limit in 1..65536)
    val data = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        if (data.size() + count > limit) throw SyncProblem(SyncFailure.GENERIC)
        data.write(buffer, 0, count)
    }
    val bytes = data.toByteArray()
    val decoder = Charsets.UTF_8.newDecoder()
        .onMalformedInput(java.nio.charset.CodingErrorAction.REPLACE)
        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPLACE)
    val chars = java.nio.CharBuffer.allocate(bytes.size)
    val complete = bytes.size < limit
    decoder.decode(java.nio.ByteBuffer.wrap(bytes), chars, complete)
    if (complete) decoder.flush(chars)
    chars.flip()
    return chars.toString()
}
internal fun Cli.textSample(path: String): String? {
    val text = call("cat", path, "--head=8192", "--contimeout=10s", "--timeout=30s", "--retries=1", "--low-level-retries=1").checked().take(8192)
    return text.takeUnless { sample -> sample.any { it == '\uFFFD' || (it.isISOControl() && it !in "\n\r\t") } }
}
internal data class BackendCapabilities(val move: Boolean?, val copy: Boolean?, val hashes: List<String>?)
internal fun Cli.capabilities(root: String): BackendCapabilities {
    val json = JSONObject(call("backend", "features", root, "--json", "--contimeout=10s", "--timeout=30s").checked())
    val features = json.optJSONObject("Features")
    fun feature(name: String) = if (features?.has(name) == true && !features.isNull(name)) features.getBoolean(name) else null
    val array = json.optJSONArray("Hashes")
    val hashes = array?.let { (0 until it.length()).map { index -> it.getString(index) } }
    return BackendCapabilities(feature("Move"), feature("Copy"), hashes)
}
internal fun Cli.files(root: String): Map<String, Long> {
    val result = call("lsjson", root, "--recursive", "--files-only", "--no-modtime", "--no-mimetype")
    if (result.code == 3) return emptyMap()
    val list = JSONArray(result.checked())
    return (0 until list.length()).associate { i ->
        val row = list.getJSONObject(i)
        relative(row.getString("Path")) to row.getLong("Size").coerceAtLeast(0)
    }
}
internal fun Cli.stat(path: String): Long? {
    val result = call("lsjson", path, "--stat")
    if (result.code in 3..4) return null
    val row = JSONObject(result.checked())
    require(!row.getBoolean("IsDir"))
    return row.getLong("Size").coerceAtLeast(0)
}

internal fun Cli.directories(path: String): List<String> {
    val result = call("lsjson", path, "--dirs-only", "--no-modtime", "--no-mimetype")
    val list = JSONArray(result.checked())
    return (0 until list.length()).map { list.getJSONObject(it).getString("Name") }.filter { name ->
        name.isNotBlank() && name !in setOf(".", "..", ".telos_kados", ".telos_versions") &&
            '/' !in name && '\\' !in name && name.none { it.isISOControl() }
    }.sortedWith(String.CASE_INSENSITIVE_ORDER)
}

internal class History(
    private val cli: Cli,
    private val beforeMove: (HistoryItem) -> Unit = {},
    private val save: (HistoryItem) -> Unit,
) {
    fun index(batch: Batch) = with(batch) {
        for ((file, size) in cli.files(folder)) {
            val suffix = ".$stamp"
            val at = file.lastIndexOf(suffix)
            val path = if (job.versioningEnabled && at > file.lastIndexOf('/')) relative(file.removeRange(at, at + suffix.length)) else file
            val original = "$root/$path"
            val version = job.versioningEnabled && cli.stat(original) != null
            val stored = "$folder/$file"
            val target = if (!version && job.versioningEnabled) job.archive(root, false) + "/$stamp/$path" else stored
            val item = HistoryItem(job.id, job.name, original, target, size, time, if (version) null else expiresAt, override, false, version)
            if (stored != target) {
                beforeMove(item)
                cli.call("moveto", stored, target, "--immutable").checked()
            }
            save(item)
        }
    }

    fun move(batch: Batch, path: String, rollback: Boolean = false) = with(batch) {
        val source = "$root/${relative(path)}"
        val size = requireNotNull(cli.stat(source))
        val target = job.archive(root, rollback) + "/$stamp/$path"
        check(cli.stat(target) == null)
        val item = HistoryItem(job.id, job.name, source, target, size, time, if (rollback) null else expiresAt, override, true, rollback)
        beforeMove(item)
        cli.call("moveto", source, target, "--immutable").checked()
        save(item)
    }

    fun restore(batch: Batch, item: HistoryItem, copy: Boolean): String = with(batch) {
        require(job.id == item.jobId && item.original.startsWith("$root/"))
        val path = relative(item.original.removePrefix("$root/"))
        check(cli.stat(item.stored) != null)
        val target = if (copy) {
            val ext = File(path).extension.let { if (it.isBlank()) "" else ".$it" }
            val renamed = item.original.removeSuffix(ext) + ".$stamp" + ext
            check(cli.stat(renamed) == null)
            renamed
        } else {
            if (cli.stat(item.original) != null) move(batch, path, item.version || job.versioningEnabled)
            item.original
        }
        cli.call(if (copy || item.version) "copyto" else "moveto", item.stored, target, "--immutable").checked()
        target
    }
}
