package de.mm20.launcher2.profiles

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Bookkeeping for per-clone sandbox directories inside Telos' own files dir.
 *
 * This does not clone or isolate another app by itself: real app instances
 * live in Android clone/work profiles (see the cloner engines in
 * `:services:app-management`). Entries are in-memory only and are lost on
 * process death; the directories are not.
 */
object TelosAppClonerEngine {

    private const val TAG = "TelosAppClonerEngine"
    private const val SANDBOX_PARENT = "cloned_apps_sandbox"

    data class ClonedAppEntry(
        val originalPackageName: String,
        val cloneId: Int = 1,
        val appLabel: String,
        val sandboxDir: String
    ) {
        val cloneKey: String
            get() = "clone_${originalPackageName}_$cloneId"
    }

    private val _clonedApps = MutableStateFlow<List<ClonedAppEntry>>(emptyList())
    val clonedApps: StateFlow<List<ClonedAppEntry>> = _clonedApps.asStateFlow()

    private fun isValidPackageName(packageName: String): Boolean =
        packageName.matches(Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$"))

    fun createClonedAppSandbox(context: Context, packageName: String, appLabel: String): ClonedAppEntry? {
        // INVARIANT: packageName becomes a path segment; reject anything
        // that could traverse out of the sandbox parent.
        if (!isValidPackageName(packageName)) return null
        val sandboxParent = File(context.applicationContext.filesDir, SANDBOX_PARENT)
        if (!sandboxParent.isDirectory && !sandboxParent.mkdirs()) return null
        val cloneDir = File(sandboxParent, "${packageName}_clone_1")
        val parentCanonical = runCatching { sandboxParent.canonicalPath }.getOrNull() ?: return null
        val cloneCanonical = runCatching { cloneDir.canonicalPath }.getOrNull() ?: return null
        if (!cloneCanonical.startsWith(parentCanonical + File.separator)) return null
        if (!cloneDir.isDirectory && !cloneDir.mkdirs()) return null

        val entry = ClonedAppEntry(
            originalPackageName = packageName,
            cloneId = 1,
            appLabel = appLabel,
            sandboxDir = cloneCanonical
        )

        val updated = (_clonedApps.value.filter { it.cloneKey != entry.cloneKey } + entry)
        _clonedApps.value = updated
        Log.i(TAG, "Created cloned app sandbox for $packageName")
        return entry
    }

    fun removeClonedApp(context: Context, cloneKey: String) {
        val entry = _clonedApps.value.find { it.cloneKey == cloneKey } ?: return
        // INVARIANT: only delete inside our own sandbox parent, even if an
        // entry was somehow constructed with an outside path.
        val sandboxParent = File(context.applicationContext.filesDir, SANDBOX_PARENT)
        val parentCanonical = runCatching { sandboxParent.canonicalPath }.getOrNull()
        val targetCanonical = runCatching { File(entry.sandboxDir).canonicalPath }.getOrNull()
        if (parentCanonical != null && targetCanonical != null &&
            targetCanonical.startsWith(parentCanonical + File.separator)
        ) {
            runCatching { File(targetCanonical).deleteRecursively() }
        } else {
            Log.w(TAG, "Refusing to delete sandbox outside $SANDBOX_PARENT")
        }
        _clonedApps.value = _clonedApps.value.filter { it.cloneKey != cloneKey }
        Log.i(TAG, "Removed cloned app sandbox $cloneKey")
    }
}
