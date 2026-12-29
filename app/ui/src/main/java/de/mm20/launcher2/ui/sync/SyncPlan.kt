package de.mm20.launcher2.ui.sync

import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.serialization.Serializable
import org.json.JSONObject

enum class Direction { UPLOAD, DOWNLOAD, BOTH }
enum class Conflict(val flag: String) { NEWEST("newer"), KEEP_BOTH("none"), LOCAL("path1"), CLOUD("path2") }
enum class PeriodUnit { DAYS, WEEKS, MONTHS, NEVER }

@Serializable
internal data class Retention(val amount: Int = 30, val unit: PeriodUnit = PeriodUnit.DAYS) {
    fun expires(start: Long): Long? {
        require(amount in 1..36500)
        val time = Instant.ofEpochMilli(start).atZone(ZoneOffset.UTC)
        return when (unit) {
            PeriodUnit.DAYS -> time.plusDays(amount.toLong())
            PeriodUnit.WEEKS -> time.plusWeeks(amount.toLong())
            PeriodUnit.MONTHS -> time.plusMonths(amount.toLong())
            PeriodUnit.NEVER -> return null
        }.toInstant().toEpochMilli()
    }
}

@Serializable
internal data class SyncJob(
    val id: String = UUID.randomUUID().toString(), val name: String = "", val local: String = "",
    val remote: String = "", val provider: String = "drive", val direction: Direction = Direction.UPLOAD,
    val mirror: Boolean = false, val initialized: Boolean = false, val conflict: Conflict = Conflict.KEEP_BOTH,
    val maxDelete: Int = 50, val retention: Retention? = null, val quotaMb: Long? = null,
    val versioningEnabled: Boolean = false, val maxVersions: Int = 5, val maxAgeDays: Int? = null,
    val bandwidth: Int = 0, val transfers: Int = 4, val checkers: Int = 8,
    val excludes: List<String> = emptyList(), val flags: String = "",
    val daily: Boolean = false, val wifi: Boolean = false, val charging: Boolean = false,
    val ssid: String = "", val battery: Int = 0, val status: String = "",
    val sourceProvider: String = "",
) {
    val requiresNetwork get() = !local.startsWith('/') || !remote.startsWith('/')
    val sides get() = when (direction) {
        Direction.UPLOAD -> listOf(remote)
        Direction.DOWNLOAD -> listOf(local)
        Direction.BOTH -> listOf(local, remote)
    }

    fun validate() {
        require(UUID.fromString(id).toString() == id && name.isNotBlank())
        for (root in listOf(local, remote)) {
            if (root.startsWith('/')) require(File(root).parent != "/" && ':' !in root)
            else require(root.matches(Regex("[a-zA-Z0-9_-]+:.+")))
            require(root.none { it.isISOControl() } && '\\' !in root)
            require(root.substringAfter(':').trimStart('/').split('/').none { it in reserved })
        }
        val comparable = (local.startsWith('/') && remote.startsWith('/')) ||
            (!local.startsWith('/') && !remote.startsWith('/') && local.substringBefore(':').equals(remote.substringBefore(':'), true))
        if (comparable) {
            val left = if (local.startsWith('/')) local else local.substringAfter(':').trimStart('/')
            val right = if (remote.startsWith('/')) remote else remote.substringAfter(':').trimStart('/')
            val ignoreCase = !local.startsWith('/')
            require(!"$left/".startsWith("$right/", ignoreCase) && !"$right/".startsWith("$left/", ignoreCase))
        }
        require(maxDelete in 0..100 && maxVersions > 0 && (maxAgeDays ?: 1) in 1..36500)
        require((quotaMb ?: 1) in 1..Long.MAX_VALUE / 1048576 && battery in 0..100)
        require(transfers in 1..32 && checkers in 1..64 && bandwidth >= 0)
        retention?.expires(0)
        require(extra.all { it.matches(Regex("--(fast-list|no-traverse|ignore-existing|use-server-modtime|disable-http2|tpslimit=\\d+|buffer-size=\\d+[kKmM]?)")) })
    }

    private val extra get() = flags.split(Regex("\\s+")).filter(String::isNotBlank)

    fun archive(root: String, versions: Boolean): String {
        val parent = if (root.startsWith('/')) File(root).parentFile!!.invariantSeparatorsPath.trimEnd('/') + "/" else root.substringBefore(':') + ":"
        // Local-to-local siblings need disjoint histories even when both paths change in one run.
        val side = when {
            !local.startsWith('/') && !remote.startsWith('/') -> if (root == local) "/source" else "/destination"
            root == remote && remote.startsWith('/') && File(local).parent == File(remote).parent -> "/destination"
            else -> ""
        }
        return parent + (if (versions) ".telos_versions" else ".telos_kados") + "/$id$side"
    }

    fun command(stamp: String, preview: Boolean, destinationCount: Int, work: String): List<String> = buildList {
        validate()
        val both = direction == Direction.BOTH
        add(if (both) "bisync" else if (mirror) "sync" else "copy")
        addAll(if (direction == Direction.DOWNLOAD) listOf(remote, local) else listOf(local, remote))
        if (both) {
            if (!initialized) {
                add("--resync")
                if (conflict != Conflict.KEEP_BOTH) add("--resync-mode=${conflict.flag}")
            }
            addAll(listOf("--workdir=$work/$id", "--recover", "--resilient", "--conflict-resolve=${conflict.flag}", "--max-delete=$maxDelete"))
            if (provider == "internxt" || sourceProvider == "internxt") addAll(listOf("--compare=size", "--size-only", "--ignore-checksum"))
        } else if (mirror) add("--max-delete=${destinationCount.toLong() * maxDelete / 100}")
        if (!preview) {
            sides.forEachIndexed { i, root ->
                val target = archive(root, versioningEnabled) + "/$stamp"
                add("--backup-dir${if (both) i + 1 else ""}=$target")
            }
            if (versioningEnabled) addAll(listOf("--suffix=.$stamp", "--suffix-keep-extension"))
        } else add("--dry-run")
        addAll(listOf("--use-json-log", "--stats=1s", "--stats-log-level=NOTICE", "--retries=3", "--low-level-retries=10",
            "--transfers=$transfers", "--checkers=$checkers"))
        if (bandwidth > 0) add("--bwlimit=${bandwidth}M")
        (listOf(".telos_kados/**", ".telos_versions/**") + excludes).forEach { add("--exclude=$it") }
        addAll(extra)
    }
}

