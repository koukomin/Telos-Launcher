package de.mm20.launcher2.backup

import java.io.File

enum class FullSnapshotGroup(val key: String) {
    Launcher("launcher"),
    Freeze("freeze"),
    Network("network"),
    Store("store"),
    Notes("notes"),
}

/** A portable backup component. Each adapter owns its own private staging directory. */
interface FullSnapshotComponent {
    val id: String
    val group: FullSnapshotGroup

    suspend fun backup(toDir: File)

    /** Parse and check the available data without changing live state. */
    suspend fun validate(fromDir: File) {}

    /** Apply one validated component transactionally. Device-bound credentials stay local. */
    suspend fun restore(fromDir: File)
}
