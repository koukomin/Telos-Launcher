package de.mm20.launcher2.ui.files

import android.net.Uri
import de.mm20.launcher2.comms.files.TelosTrash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** One process-local clipboard is shared by the file browser and media libraries. */
internal object SharedFilesClipboard {
    val clipboard = FilesClipboard()

    suspend fun stage(uris: List<Uri>, cut: Boolean, trash: TelosTrash): Boolean {
        if (uris.isEmpty()) return false
        val paths = uris.map { trash.filePath(it) }
        val valid = withContext(Dispatchers.IO) {
            paths.all { it != null && File(it).isFile && File(it).canRead() }
        }
        if (!valid) return false
        clipboard.value = ClipboardState(paths.filterNotNull().distinct(), cut, rootMode = false)
        return true
    }
}
