package de.mm20.launcher2.files

import de.mm20.launcher2.files.providers.NextcloudFile
import de.mm20.launcher2.files.providers.OwncloudFile
import de.mm20.launcher2.ktx.jsonObjectOf
import de.mm20.launcher2.search.File
import de.mm20.launcher2.search.FileMetaType
import de.mm20.launcher2.search.SavableSearchable
import de.mm20.launcher2.search.SearchableDeserializer
import de.mm20.launcher2.search.SearchableSerializer
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import org.json.JSONObject

internal class NextcloudFileSerializer : SearchableSerializer {
    override fun serialize(searchable: SavableSearchable): String {
        searchable as NextcloudFile
        return serializeCloudFile(searchable, searchable.fileId, searchable.server)
    }

    override val typePrefix: String
        get() = "nextcloud"
}

internal class NextcloudFileDeserializer : SearchableDeserializer {
    override suspend fun deserialize(serialized: String): SavableSearchable =
        with(readCloudFile(serialized)) {
            NextcloudFile(
                fileId = id,
                label = label,
                path = path,
                mimeType = mimeType,
                size = size,
                isDirectory = isDirectory,
                server = server,
                metaData = metaData,
            )
        }
}

internal class OwncloudFileSerializer : SearchableSerializer {
    override fun serialize(searchable: SavableSearchable): String {
        searchable as OwncloudFile
        return serializeCloudFile(searchable, searchable.fileId, searchable.server)
    }

    override val typePrefix: String
        get() = "owncloud"
}

internal class OwncloudFileDeserializer : SearchableDeserializer {
    override suspend fun deserialize(serialized: String): SavableSearchable =
        with(readCloudFile(serialized)) {
            OwncloudFile(
                fileId = id,
                label = label,
                path = path,
                mimeType = mimeType,
                size = size,
                isDirectory = isDirectory,
                server = server,
                metaData = metaData,
            )
        }
}

private fun serializeCloudFile(file: File, id: Long, server: String): String = jsonObjectOf(
    "id" to id,
    "label" to file.label,
    "path" to file.path,
    "mimeType" to file.mimeType,
    "size" to file.size,
    "isDirectory" to file.isDirectory,
    "server" to server,
).apply {
    for ((k, v) in file.metaData) {
        put(
            when (k) {
                FileMetaType.Owner -> "owner"
                else -> "other"
            },
            v,
        )
    }
}.toString()

private data class CloudFileFields(
    val id: Long,
    val label: String,
    val path: String,
    val mimeType: String,
    val size: Long,
    val isDirectory: Boolean,
    val server: String,
    val metaData: ImmutableMap<FileMetaType, String>,
)

private fun readCloudFile(serialized: String): CloudFileFields {
    val json = JSONObject(serialized)
    val id = json.getLong("id")
    val label = json.getString("label")
    val path = json.getString("path")
    val mimeType = json.getString("mimeType")
    val size = json.getLong("size")
    val isDirectory = json.getBoolean("isDirectory")
    val server = json.getString("server")
    val owner = json.optString("owner").takeIf { it.isNotEmpty() }
    return CloudFileFields(
        id = id,
        label = label,
        path = path,
        mimeType = mimeType,
        size = size,
        isDirectory = isDirectory,
        server = server,
        metaData = owner?.let { persistentMapOf(FileMetaType.Owner to it) } ?: persistentMapOf(),
    )
}
