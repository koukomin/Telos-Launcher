package de.mm20.launcher2.data.store.installer

import android.content.Context
import java.io.File

/** Deletes Store APKs after install and stale leftovers so downloads do not fill the device. */
object StoreApkCleanup {
    const val STALE_MS = 24L * 60L * 60L * 1000L

    fun delete(file: File?) {
        if (file == null) return
        runCatching {
            if (file.exists()) file.delete()
        }
    }

    fun sweep(context: Context, maxAgeMs: Long = STALE_MS) {
        val now = System.currentTimeMillis()
        fun File.purgeStale() {
            listFiles()?.forEach { child ->
                if (now - child.lastModified() > maxAgeMs) runCatching { child.delete() }
            }
        }
        File(context.filesDir, "store_downloads").purgeStale()
        File(context.cacheDir, "store-handoff").purgeStale()
        File(context.cacheDir, "apk-backups").purgeStale()
        context.cacheDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("store-install-") && it.name.endsWith(".apk") }
            ?.forEach { child ->
                if (now - child.lastModified() > maxAgeMs) runCatching { child.delete() }
            }
    }
}