private val reserved = setOf("", ".", "..", ".telos_kados", ".telos_versions")
internal fun relative(path: String): String {
    require(path.split('/').none { it in reserved } && '\\' !in path && path.none { it.isISOControl() })
    return path
}
internal fun timestamp(now: Long) = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss_SSS").withZone(ZoneOffset.UTC).format(Instant.ofEpochMilli(now))
internal data class ActiveFile(val name: String, val percent: Int)
internal data class Progress(val bytes: Long, val totalBytes: Long, val speed: Double, val eta: Long?, val transfers: Int, val errors: Int, val files: List<ActiveFile>)
internal data class Preview(val added: Int, val modified: Int, val deleted: Int) {
    override fun toString() = "+$added  ~$modified  −$deleted"
}
internal enum class PreviewAction { ADD, MODIFY, DELETE, RENAME }
internal data class PreviewEntry(val path: String, val action: PreviewAction)
internal data class PreviewReport(val jobId: String, val summary: Preview, val entries: List<PreviewEntry>, val truncated: Boolean, val hasRenames: Boolean)
internal class SyncLog(private val existing: Set<String> = emptySet()) {
    private val copies = mutableSetOf<String>()
    private val deletes = mutableSetOf<String>()
    private val renames = mutableSetOf<String>()
    private var deleteLimitReached = false
    fun check(result: Output) {
        if (result.code != 0 && deleteLimitReached) throw SyncProblem(SyncFailure.DELETE_LIMIT)
        result.checked()
    }
    val preview get() = Preview(copies.count { it !in existing }, copies.count { it in existing } + renames.count { it !in copies }, deletes.size)
    fun report(jobId: String): PreviewReport {
        val items = copies.map { PreviewEntry(it, if (it in existing) PreviewAction.MODIFY else PreviewAction.ADD) } +
            deletes.map { PreviewEntry(it, PreviewAction.DELETE) } + renames.map { PreviewEntry(it, PreviewAction.RENAME) }
        return PreviewReport(jobId, preview, items.sortedWith(compareBy({ it.action.ordinal }, { it.path })).take(500), items.size > 500, renames.isNotEmpty())
    }
    fun parse(line: String): Progress? {
        val json = runCatching { JSONObject(line) }.getOrNull() ?: return null
        val message = json.optString("msg")
        if (json.optString("level") == "error" &&
            (message.contains("--max-delete threshold reached") || message.startsWith("too many deletes (", ignoreCase = true))) deleteLimitReached = true
        val path = json.optString("object")
        if (path.isNotEmpty()) when (json.optString("skipped")) {
            "copy" -> copies.add(path)
            "delete" -> deletes.add(path)
            "rename", "move" -> renames.add(path)
        }
        val s = json.optJSONObject("stats") ?: return null
        val files = s.optJSONArray("transferring")
        return Progress(s.optLong("bytes"), s.optLong("totalBytes"), s.optDouble("speed", 0.0),
            if (s.isNull("eta")) null else s.optLong("eta"), s.optInt("transfers"), s.optInt("errors"),
            (0 until (files?.length() ?: 0)).mapNotNull { i -> files?.optJSONObject(i)?.let { ActiveFile(it.optString("name"), it.optInt("percentage")) } })
    }
}

