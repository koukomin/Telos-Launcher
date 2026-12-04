package de.mm20.launcher2.backup

import android.content.Context
import de.mm20.launcher2.security.SecretString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.nio.file.Files

data class FullSnapshotInfo(
    val groups: Set<FullSnapshotGroup>,
    val createdAt: Long,
    val appVersion: String,
)

internal class FullSnapshotManager(
    private val context: Context,
    components: List<FullSnapshotComponent>,
    private val lock: Mutex,
) {
    private val components = components.sortedBy { it.id }.also { adapters ->
        require(adapters.all { it.id.matches(Regex("[a-z][a-z0-9-]{0,62}")) })
        require(adapters.distinctBy { it.id }.size == adapters.size)
    }

    suspend fun create(
        groups: Set<FullSnapshotGroup>,
        passphrase: SecretString?,
        publish: suspend (File) -> Unit,
    ) = staged { staging ->
        require(groups.isNotEmpty())
        val included = components.filter { it.group in groups }
        check(included.map { it.group }.toSet() == groups) { "A selected snapshot component is unavailable" }
        val payload = File(staging, "payload").apply { check(mkdir()) }
        val pack = context.packageManager.getPackageInfo(context.packageName, 0)
        File(payload, METADATA).writeText(JSONObject()
            .put("schema", 1)
            .put("createdAt", System.currentTimeMillis())
            .put("appVersion", pack.versionName.orEmpty())
            .put("groups", JSONArray(groups.map { it.key }.sorted()))
            .put("components", JSONArray(included.map { it.id }))
            .toString())
        for (component in included) {
            val dir = componentDir(payload, component).apply { check(mkdirs()) }
            component.backup(dir)
            check(dir.walkTopDown().any(File::isFile)) { "Empty snapshot component: ${component.id}" }
        }
        val archive = File(staging, "snapshot.telosbak")
        val run = currentCoroutineContext()
        TelosSnapshotArchive.write(payload, archive, passphrase) { run.ensureActive() }
        publish(archive)
    }

    suspend fun inspect(passphrase: SecretString?, open: suspend () -> InputStream): FullSnapshotInfo =
        staged { staging -> read(staging, passphrase, open).second.info }

    suspend fun restore(
        groups: Set<FullSnapshotGroup>?,
        passphrase: SecretString?,
        open: suspend () -> InputStream,
    ) = staged { staging ->
        val (payload, metadata) = read(staging, passphrase, open)
        val selected = groups ?: metadata.info.groups
        require(selected.isNotEmpty() && metadata.info.groups.containsAll(selected))
        val included = components.filter { it.group in selected }
        check(included.map { it.group }.toSet() == selected)
        val known = components.filter { it.group in metadata.info.groups }.map { it.id }.toSet()
        check(metadata.componentIds == known) { "Snapshot component layout is incompatible" }
        for (component in included) component.validate(componentDir(payload, component))

        val rollback = File(staging, "rollback").apply { check(mkdir()) }
        for (component in included) {
            component.backup(componentDir(rollback, component).apply { check(mkdirs()) })
        }
        val applied = mutableListOf<FullSnapshotComponent>()
        try {
            for (component in included) {
                currentCoroutineContext().ensureActive()
                applied.add(component)
                component.restore(componentDir(payload, component))
            }
        } catch (failure: Exception) {
            withContext(NonCancellable) {
                for (component in applied.asReversed()) {
                    try {
                        component.restore(componentDir(rollback, component))
                    } catch (rollbackFailure: Exception) {
                        failure.addSuppressed(rollbackFailure)
                    }
                }
            }
            throw failure
        }
    }

    private suspend fun read(
        staging: File,
        passphrase: SecretString?,
        open: suspend () -> InputStream,
    ): Pair<File, Metadata> {
        val payload = File(staging, "payload").apply { check(mkdir()) }
        val run = currentCoroutineContext()
        open().use { TelosSnapshotArchive.read(it, payload, passphrase) { run.ensureActive() } }
        val file = File(payload, METADATA)
        require(file.isFile && file.length() in 1..16_384)
        val json = JSONObject(file.readText())
        require(json.getInt("schema") == 1) { "Unsupported snapshot schema" }
        val groupKeys = json.getJSONArray("groups").strings()
        val groups = FullSnapshotGroup.entries.filter { it.key in groupKeys }.toSet()
        require(groups.isNotEmpty() && groups.size == groupKeys.size)
        val componentIds = json.getJSONArray("components").strings()
        require(componentIds.all { it.matches(Regex("[a-z][a-z0-9-]{0,62}")) })
        require(File(payload, "components").listFiles()?.filter(File::isDirectory)?.map(File::getName)?.toSet() == componentIds)
        return payload to Metadata(
            FullSnapshotInfo(groups, json.getLong("createdAt"), json.getString("appVersion")),
            componentIds,
        )
    }

    private suspend fun <T> staged(operation: suspend (File) -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            val root = File(context.noBackupFilesDir, "full-snapshot").apply { check(isDirectory || mkdirs()) }
            val staleBefore = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
            root.listFiles()?.filter { it.name.startsWith("job-") && it.lastModified() < staleBefore }
                ?.forEach { it.deleteRecursively() }
            val staging = Files.createTempDirectory(root.toPath(), "job-").toFile()
            try {
                operation(staging)
            } finally {
                staging.deleteRecursively()
            }
        }
    }

    private fun JSONArray.strings(): Set<String> =
        (0 until length()).map { getString(it) }.toSet().also { require(it.size == length()) }

    private fun componentDir(root: File, component: FullSnapshotComponent) = File(root, "components/${component.id}")

    private data class Metadata(val info: FullSnapshotInfo, val componentIds: Set<String>)

    private companion object {
        const val METADATA = "snapshot.json"
    }
}
