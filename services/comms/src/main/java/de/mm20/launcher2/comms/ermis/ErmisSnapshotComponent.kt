package de.mm20.launcher2.comms.ermis

import de.mm20.launcher2.backup.FullSnapshotComponent
import de.mm20.launcher2.backup.FullSnapshotGroup
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/**
 * Ermis account setup only. Imported accounts remain disconnected until authorized in Ermis.
 */
internal class ErmisSnapshotComponent(
    private val repository: ErmisRepository,
) : FullSnapshotComponent {
    override val id = "ermis-accounts"
    override val group = FullSnapshotGroup.Store
    private val json = de.mm20.launcher2.serialization.Json.Lenient
    private val serializer = ListSerializer(ErmisAccount.serializer())

    override suspend fun backup(toDir: File) {
        File(toDir, FILE).writeText(json.encodeToString(serializer, repository.backupAccountMetadata()))
    }

    override suspend fun validate(fromDir: File) {
        read(fromDir)
    }

    override suspend fun restore(fromDir: File) {
        repository.restoreAccountMetadata(read(fromDir))
    }

    private fun read(dir: File): List<ErmisAccount> =
        json.decodeFromString(serializer, File(dir, FILE).readText()).also { accounts ->
            require(accounts.size <= 20 && accounts.distinctBy { it.id }.size == accounts.size)
            accounts.forEach(ErmisValidation::validate)
        }

    private companion object {
        const val FILE = "ermis-accounts.json"
    }
}
