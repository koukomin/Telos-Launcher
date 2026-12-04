package de.mm20.launcher2.backup

import android.net.Uri
import java.io.File

const val SNAPSHOT_REMOTE_SCHEME = "telos-snapshot-remote"

/** App-side bridge to saved Telos Files Connections. Schedule URI values carry no credentials. */
interface SnapshotRemoteFolders {
    suspend fun validate(location: Uri)
    suspend fun publish(location: Uri, snapshot: File, name: String)
    suspend fun prune(location: Uri, prefix: String, keep: Int)
}
