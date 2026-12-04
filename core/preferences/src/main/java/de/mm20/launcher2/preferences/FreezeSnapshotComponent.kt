package de.mm20.launcher2.preferences

import de.mm20.launcher2.backup.FullSnapshotComponent
import de.mm20.launcher2.backup.FullSnapshotGroup
import kotlinx.coroutines.flow.first
import java.io.File

internal class FreezeSnapshotComponent(
    private val dataStore: LauncherDataStore,
) : FullSnapshotComponent {
    override val id = "freeze-policy"
    override val group = FullSnapshotGroup.Freeze
    private val json = de.mm20.launcher2.serialization.Json.Lenient

    override suspend fun backup(toDir: File) {
        val settings = dataStore.data.first()
        val policy = dataStore.forBackup(settings).freeze.copy(
            playUpdatePauseUntil = 0,
            playUpdateThawed = emptySet(),
            playUpdateBaselines = emptyMap(),
            playUpdateNetBlocked = emptyMap(),
            playUpdatePlayStoreHeld = false,
        )
        File(toDir, FILE).writeText(json.encodeToString(FreezeGroup.serializer(), policy))
    }

    override suspend fun validate(fromDir: File) {
        read(fromDir)
    }

    override suspend fun restore(fromDir: File) {
        val freeze = read(fromDir)
        dataStore.updateAndWait { current ->
            val policy = dataStore.forRestore(current.copy(freeze = freeze), current).freeze
            current.copy(freeze = policy.copy(
                playUpdatePauseUntil = current.freeze.playUpdatePauseUntil,
                playUpdateThawed = current.freeze.playUpdateThawed,
                playUpdateBaselines = current.freeze.playUpdateBaselines,
                playUpdateNetBlocked = current.freeze.playUpdateNetBlocked,
                playUpdatePlayStoreHeld = current.freeze.playUpdatePlayStoreHeld,
            ))
        }
    }

    private fun read(dir: File): FreezeGroup =
        json.decodeFromString(FreezeGroup.serializer(), File(dir, FILE).readText()).also { freeze ->
            require(freeze.freezeTelosOwned.size <= 1000)
            require(freeze.freezeTelosOwned.all {
                it.substringBefore(':').toIntOrNull()?.let { user -> user >= 0 } == true &&
                    it.substringAfter(':', "").matches(PACKAGE_NAME)
            }) { "Invalid Smart Freeze ownership record" }
        }

    private companion object {
        const val FILE = "freeze.json"
        val PACKAGE_NAME = Regex("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)*")
    }
}
