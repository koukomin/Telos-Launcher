package de.mm20.launcher2.data.store.installer

import android.content.Context
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Deletes Store APKs after install and stale leftovers so downloads do not fill the device. */
object StoreApkCleanup {
    const val STALE_MS = 24L * 60L * 60L * 1000L
    private val activeBundles = ConcurrentHashMap.newKeySet<String>()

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
        sweepBundles(context, maxAgeMs)
        context.cacheDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("store-install-") && it.name.endsWith(".apk") }
            ?.forEach { child ->
                if (now - child.lastModified() > maxAgeMs) runCatching { child.delete() }
            }
    }

    /** Opening a preview owns its private cache directory until the UI releases it. */
    internal fun markBundleActive(workDir: File) {
        activeBundles.add(workDir.absolutePath)
    }

    /** Retain handoff or in-flight files for the normal stale cleanup window. */
    fun releaseBundle(workDir: File, retain: Boolean) {
        // Only directories registered by ApkBundleParser are owned by this API.
        if (workDir.absolutePath !in activeBundles) return
        try {
            if (retain) runCatching { workDir.setLastModified(System.currentTimeMillis()) }
            else runCatching { workDir.deleteRecursively() }
        } finally {
            activeBundles.remove(workDir.absolutePath)
        }
    }

    /** External handoffs may need files after the UI exits. Never sweep a live preview. */
    fun sweepBundles(context: Context, maxAgeMs: Long = STALE_MS) {
        staleBundleDirectories(
            File(context.cacheDir, "apk-bundles"),
            System.currentTimeMillis(),
            maxAgeMs,
            activeBundles,
        ).forEach { child -> runCatching { child.deleteRecursively() } }
    }
}