@Serializable
internal data class SyncActivityEntry(val jobId: String, val jobName: String, val time: Long, val status: String, val preview: Boolean)

@Serializable
internal data class Setup(
    val jobs: List<SyncJob> = emptyList(), val global: Retention? = null,
    val config: String = "", val password: String = randomBytes(32).base64(),
    val items: List<HistoryItem> = emptyList(), val pending: List<Batch> = emptyList(),
    val moving: HistoryItem? = null,
    val activity: List<SyncActivityEntry> = emptyList(),
) {
    fun plain() = if (config.isEmpty()) "" else NativeConfig.decrypt(config, password)
    fun configured(text: String): Setup {
        validateConfig(text)
        return copy(config = NativeConfig.encrypt(text, password))
    }
    fun save(job: SyncJob): Setup {
        job.validate()
        val old = jobs.find { it.id == job.id }
        val same = old?.local == job.local && old.remote == job.remote && old.direction == job.direction
        return copy(jobs = jobs.filterNot { it.id == job.id } + job.copy(initialized = same && old.initialized))
    }
}

internal fun Setup.recordStatus(job: SyncJob, message: String, complete: Boolean, preview: Boolean, now: Long): Setup = copy(
    jobs = jobs.map { if (it.id == job.id) it.copy(status = message, initialized = it.initialized || complete) else it },
    activity = (activity + SyncActivityEntry(job.id, job.name, now, message, preview)).takeLast(100),
)


internal fun validateConfig(text: String) {
    val forbidden = setOf("command", "ssh", "password_command", "shell_type_command", "env_auth_command", "auth_command")
    require(text.lineSequence().none { it.substringBefore('=').trim().lowercase() in forbidden })
}

internal fun Setup.addRemote(name: String, type: String, options: String, vault: String?, obscure: (String) -> String): Setup {
    require(name.matches(Regex("[a-zA-Z][a-zA-Z0-9_-]{1,63}")) && type.matches(Regex("[a-z0-9_-]+")))
    val text = plain()
    require(!text.contains("[$name]", true) && !text.contains("[${name}_base]", true))
    val base = if (vault == null) name else "${name}_base"
    val section = buildString {
        appendLine("[$base]")
        appendLine("type = $type")
        options.lineSequence().filter(String::isNotBlank).forEach { line ->
            val key = line.substringBefore('=').trim().lowercase()
            require('=' in line && key.matches(Regex("[a-z0-9_]+")) && key != "type")
            val value = line.substringAfter('=').trim()
            if (key == "url") require(value.startsWith("https://"))
            appendLine("$key = " + if (key in setOf("pass", "password", "password2", "key_file_pass")) obscure(value) else value)
        }
        if (vault != null) {
            require(vault.length >= 10)
            appendLine("\n[$name]\ntype = crypt\nremote = $base:TelosVault")
            appendLine("password = ${obscure(vault)}")
        }
    }
    return configured("$text\n$section")
}


internal fun sections(text: String) = Regex("(?m)^\\[([^]\\r\\n]+)]").findAll(text).map { it.groupValues[1] }.toList()
internal fun Setup.providerFor(remote: String): String {
    if (remote.startsWith('/')) return "local"
    val name = remote.substringBefore(':')
    val text = plain()
    fun type(key: String) = text.substringAfter("[$key]", "").substringBefore("\n[").lineSequence()
        .firstOrNull { it.substringBefore('=').trim() == "type" }?.substringAfter('=')?.trim()
    val backend = requireNotNull(type(name))
    return if (backend == "crypt") type("${name}_base") ?: backend else backend
}

internal fun Setup.ownerOf(path: String): Pair<SyncJob, String>? = jobs.flatMap { job ->
    listOf(job.local, job.remote).filter { it.startsWith('/') && path.startsWith("$it/") }.map { job to it }
}.maxByOrNull { it.second.length }
