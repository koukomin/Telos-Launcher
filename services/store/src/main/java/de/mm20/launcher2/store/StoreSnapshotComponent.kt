package de.mm20.launcher2.store

import de.mm20.launcher2.backup.FullSnapshotComponent
import de.mm20.launcher2.backup.FullSnapshotGroup
import de.mm20.launcher2.store.model.StoreItem
import de.mm20.launcher2.store.options.GlobalOptions
import de.mm20.launcher2.store.options.ItemOptions
import de.mm20.launcher2.store.options.StoreOptions
import de.mm20.launcher2.store.repository.StoreRepository
import kotlinx.serialization.Serializable
import java.io.File

@Serializable
internal data class StoreSnapshot(
    val apps: List<StoreItem>,
    val options: Map<String, ItemOptions>,
    val global: GlobalOptions,
)

internal class StoreSnapshotComponent(
    private val repository: StoreRepository,
    private val options: StoreOptions,
) : FullSnapshotComponent {
    override val id = "store"
    override val group = FullSnapshotGroup.Store
    private val json = de.mm20.launcher2.serialization.Json.Lenient

    override suspend fun backup(toDir: File) {
        val tracked = repository.getAll().map {
            it.copy(installedVersionCode = null, installedVersionName = null, latestRelease = null, lastCheckedAt = null)
        }
        val state = options.snapshot(tracked)
        File(toDir, FILE).writeText(json.encodeToString(StoreSnapshot.serializer(), state))
    }

    override suspend fun validate(fromDir: File) {
        read(fromDir)
    }

    override suspend fun restore(fromDir: File) {
        val state = read(fromDir)
        repository.replaceTrackedItems(state.apps)
        options.restoreSnapshot(state)
    }

    private fun read(dir: File): StoreSnapshot =
        json.decodeFromString(StoreSnapshot.serializer(), File(dir, FILE).readText()).also { snapshot ->
            val ids = snapshot.apps.map { it.id }.toSet()
            require(ids.size == snapshot.apps.size && ids.none(String::isBlank))
            require(snapshot.options.keys.all(ids::contains))
            require(snapshot.global.githubToken.isEmpty())
            require(snapshot.apps.all {
                it.installedVersionCode == null && it.installedVersionName == null &&
                    it.latestRelease == null && it.lastCheckedAt == null
            })
        }

    private companion object {
        const val FILE = "store.json"
    }
}
